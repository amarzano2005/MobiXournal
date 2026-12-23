package com.mobixournal.desktop.ink
import com.mobixournal.desktop.settings.PenStream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.Window
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import javax.swing.Timer

/**
 * Which stream the window's ink is coming from. The status bar says it in as many words, because "the
 * pen draws at one width" and "the pen is a mouse as far as this window can tell" are different facts
 * and a reader is entitled to know which one they have (`desktop-tablet-absent-fallback`).
 */
internal enum class PenSource(val label: String) {
    /** AWT's pointer only: pressure is `1.0`, which draws at the tool's width. */
    MOUSE("mouse"),

    /** Windows Ink: the pen's own pressure, tilt and twist, folded into the pointer events. */
    INK("Windows Ink"),

    /** Wintab: the driver's own packet stream — pressure on this machine (`TabletWintab`). */
    WINTAB("Wintab"),
}

/**
 * The window's device readers, opened once and closed with it.
 *
 * It is **one seam, not a second input path**: the canvas keeps taking Compose's pointer events, and what
 * this adds is
 *  - the pen's reading for the event being handled ([pen], a [PenContactStream]), and
 *  - the dial, from whichever of the two routes Windows offers it on: the radial controller's
 *    `RotationChanged` ([onRotation]) or the raw wheel report of the tablet's own HID device
 *    ([TabletWheel], which is the route this machine actually uses).
 *
 * The pen stream is **whichever one this host has**. Wintab is asked first, because it is the stream that
 * carries pressure here at the tablet's own packet rate; Windows Ink is the fallback for a driver that
 * reports the pointer stream instead; and with neither the canvas keeps the Compose pointer, which the
 * status bar calls `pen: mouse`.
 *
 * A sample is therefore never delivered twice: both readers decorate the pointer event the same physical
 * contact produced instead of starting a second stroke, and a dial notch stays the wheel event Compose
 * already received — [dialWheelRecently] only says *whose* wheel it was.
 *
 * The readers are **reopened when the device tree changes**. A tablet plugged in after the window opened
 * used to be invisible: Wintab declares no pressure axis until a tablet is there to declare it for, so
 * the reader answered null at startup and the window stayed on `pen: mouse` until it was restarted — no
 * pressure, and none of the pen's buttons. `WM_DEVICECHANGE` is what Windows says when that changes
 * ([InkUser32.WM_DEVICECHANGE]), and the answer is to rebuild every reader on the window, which also
 * re-reads the axes and the screen mapping a re-plugged device may report differently.
 */
internal class DesktopTablet {

    /** Everything [open] was asked for, kept so a device change can rebuild the readers as they were. */
    private data class Request(
        val window: Window,
        val onRotation: (Double) -> Unit,
        val onClick: () -> Unit,
        val log: (String) -> Unit,
        val onSample: ((PenContact) -> Unit)?,
        val onEvent: ((String) -> Unit)?,
        val prefer: PenStream,
        val area: TabletWindowArea?,
        val onReconnect: (() -> Unit)?,
    )

    /** The open request, or null once [close] ran (a queued reopen then has nothing to rebuild). */
    private var request: Request? = null

    /**
     * The pending device-change rebuild, restarted by every message of a burst.
     *
     * A trailing timer rather than a timestamp guard, so the **last** message of a burst is the one that
     * rebuilds: an unplug followed by a re-plug inside the window must not leave the readers on the
     * unplugged state.
     */
    private var reopenTimer: Timer? = null
    private var reopenAttempt = 0
    private var pressureRefreshTimer: Timer? = null

    /** True while the owning window has keyboard/active focus; false while behind a native modal dialog. */
    @Volatile
    private var windowFocused = true

    /**
     * Windows Ink's reader — also the window procedure Wintab's packets arrive through.
     *
     * **Snapshot state, like the other two readers below**, because the canvas reads these identities
     * during composition: a [scheduleReopen] replaces them with new objects, and a plain `var` would leave the
     * composed page pointing at the readers that were just closed. That is what made plugging the tablet
     * in under a running window look like broken input — the live pen stream and the live packet source
     * were the new ones, nobody was listening to them, and the canvas went on folding a closed reader's
     * silence into the emulated mouse. Reading them as state is what makes the rebuild reach the canvas,
     * which disposes its old subscription and takes the new one.
     */
    var ink: TabletInk? by mutableStateOf(null)
        private set

    /** Wintab's reader, when the driver offers one — snapshot state, for the reason [ink] gives. */
    var wintab: TabletWintab? by mutableStateOf(null)
        private set

    /** The tablet's wheel, or null when raw input is unavailable — snapshot state, as [ink] says. */
    var wheel: TabletWheel? by mutableStateOf(null)
        private set

    private var dialReader: TabletDial? = null

    /**
     * The window the dial's focus hook is on, and the hook itself.
     *
     * Windows raises neither dial event while a **built-in tool** is active, and the active tool changes
     * with the context: another window taking the controller, the radial menu being opened, a driver
     * restart. So the window puts its own tool back every time it takes the focus back — the one moment
     * the reader is about to turn the dial again.
     */
    private var dialFocus: Pair<Window, WindowFocusListener>? = null

