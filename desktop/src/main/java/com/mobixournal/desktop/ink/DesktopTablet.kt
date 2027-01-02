package com.mobixournal.desktop.ink

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.settings.PenStream
import com.sun.jna.Pointer
import java.awt.EventQueue
import java.awt.Window
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Honest pen source shown in the status bar and Settings → Input → Pen input. */
internal enum class PenSource(val label: String) {
    /** AWT's pointer only: pressure is `1.0`, which draws at the tool's width. */
    MOUSE("mouse"),

    /** Windows Ink: real `PT_PEN` events arrived via `WM_POINTER`. */
    INK("Windows Ink"),

    /** Wintab: direct driver packet stream (`TabletWintab`). */
    WINTAB("Wintab"),
}

/** Human-readable tablet status snapshot published safely to Compose. */
internal data class TabletStatus(
    val source: PenSource = PenSource.MOUSE,
    val deviceName: String? = null,
    val pressureMax: Int = 0,
    val packetRateHz: Int = 0,
    val dial: Boolean = false,
) {
    fun summary(): String = when (source) {
        PenSource.WINTAB -> buildList {
            add("Wintab")
            if (!deviceName.isNullOrBlank() && deviceName != "Wintab tablet") add(deviceName)
            if (pressureMax > 0) add("0\u2013$pressureMax")
            if (packetRateHz > 0) add("$packetRateHz Hz")
        }.joinToString(" \u00B7 ")
        PenSource.INK -> "Windows Ink (active)"
        PenSource.MOUSE -> "Mouse (no tablet detected)"
    }
}

/**
 * Window-scoped coordinator for the desktop tablet readers (`TabletWintab`, `TabletInk`,
 * `TabletWheel`, `TabletDial`).
 *
 * **Threading contract:** every native Wintab API call (`WTOpenA`, `WTClose`, `WTEnable`,
 * `WTOverlap`, `WTPacketsGet`, `WTGetA`, `WTSetA`) and every lifecycle timer runs exclusively on
 * `AWT-Windows` (the HWND thread) via [Win32WindowHook.post] and Win32 `SetTimer`/`KillTimer`.
 * Compose snapshot properties ([ink], [wintab], [wheel], [source], [dial], [status]) are published
 * strictly through `EventQueue.invokeLater` guarded by [generation].
 */
internal class DesktopTablet {

    private data class Request(
        val hwnd: Pointer?,
        val onRotation: (Double) -> Unit,
        val onClick: () -> Unit,
        val log: (String) -> Unit,
        val onSample: ((PenContact) -> Unit)?,
        val onEvent: ((String) -> Unit)?,
        val prefer: PenStream,
        val area: TabletWindowArea?,
        val onReconnect: (() -> Unit)?,
    )

    private val generation = AtomicLong(0L)

    @Volatile
    private var request: Request? = null

    @Volatile
    private var windowFocused = true

    @Volatile
    private var packetsSeen = 0L

    @Volatile
    private var shutdownLatch: CountDownLatch? = null

    // Native state owned exclusively by AWT-Windows (the HWND thread).
    private var nativeWintab: TabletWintab? = null
    private var nativeWheel: TabletWheel? = null
    private var nativeInk: TabletInk? = null
    private var nativeWintabApi: WintabApi? = null
    private var nativeLifecycle = TabletLifecycle()
    private var nativeGeneration = 0L
    private var closingWintab = false
    private var lastOverlapRestoreNanos = 0L

    // Dial reader + focus hook managed on the Swing EDT.
    private var dialReader: TabletDial? = null
    private var dialFocus: Pair<Window, WindowFocusListener>? = null

    /** Snapshot state observed by `PageCanvas` during composition (verified by `TabletReaderStateTest`). */
    var ink: TabletInk? by mutableStateOf(null)
        private set

    var wintab: TabletWintab? by mutableStateOf(null)
        private set

    var wheel: TabletWheel? by mutableStateOf(null)
        private set

    var dial by mutableStateOf(false)
        private set

    var source by mutableStateOf(PenSource.MOUSE)
        private set

    var status by mutableStateOf(TabletStatus())
        private set