    /** True when a radial controller is bound to this window (a dial itself may or may not be present). */
    var dial by mutableStateOf(false)
        private set

    /** What the ink is coming from — the status bar's one word for it. */
    var source by mutableStateOf(PenSource.MOUSE)
        private set

    /** The pen's reading, from whichever stream this host has. */
    val pen: PenContactStream? get() = wintab ?: ink

    /** `WT_PACKET` messages seen, for the diagnostics log. */
    @Volatile
    private var packets = 0L

    /** True when the notch Compose just received was the tablet's dial, not the mouse's wheel. */
    fun dialWheelRecently(): Boolean = wheel?.recentDial() == true

    /**
     * Open the readers on [window].
     *
     * [onRotation] is a radial controller's delta in degrees, [onClick] the dial's own button. Both are
     * called from whichever thread Windows raises them on — a caller with state to touch marshals to its
     * UI thread (`DesktopApp` posts them). [onSample] and [onEvent] are the diagnostics probe's observers
     * and are null in the editor.
     *
     * [prefer] is Settings' pen-stream answer (`PenStream`). `AUTOMATIC` is the order this class has always
     * tried — Wintab, whose packets carry the pressure at the tablet's own rate, then Windows Ink. `INK`
     * skips the driver library entirely, for a pen whose Wintab reports a contact Windows Ink reports
     * better; the window procedure is still opened either way, because it is where the wheel arrives.
     *
     * [area] is Settings' active-area answer, and null is the whole surface: Wintab then keeps the driver's
     * system context, exactly as it did before the row existed.
     */
    fun open(
        window: Window,
        onRotation: (Double) -> Unit,
        onClick: () -> Unit,
        log: (String) -> Unit,
        onSample: ((PenContact) -> Unit)? = null,
        onEvent: ((String) -> Unit)? = null,
        prefer: PenStream = PenStream.DEFAULT,
        area: TabletWindowArea? = null,
        onReconnect: (() -> Unit)? = null,
    ) {
        val next = Request(window, onRotation, onClick, log, onSample, onEvent, prefer, area, onReconnect)
        request = next
        attach(next)
    }

    /** Open every reader for [wanted] — the body of [open], also the body of a device-change reopen. */
    private fun attach(wanted: Request) {
        val log = wanted.log
        // The wheel first: the ink reader's window procedure is what feeds it a raw report.
        wheel = TabletWheel.open(wanted.window, log, onNotches = {}, onEvent = wanted.onEvent)
        // Then the window procedure, which carries both the Ink samples and Wintab's packets.
        ink = TabletInk.open(
            window = wanted.window,
            log = log,
            onSample = wanted.onSample,
            onEvent = wanted.onEvent,
            onRawInput = { lParam -> wheel?.handle(lParam) },
            onWindowMessage = { message, wParam, lParam ->
                // The message is the driver's own "packets are waiting": read the queue rather than
                // trusting either argument (the probe measured 400 of these a second and no usable
                // serial in them). Logged once in a while, so a probe's CSV stays readable.
                if (message == WintabApi.WT_PACKET) {
                    packets++
                    if (packets == 1L || packets % 500L == 0L) {
                        wanted.onEvent?.invoke("wintab message #$packets w=$wParam l=$lParam")
                    }
                    wintab?.drain()
                }
                // A tablet plugged in after this window opened has no context yet: the driver declared
                // no pressure axis, so `wintab` is null and every reading would stay the mouse's.
                if (message == InkUser32.WM_DEVICECHANGE && wParam in DEVICE_CHANGES) {
                    val event = "device change w=0x${wParam.toString(16)} source=$source wintab=${wintab != null}"
                    log(event)
                    wanted.onEvent?.invoke(event)
                    scheduleReopen()
                }
            },
        )
        // And the packet stream, which is the one that has pressure on this machine — unless Settings
        // asked for Windows Ink, which is then the only stream the pen is read from.
        wintab = if (wanted.prefer == PenStream.INK) {
            null
        } else {
            TabletWintab.open(
                wanted.window,
                log,
                onSample = wanted.onSample,
                onEvent = wanted.onEvent,
                area = wanted.area,
                windowActive = { windowFocused },
            )
        }
        source = when {
            wintab != null -> PenSource.WINTAB
            ink != null -> PenSource.INK
            else -> PenSource.MOUSE
        }
        dialReader = TabletDial.open(wanted.window, wanted.onRotation, wanted.onClick, log)
        dial = dialReader?.attached == true
        windowFocused = wanted.window.isFocused
        attachWindowFocus(wanted.window)
        if (wintab != null) {
            schedulePressureRefresh()
        }
    }

    /**
     * Re-assert the dial's own tool whenever this window takes the focus, and retry Wintab if a previous
     * reconnect left the window on a fallback stream.
     */
    private fun attachWindowFocus(window: Window) {
        dialFocus?.let { (held, listener) -> held.removeWindowFocusListener(listener) }
        dialFocus = null
        val listener = object : WindowFocusListener {
            override fun windowGainedFocus(event: WindowEvent?) {
                windowFocused = true
                dialReader?.let { reader ->
                    if (!reader.isToolActive()) reader.selectTool()
                }
                val wanted = request ?: return
                if (wintab == null && wanted.prefer != PenStream.INK) {
                    scheduleReopen(resetBackoff = true)
                }
            }

            override fun windowLostFocus(event: WindowEvent?) {
                windowFocused = false
            }
        }
        window.addWindowFocusListener(listener)
        dialFocus = window to listener
    }

    /**
     * Rebuild the readers after the device tree changed, once per burst of messages.
     *
     * Deferred rather than done in place: the message arrived through the very window procedure
     * [TabletInk.close] restores, so closing a reader from inside it would pull the procedure out from
     * under the message being handled. The timer fires on the event thread, after that message has
     * returned and on the thread the readers were opened on, so the status the bar shows is written where
     * it always was.
     */
    private fun scheduleReopen(resetBackoff: Boolean = true) {
        if (resetBackoff) reopenAttempt = 0
        val delay = reopenDelayMs(reopenAttempt) ?: return
        reopenTimer?.stop()
        val timer = Timer(delay) {
            reopenTimer = null
            val current = request ?: return@Timer
            reopenWintab(current)
            if (wintab == null && current.prefer != PenStream.INK) {
                reopenAttempt++
                scheduleReopen(resetBackoff = false)
            } else {
                reopenAttempt = 0
            }
        }.also {
            it.isRepeats = false
            reopenTimer = it
        }
        timer.start()
    }

    /**
     * Reopen only the Wintab context (and dial if missing), keeping the Win32 `WndProc` subclass,
     * `TabletInk` and `TabletWheel` alive so device-change bursts never rip out the message hook mid-event.
     */
    private fun reopenWintab(wanted: Request) {
        if (ink == null) {
            wanted.log("tablet: ink window procedure missing, doing full re-attach")
            detach()
            attach(wanted)
            wanted.onReconnect?.invoke()
            return
        }
        pressureRefreshTimer?.stop()
        pressureRefreshTimer = null
        val previousWintab = wintab
        val hadWintab = previousWintab != null
        wintab = null
        previousWintab?.close()
        wintab = if (wanted.prefer == PenStream.INK) {
            null
        } else {
            TabletWintab.open(
                wanted.window,
                wanted.log,
                onSample = wanted.onSample,
                onEvent = wanted.onEvent,
                area = wanted.area,
                windowActive = { windowFocused },
            )
        }
        val previousSource = source
        source = when {
            wintab != null -> PenSource.WINTAB
            ink != null -> PenSource.INK
            else -> PenSource.MOUSE
        }
        if (dialReader == null) {
            dialReader = TabletDial.open(wanted.window, wanted.onRotation, wanted.onClick, wanted.log)
            dial = dialReader?.attached == true
        }
        wanted.log(
            "tablet: reopen attempt=$reopenAttempt hadWintab=$hadWintab " +
                "hasWintab=${wintab != null} source=$previousSource->$source",
        )
        if (wintab != null) {
            schedulePressureRefresh()
        }
        wanted.onReconnect?.invoke()
    }

    /** Re-query `DVC_NPRESSURE` shortly after opening in case the driver finished enumerating late. */
    private fun schedulePressureRefresh() {
        pressureRefreshTimer?.stop()
        pressureRefreshTimer = Timer(PRESSURE_REFRESH_MS) {
            pressureRefreshTimer = null
            wintab?.refreshPressureMax()
        }.also {
            it.isRepeats = false
            it.start()
        }
    }

    fun close() {
        request = null
        reopenTimer?.stop()
        reopenTimer = null
        reopenAttempt = 0
        pressureRefreshTimer?.stop()
        pressureRefreshTimer = null
        detach()
    }

    /** Close every reader and forget what they had read. */
    private fun detach() {
        pressureRefreshTimer?.stop()
        pressureRefreshTimer = null
        dialFocus?.let { (window, listener) -> window.removeWindowFocusListener(listener) }
        dialFocus = null
        dialReader?.close()
        dialReader = null
        wintab?.close()
        wintab = null
        wheel?.close()
        wheel = null
        ink?.close()
        ink = null
        source = PenSource.MOUSE
        dial = false
    }

    private companion object {
        /** Follow-up pressure range check after opening a Wintab context. */
        const val PRESSURE_REFRESH_MS = 1000

        /** The device-tree messages that mean the readers should be rebuilt. */
        val DEVICE_CHANGES = setOf(
            InkUser32.DBT_DEVICEARRIVAL,
            InkUser32.DBT_DEVICEREMOVECOMPLETE,
            InkUser32.DBT_DEVNODES_CHANGED,
        )
    }
}

/** Backoff delays in ms after a device-tree change while a driver finishes initializing. */
internal fun reopenDelayMs(attempt: Int): Int? =
    when (attempt) {
        0 -> 400
        1 -> 1000
        2 -> 2000
        3 -> 4000
        else -> null
    }