    /** Unified Wheel & Dial engine and transient click-through canvas HUD. */
    val dialEngine = DialActionEngine()
    val dialHud = DialHudState()

    var dialActiveMode by mutableStateOf(DialMode.ZOOM)
        private set

    var dialHardwareSeen by mutableStateOf(false)
        private set

    var dialChannel by mutableStateOf<String?>(null)
        private set

    val pen: PenContactStream? get() = wintab ?: ink

    val packets: PenPacketSource? get() = wintab ?: ink?.takeIf { source == PenSource.INK }

    fun dialWheelRecently(): Boolean = wheel?.recentDial() == true

    /** Consume the earliest matching Raw Input wheel stamp for Compose's scroll event. */
    fun consumeDialWheel(scrollDeltaX: Float, scrollDeltaY: Float): RawWheelStamp? {
        val stamp = wheel?.consumeStamp(scrollDeltaX, scrollDeltaY) ?: return null
        if (stamp.isDial && (!dialHardwareSeen || dialChannel != "Raw Input")) {
            dialHardwareSeen = true
            dialChannel = "Raw Input"
        }
        return stamp
    }

    /** True when a hardware dial or raw input wheel channel has been observed or is ready. */
    val isDialConnected: Boolean get() = dialHardwareSeen && dialChannel != null

    /** Honest status string for `Settings → Input → Wheel & Dial → Dial status`. */
    fun dialStatusSummary(): String = when {
        isDialConnected -> "$dialChannel \u00B7 ${dialActiveMode.label}"
        dial -> "Windows Wheel ready. Turn dial to detect."
        wheel != null -> "Raw Input ready. Turn dial to detect."
        else -> "Not detected"
    }

    /** Update the active engine mode when Settings' default mode changes — only for Raw Input / non-radial channels. */
    fun onDefaultModeChanged(mode: DialMode) {
        if (defaultModeAppliesLive(dial, dialChannel)) {
            dialEngine.syncDefaultMode(mode)
            dialActiveMode = dialEngine.activeMode
        }
    }

    /** Switch the active Windows radial menu tool explicitly (e.g., button click = Cycle dial mode). */
    fun selectRadialMode(mode: DialMode, hapticDetents: Boolean) {
        dialActiveMode = mode
        dialReader?.selectMode(mode, hapticDetents)
    }

    /** Apply a user-changed haptic-detents toggle without overwriting the active radial tool. */
    fun applyHapticDetents(hapticDetents: Boolean) {
        dialReader?.updateHapticDetents(hapticDetents)
    }

    /** Update active dial mode after a radial menu invocation or click-to-cycle. */
    fun noteDialMode(mode: DialMode, fromRadialHardware: Boolean = false) {
        dialActiveMode = mode
        if (fromRadialHardware) {
            dialHardwareSeen = true
            dialChannel = "Radial Controller"
        }
    }

    /** Mark that a real rotation or click arrived from the Windows `RadialController`. */
    fun noteRadialHardware() {
        if (!dialHardwareSeen || dialChannel != "Radial Controller") {
            dialHardwareSeen = true
            dialChannel = "Radial Controller"
        }
    }

    /** Trigger a safe manual reconnect on the HWND thread (called from Tools menu or Settings). */
    fun reconnect() {
        val target = ink
        if (target != null) {
            target.post(Win32WindowApi.WM_APP_RECONNECT)
        }
        dialReader?.selectTool()
    }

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
        initialDialMode: DialMode = DialMode.ZOOM,
        hapticDetents: Boolean = true,
        onModeSelected: (DialMode) -> Unit = {},
    ) {
        val gen = generation.incrementAndGet()
        windowFocused = window.isFocused
        packetsSeen = 0L
        dialEngine.syncDefaultMode(initialDialMode)
        dialActiveMode = initialDialMode

        val openedWheel = TabletWheel.open(window, log, onNotches = {}, onEvent = onEvent)
        val openedInk = TabletInk.open(
            window = window,
            log = log,
            onSample = onSample,
            onEvent = onEvent,
            onRawInput = { lParam -> nativeWheel?.handle(lParam) },
            onWindowMessage = { msg, wParam, lParam -> handleWindowMessage(gen, msg, wParam, lParam) },
            onPenDetected = { dispatchOnHwnd(gen, TabletEvent.InkPenSeen) },
            windowActive = { windowFocused },
        )
        val wanted = Request(openedInk?.hook?.hwnd, onRotation, onClick, log, onSample, onEvent, prefer, area, onReconnect)
        request = wanted
        nativeWheel = openedWheel
        nativeInk = openedInk
        nativeGeneration = gen
        wheel = openedWheel
        ink = openedInk

        dialReader = TabletDial.open(
            window = window,
            onRotation = onRotation,
            onClick = onClick,
            log = log,
            initialMode = initialDialMode,
            hapticDetents = hapticDetents,
            onModeSelected = onModeSelected,
        )
        dial = dialReader?.attached == true
        attachWindowFocus(window, openedInk)

        if (openedInk != null) {
            openedInk.post(Win32WindowApi.WM_APP_OPEN)
        } else {
            val fallback = if (prefer == PenStream.INK) PenSource.INK else PenSource.MOUSE
            source = fallback
            status = TabletStatus(source = fallback, dial = dial)
        }
    }

    /** Executes strictly on `AWT-Windows` (HWND thread). Returns `true` only for private messages. */
    private fun handleWindowMessage(gen: Long, message: Int, wParam: Long, lParam: Long): Boolean {
        val wanted = request
        if (message == Win32WindowApi.WM_APP_SHUTDOWN) {
            performHwndShutdown()
            return true
        }
        if (gen != nativeGeneration || wanted == null) return false
        when (message) {
            Win32WindowApi.WM_APP_OPEN -> {
                val liveFocused = if (nativeInk?.isForeground() == true) true else windowFocused
                windowFocused = liveFocused
                val actions = nativeLifecycle.handle(TabletEvent.Open(wanted.prefer, liveFocused))
                executeActions(gen, wanted, actions)
                return true
            }
            Win32WindowApi.WM_APP_RECONNECT -> {
                wanted.log("tablet: manual reconnect requested")
                executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.ManualReconnect))
                return true
            }
            Win32WindowApi.WM_APP_FOCUS -> {
                val focused = wParam != 0L
                // Ignore stale EDT windowLostFocus messages that arrive after Win32 reactivated this HWND.
                if (!focused && nativeInk?.isForeground() == true) return true
                windowFocused = focused
                val sig = if (focused && nativeWintab != null) {
                    TabletWintab.querySignature(ensureWintabApi()).also { logSignatureDrift(wanted, "focus", it) }
                } else {
                    null
                }
                executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.WindowFocus(focused, sig)))
                return true
            }
            Win32WindowApi.WM_TIMER -> return handlePrivateTimer(gen, wanted, wParam)
            WintabApi.WT_PACKET,
            WintabApi.WT_INFOCHANGE,
            WintabApi.WT_CTXCLOSE,
            WintabApi.WT_CTXOVERLAP,
            WintabApi.WT_PROXIMITY,
            -> return handleWintabMessage(gen, wanted, message, wParam, lParam)
            InkUser32.WM_DEVICECHANGE -> {
                if (wParam in DEVICE_CHANGES) {
                    nativeWheel?.clearDeviceCache()
                    val event = "device change w=0x${wParam.toString(16)} hasWintab=${nativeWintab != null}"
                    wanted.log(event)
                    wanted.onEvent?.invoke(event)
                    executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.DeviceChange(wParam)))
                }
                return false
            }
            Win32WindowApi.WM_ACTIVATE -> {
                val focused = (wParam and 0xFFFFL) != Win32WindowApi.WA_INACTIVE
                // In-process popups/dropdowns/tooltips transiently take activation; PointerOwnership blocks sheet ink.
                if (!focused && nativeInk?.isSameProcessWindow(lParam) == true) return false
                windowFocused = focused
                val sig = if (focused && nativeWintab != null) {
                    TabletWintab.querySignature(ensureWintabApi()).also { logSignatureDrift(wanted, "focus", it) }
                } else {
                    null
                }
                executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.WindowFocus(focused, sig)))
                return false
            }
            Win32WindowApi.WM_SIZE -> {
                val minimized = wParam == Win32WindowApi.SIZE_MINIMIZED
                executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.GeometryChanged(minimized)))
                return false
            }
            Win32WindowApi.WM_DISPLAYCHANGE, Win32WindowApi.WM_DPICHANGED -> {
                val minimized = nativeInk?.isMinimized() == true
                executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.GeometryChanged(minimized)))
                return false
            }
            else -> return false
        }
    }

    private fun handleWintabMessage(
        gen: Long,
        wanted: Request,
        message: Int,
        wParam: Long,
        lParam: Long,
    ): Boolean {
        return when (message) {
        WintabApi.WT_PACKET -> {
            val active = nativeWintab ?: return false
            if (!active.matchesContext(lParam)) return false
            if (!windowFocused && nativeInk?.isForeground() == true) {
                windowFocused = true
                executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.WindowFocus(true)))
            }
            packetsSeen++
            if (packetsSeen == 1L || packetsSeen % 500L == 0L) {
                wanted.onEvent?.invoke("wintab message #$packetsSeen w=$wParam l=$lParam")
            }
            active.drain()
            true
        }
        WintabApi.WT_INFOCHANGE -> {
            wanted.log("tablet: WT_INFOCHANGE received (w=$wParam l=$lParam)")
            wanted.onEvent?.invoke("wintab WT_INFOCHANGE")
            executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.InfoChange))
            false
        }
        WintabApi.WT_CTXCLOSE -> {
            if (closingWintab) return false
            val active = nativeWintab ?: return false
            if (!active.matchesContext(wParam)) return false
            wanted.log("tablet: WT_CTXCLOSE received")
            wanted.onEvent?.invoke("wintab WT_CTXCLOSE")
            executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.ContextClosed))
            false
        }
        WintabApi.WT_CTXOVERLAP -> {
            val active = nativeWintab ?: return false
            if (!active.matchesContext(wParam)) return false
            if (nativeInk?.isForeground() == true && (lParam and 0xFFFFL) == 0L) {
                val now = System.nanoTime()
                if (now - lastOverlapRestoreNanos >= OVERLAP_RESTORE_INTERVAL_NANOS) {
                    lastOverlapRestoreNanos = now
                    active.setEnabled(enabled = true, bringToTop = true)
                    wanted.log("tablet: WT_CTXOVERLAP restored top overlap")
                }
            }
            false
        }
        WintabApi.WT_PROXIMITY -> {
            val active = nativeWintab ?: return false
            if (!active.matchesContext(wParam)) return false
            val entering = (lParam and 0xFFFFL) != 0L
            val sig = if (entering) {
                TabletWintab.querySignature(ensureWintabApi()).also { logSignatureDrift(wanted, "proximity", it) }
            } else {
                null
            }
            executeActions(gen, wanted, nativeLifecycle.handle(TabletEvent.Proximity(entering, sig, active.isTipDown)))
            false
        }
        else -> false
        }
    }

    private fun logSignatureDrift(wanted: Request, trigger: String, probe: WintabDeviceSignature?) {
        val cur = nativeLifecycle.currentSignature ?: return
        if (probe == null || probe == cur) return
        wanted.log(
            "tablet: signature drifted on $trigger " +
                "(${cur.pressureMax}/${cur.pktRate}Hz -> ${probe.pressureMax}/${probe.pktRate}Hz)",
        )
    }

    private fun handlePrivateTimer(gen: Long, wanted: Request, timerId: Long): Boolean {
        val kind = when (timerId) {
            Win32WindowApi.TIMER_REOPEN -> TabletTimerKind.REOPEN
            Win32WindowApi.TIMER_SIGNATURE_SETTLE -> TabletTimerKind.SIGNATURE_SETTLE
            Win32WindowApi.TIMER_AREA_UPDATE -> TabletTimerKind.AREA_UPDATE
            else -> return false
        }
        nativeInk?.killTimer(timerId)
        val event = when (kind) {
            TabletTimerKind.REOPEN -> {
                val sig = TabletWintab.querySignature(ensureWintabApi())
                TabletEvent.ReopenTimerFired(sig)
            }
            TabletTimerKind.SIGNATURE_SETTLE -> {
                val sig = TabletWintab.querySignature(ensureWintabApi())
                logSignatureDrift(wanted, "settle", sig)
                TabletEvent.SettleTimerFired(sig, nativeWintab?.isTipDown == true)
            }
            TabletTimerKind.AREA_UPDATE -> TabletEvent.AreaTimerFired(nativeInk?.isMinimized() == true)
        }
        executeActions(gen, wanted, nativeLifecycle.handle(event))
        return true
    }

    private fun dispatchOnHwnd(gen: Long, event: TabletEvent) {
        if (gen != nativeGeneration) return
        val wanted = request ?: return
        executeActions(gen, wanted, nativeLifecycle.handle(event))
    }

    private fun executeActions(gen: Long, wanted: Request, actions: List<TabletAction>) {
        for (action in actions) {
            when (action) {
                TabletAction.OpenWintab -> openNativeWintab(gen, wanted)
                is TabletAction.CloseWintab -> closeNativeWintab(gen, action.emitSyntheticLift)
                is TabletAction.EnableWintab -> nativeWintab?.setEnabled(action.enabled, action.bringToTop)
                TabletAction.EmitSyntheticLift -> {
                    nativeWintab?.emitSyntheticLift()
                    nativeInk?.emitSyntheticLift()
                }
                TabletAction.RefreshPressure -> {
                    val active = nativeWintab ?: continue
                    active.refreshPressureMax()
                    publishState(gen, active, nativeLifecycleCurrentSource())
                }
                TabletAction.UpdateAreaAndMapping -> nativeWintab?.updateGeometry(wanted.area)
                is TabletAction.ScheduleTimer -> nativeInk?.setTimer(timerIdOf(action.kind), action.delayMs)
                is TabletAction.CancelTimer -> nativeInk?.killTimer(timerIdOf(action.kind))
                TabletAction.NotifyReconnect -> {
                    wanted.onReconnect?.invoke()
                    dialReader?.resyncToolAsync()
                }
                is TabletAction.PublishSource -> publishState(gen, nativeWintab, action.source)
            }
        }
    }

    private fun openNativeWintab(gen: Long, wanted: Request) {
        val prev = nativeWintab
        nativeWintab = null
        if (prev != null) {
            closingWintab = true
            try { prev.close() } finally { closingWintab = false }
        }
        val hwnd = wanted.hwnd ?: return
        val api = ensureWintabApi()
        val opened = TabletWintab.open(
            hwnd = hwnd,
            log = wanted.log,
            onSample = wanted.onSample,
            onEvent = wanted.onEvent,
            area = wanted.area,
            windowActive = { windowFocused },
            cachedApi = api,
            onStatusChanged = { publishState(gen, nativeWintab, nativeLifecycleCurrentSource()) },
        )
        nativeWintab = opened
        val nextActions = if (opened != null) {
            nativeLifecycle.handle(TabletEvent.WintabOpened(opened.signature))
        } else {
            nativeLifecycle.handle(TabletEvent.WintabOpenFailed)
        }
        executeActions(gen, wanted, nextActions)
    }

    private fun closeNativeWintab(gen: Long, emitSyntheticLift: Boolean) {
        val prev = nativeWintab
        nativeWintab = null
        if (prev != null) {
            closingWintab = true
            try {
                if (emitSyntheticLift) prev.emitSyntheticLift()
                prev.close()
            } finally {
                closingWintab = false
            }
        }
        publishState(gen, null, nativeLifecycleCurrentSource())
    }

    private fun nativeLifecycleCurrentSource(): PenSource =
        when {
            nativeWintab != null -> PenSource.WINTAB
            nativeLifecycle.prefer == PenStream.INK || nativeLifecycle.inkPenSeen -> PenSource.INK
            else -> PenSource.MOUSE
        }

    private fun publishState(gen: Long, activeWintab: TabletWintab?, activeSource: PenSource) {
        val nextStatus = TabletStatus(
            source = activeSource,
            deviceName = activeWintab?.deviceName,
            pressureMax = activeWintab?.pressureMax ?: 0,
            packetRateHz = activeWintab?.pktRate ?: 0,
            dial = dial,
        )
        EventQueue.invokeLater {
            if (generation.get() != gen) return@invokeLater
            wintab = activeWintab
            source = activeSource
            status = nextStatus
            ink?.emitPackets = (activeWintab == null)
        }
    }

    private fun ensureWintabApi(): WintabApi? {
        if (nativeWintabApi == null) nativeWintabApi = TabletWintab.loadApi()
        return nativeWintabApi
    }

    private fun attachWindowFocus(window: Window, targetInk: TabletInk?) {
        dialFocus?.let { (held, listener) -> held.removeWindowFocusListener(listener) }
        dialFocus = null
        val listener = object : WindowFocusListener {
            override fun windowGainedFocus(event: WindowEvent?) {
                dialReader?.syncOnWindowFocus()
                targetInk?.post(Win32WindowApi.WM_APP_FOCUS, 1L, 0L)
            }

            override fun windowLostFocus(event: WindowEvent?) {
                targetInk?.post(Win32WindowApi.WM_APP_FOCUS, 0L, 0L)
            }
        }
        window.addWindowFocusListener(listener)
        dialFocus = window to listener
    }

    private fun performHwndShutdown() {
        nativeInk?.killTimer(Win32WindowApi.TIMER_REOPEN)
        nativeInk?.killTimer(Win32WindowApi.TIMER_SIGNATURE_SETTLE)
        nativeInk?.killTimer(Win32WindowApi.TIMER_AREA_UPDATE)
        nativeWintab?.close()
        nativeWintab = null
        nativeWheel?.close()
        nativeWheel = null
        nativeInk?.close()
        nativeInk = null
        nativeGeneration = 0L
        shutdownLatch?.countDown()
    }

    fun close() {
        generation.incrementAndGet()
        request = null
        dialFocus?.let { (window, listener) -> window.removeWindowFocusListener(listener) }
        dialFocus = null
        dialReader?.close()
        dialReader = null

        val targetInk = nativeInk
        if (targetInk != null) {
            val latch = CountDownLatch(1)
            shutdownLatch = latch
            val posted = targetInk.post(Win32WindowApi.WM_APP_SHUTDOWN)
            val completed = posted && latch.await(SHUTDOWN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            shutdownLatch = null
            if (!completed) {
                runCatching { performHwndShutdown() }
            }
        } else {
            runCatching { performHwndShutdown() }
        }

        wintab = null
        wheel = null
        ink = null
        source = PenSource.MOUSE
        dial = false
        dialActiveMode = DialMode.ZOOM
        dialHardwareSeen = false
        dialChannel = null
        dialEngine.reset()
        dialHud.clear()
        status = TabletStatus()
    }

    private fun timerIdOf(kind: TabletTimerKind): Long = when (kind) {
        TabletTimerKind.REOPEN -> Win32WindowApi.TIMER_REOPEN
        TabletTimerKind.SIGNATURE_SETTLE -> Win32WindowApi.TIMER_SIGNATURE_SETTLE
        TabletTimerKind.AREA_UPDATE -> Win32WindowApi.TIMER_AREA_UPDATE
    }

    internal companion object {
        const val SHUTDOWN_TIMEOUT_MS = 300L
        private const val OVERLAP_RESTORE_INTERVAL_NANOS = 250_000_000L

        /** True when changing Settings' Default mode should immediately update the active engine mode. */
        fun defaultModeAppliesLive(dialAttached: Boolean, dialChannel: String?): Boolean =
            !dialAttached || dialChannel == "Raw Input"

        val DEVICE_CHANGES = setOf(
            InkUser32.DBT_DEVICEARRIVAL,
            InkUser32.DBT_DEVICEREMOVECOMPLETE,
            InkUser32.DBT_DEVNODES_CHANGED,
        )
    }
}
