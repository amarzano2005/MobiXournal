package com.mobixournal.desktop.ink
import com.mobixournal.desktop.sheet.PageInkGesture
import com.mobixournal.desktop.sheet.number

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.mobixournal.render.PressureCurve
import java.awt.Window
import kotlin.math.PI

/**
 * **Wintab** — the tablet's own packet stream, and the one this machine actually delivers.
 *
 * The measurement (`--probe-tablet`, `docs/desktop-workstation.md`) settled both attempts that came
 * before: Windows sends this pen **no `WM_POINTER` at all** (every contact arrives as a mouse message
 * with `pressure = 1.0`), while `wintab32.dll` — the driver's own library, in `System32` — declares a
 * full set of axes: `x` 0…50800, `y` 0…31750, **pressure 0…16383**, and an orientation triple at 0…3600
 * tenths of a degree. Xournal++ reads the same pen perfectly because it reads *this* stream, at the
 * tablet's own packet rate, rather than the desktop's coalesced mouse moves.
 *
 * The earlier "Wintab has no axes" reading was a constants bug, not a hardware fact: `wintab.h` puts
 * `DVC_X` at **12** and `DVC_NPRESSURE` at **15**, not at 1 and 7. The indices below are quoted from the
 * header (see the constants on [WintabApi]) and the ones the packet decodes are asserted by
 * `TabletWintabTest`.
 *
 * Like `TabletInk`, this is **not a second input path**: a packet is a *reading*, folded into the
 * Compose pointer the same physical contact produced (`PageInkGesture.inkPointer`), so one contact is
 * still one sample and the stroke is still committed once. A context is opened on the window
 * (`WTOpenA`), its packets arrive as `WT_PACKET` messages through the subclassed window procedure
 * `TabletInk` installed, and each one becomes a [PenContact] kept for 120 ms exactly as the Ink reader's
 * is.
 */
internal interface WintabApi : Library {

    fun WTInfoA(category: Int, index: Int, buffer: Pointer?): Int

    fun WTOpenA(hwnd: Pointer?, context: WintabLogContext, enable: Boolean): Pointer?

    fun WTClose(context: Pointer?): Boolean

    fun WTPacket(context: Pointer?, serial: Int, packet: Pointer?): Boolean

    fun WTPacketsGet(context: Pointer?, maximum: Int, packets: Pointer?): Int

    companion object {
        /** Info categories and the device indices this reader asks about (`wintab.h`). */
        const val WTI_INTERFACE = 1
        const val IFC_SPECVERSION = 2
        const val WTI_DEVICES = 100
        const val DVC_NPRESSURE = 15
        const val DVC_ORIENTATION = 17

        /** The default **system** context: coordinates already mapped to the screen. */
        const val WTI_DEFSYSCTX = 4

        /** The default **device** context: the template a context of the window's own is built from. */
        const val WTI_DEFCONTEXT = 3

        /** The device's own x and y axes, in the driver's counts. */
        const val DVC_X = 12
        const val DVC_Y = 13

        /** `CXO_MESSAGES`: deliver `WT_PACKET` to the window that opened the context. */
        const val CXO_MESSAGES = 0x0004

        /**
         * `CXO_SYSTEM`: the driver maps coordinates to the **screen** and ignores `lcIn`/`lcOut`.
         *
         * The default system context has it set, so a context that maps an active area has to clear it —
         * otherwise the narrowed rectangle is written and never read.
         */
        const val CXO_SYSTEM = 0x0001

        /** `WT_PACKET`'s message number (`_WT_PACKET(WT_DEFBASE)`, `WT_DEFBASE` = 0x7FF0). */
        const val WT_PACKET = 0x7FF0

        /** Packet masks: what the context reports, in the order the struct decodes them. */
        const val PK_STATUS = 0x0002
        const val PK_BUTTONS = 0x0040
        const val PK_X = 0x0080
        const val PK_Y = 0x0100
        const val PK_NORMAL_PRESSURE = 0x0400
        const val PK_ORIENTATION = 0x1000

        /** Packet status bits used here. */
        const val TPS_INVERT = 0x0010

        /** `TPS_PROXIMITY`: the pen is inside the tablet's sensing range — hovering or drawing. */
        const val TPS_PROXIMITY = 0x0002

        /** The button number a pen's tip reports in `pkButtons`. */
        const val BTN_TIP = 1

        /**
         * The button a pen's **first side (barrel) button** reports. Wintab numbers a pen's buttons from
         * 1, the tip being 1; a driver that numbers it another way is still read correctly — see
         * [WintabButtons].
         */
        const val BTN_STYLUS = 2

        /** `pkButtons`' low word: the buttons that are down. The high word is Wintab's change mask. */
        const val BUTTON_WORD_MASK = 0xFFFF

        /** `TU_CIRCLE`: orientation angles are in tenths of a degree. */
        const val TU_CIRCLE = 3
    }
}

/**
 * The pen's **buttons**, decoded from a packet's `pkButtons`.
 *
 * Wintab puts one bit per button in the low word ([WintabApi.BUTTON_WORD_MASK]) and its own change mask
 * above it, so the high word is masked away here rather than at every call site — a change flag read as a
 * button would be a press that never ends.
 *
 * The **tip** is [WintabApi.BTN_TIP]; the **barrel** is *any other button that is down*. That is the honest
 * reading on a device whose driver declares its button count rather than its meaning: the first side
 * button is normally number 2, and a pen whose firmware numbered it 3 would otherwise have a button the
 * window cannot see. It is also exactly what the `--probe-tablet` measurement is asked to confirm — a bit
 * that is not the tip's, set while the button is held and cleared on release.
 *
 * Pure over an `Int`, so the decode is a JVM test with no JNA and no tablet (`TabletWintabTest`).
 */
internal data class WintabButtons(val tip: Boolean, val barrel: Boolean) {

    companion object {

        /** The decode of one packet's `pkButtons`. */
        fun of(buttons: Int): WintabButtons {
            val word = buttons and WintabApi.BUTTON_WORD_MASK
            val tip = word and WintabApi.BTN_TIP != 0
            val sides = word and WintabApi.BTN_TIP.inv()
            return WintabButtons(tip = tip, barrel = sides != 0)
        }
    }
}

/** `AXIS`, as `WTInfoA` fills it. */
internal class WintabAxis : Structure() {
    @JvmField var axMin: Int = 0
    @JvmField var axMax: Int = 0
    @JvmField var axUnits: Int = 0
    @JvmField var axResolution: Int = 0

    override fun getFieldOrder(): List<String> = listOf("axMin", "axMax", "axUnits", "axResolution")
}

/**
 * `LOGCONTEXT`, the context description `WTInfoA` fills and `WTOpenA` takes.
 *
 * Its 172-byte size on x64 is asserted by `TabletWintabTest`: a struct that drifted would make
 * `WTOpenA` open a context out of a field it read as garbage, or none at all.
 */
internal class WintabLogContext : Structure() {
    @JvmField var name: ByteArray = ByteArray(40)
    @JvmField var options: Int = 0
    @JvmField var status: Int = 0
    @JvmField var locks: Int = 0
    @JvmField var msgBase: Int = 0
    @JvmField var device: Int = 0
    @JvmField var pktRate: Int = 0
    @JvmField var pktData: Int = 0
    @JvmField var pktMode: Int = 0
    @JvmField var moveMask: Int = 0
    @JvmField var btnDnMask: Int = 0
    @JvmField var btnUpMask: Int = 0
    @JvmField var inOrgX: Int = 0
    @JvmField var inOrgY: Int = 0
    @JvmField var inOrgZ: Int = 0
    @JvmField var inExtX: Int = 0
    @JvmField var inExtY: Int = 0
    @JvmField var inExtZ: Int = 0
    @JvmField var outOrgX: Int = 0
    @JvmField var outOrgY: Int = 0
    @JvmField var outOrgZ: Int = 0
    @JvmField var outExtX: Int = 0
    @JvmField var outExtY: Int = 0
    @JvmField var outExtZ: Int = 0
    @JvmField var sensX: Int = 0
    @JvmField var sensY: Int = 0
    @JvmField var sensZ: Int = 0
    @JvmField var sysMode: Int = 0
    @JvmField var sysOrgX: Int = 0
    @JvmField var sysOrgY: Int = 0
    @JvmField var sysExtX: Int = 0
    @JvmField var sysExtY: Int = 0
    @JvmField var sysSensX: Int = 0
    @JvmField var sysSensY: Int = 0

    override fun getFieldOrder(): List<String> = listOf(
        "name", "options", "status", "locks", "msgBase", "device", "pktRate",
        "pktData", "pktMode", "moveMask", "btnDnMask", "btnUpMask",
        "inOrgX", "inOrgY", "inOrgZ", "inExtX", "inExtY", "inExtZ",
        "outOrgX", "outOrgY", "outOrgZ", "outExtX", "outExtY", "outExtZ",
        "sensX", "sensY", "sensZ", "sysMode",
        "sysOrgX", "sysOrgY", "sysExtX", "sysExtY", "sysSensX", "sysSensY",
    )

    companion object {
        /** `sizeof(LOGCONTEXT)` as the driver's own header lays it out on x64. */
        const val SIZE_BYTES = 172
    }
}

/**
 * A packet, in the order the mask's bits put its fields: status, buttons, x, y, pressure, orientation.
 *
 * The mask is [WintabApi]'s own (`PK_STATUS | PK_BUTTONS | PK_X | PK_Y | PK_NORMAL_PRESSURE |
 * PK_ORIENTATION`), so the struct is this shell's declaration of what it asked for rather than a guess
 * about the driver's idea of the layout.
 */
internal class WintabPacket(pointer: Pointer? = null) : Structure(pointer) {
    @JvmField var status: Int = 0
    @JvmField var buttons: Int = 0
    @JvmField var x: Int = 0
    @JvmField var y: Int = 0
    @JvmField var pressure: Int = 0
    @JvmField var azimuth: Int = 0
    @JvmField var altitude: Int = 0
    @JvmField var twist: Int = 0

    override fun getFieldOrder(): List<String> = listOf(
        "status", "buttons", "x", "y", "pressure", "azimuth", "altitude", "twist",
    )
}

/**
 * The system context's y axis, in Windows screen pixels.
 *
 * Measured on this machine — and then confirmed in the context itself: `WTInfo` reports
 * `sysOrgY = 0, sysExtY = 1440`, i.e. the system coordinate runs **upward from the bottom** of a 1440-pixel
 * desktop, and a contact the pointer put at screen `y = 415` arrived as system `y = 1025` (`1440 − 1025`).
 * A driver that declares a negative extent has already reversed the axis, and its reading is taken as it
 * comes.
 *
 * This is a reading of the driver's own numbers, not a guess: the earlier "whichever reading lands inside
 * the window" heuristic failed exactly where both readings fit inside a tall window.
 */
internal data class ScreenYMapping(private val bottom: Int, val bottomUp: Boolean) {

    /** The Windows screen pixel for a system coordinate [y]. */
    fun of(y: Int): Int = if (bottomUp) bottom - y else y

    fun describe(): String =
        if (bottomUp) "bottom-up from $bottom" else "already top-down (sysExtY is negative)"

    companion object {
        /** From `LOGCONTEXT.sysOrgY`/`sysExtY`. */
        fun of(sysOrgY: Int, sysExtY: Int): ScreenYMapping =
            if (sysExtY >= 0) ScreenYMapping(sysOrgY + sysExtY, bottomUp = true) else ScreenYMapping(sysOrgY, false)
    }
}

/**
 * The window's Wintab reader: one context, the newest packet, and nothing else.
 *
 * [open] answers null on a host without the driver or without a pressure axis, and the window then keeps
 * whichever stream it had — the status bar says which.
 */
internal class TabletWintab private constructor(
    private val api: WintabApi,
    private val user32: InkUser32,
    private val hwnd: Pointer,
    private val context: Pointer,
    /** How the driver's system y maps onto Windows screen pixels. */
    private val screenY: ScreenYMapping,
    /** The driver's full-scale pressure reading, 0 when it declares pressure but no range. */
    @Volatile
    private var pressureMax: Int,
    /**
     * Whether the context is the **system** one, whose coordinates are screen pixels.
     *
     * A context of the window's own maps the device onto `lcOut`, which for a window context is its client
     * area — so its packet's `x`/`y` arrive as client pixels and must not be put through `ScreenToClient` a
     * second time.
     */
    private val systemSpace: Boolean,
    private val log: (String) -> Unit,
    private val onSample: ((PenContact) -> Unit)?,
    private val onEvent: ((String) -> Unit)?,
    /** True while the owning window is focused; unfocused packets clear contact without starting strokes. */
    private val windowActive: () -> Boolean = { true },
) : PenContactStream, PenPacketSource, AutoCloseable {

    @Volatile
    private var latest: PenContact? = null

    /** The canvases listening for packets; a stroke is drawn by the one the pen is over. */
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(PenPacket) -> Unit>()

    override fun listen(listener: (PenPacket) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    /** Whether the previous packet had the tip down, so a stroke's first packet can be logged. */
    private var wasTip = false

    /** The previous packet's button word, so the probe can log one line per **edge** and not per packet. */
    private var lastButtons = -1

    /**
     * Whether this driver reports `TPS_PROXIMITY` at all.
     *
     * Only then can a packet mean "the pen has left". A driver that leaves the status at zero would
     * otherwise have every lift read as the pen leaving the tablet, which would hide the ring between
     * two hovering moves.
     */
    private var sawProximity = false

    /** Packets decoded this session, for the probe's counter. */
    @Volatile
    var samples: Int = 0
        private set

    /** Batch size per drain — the driver queues packets faster than one message can be handled. */
    private val batch = com.sun.jna.Memory((WintabPacket().size() * MAX_BATCH).toLong())

    /**
     * Drain a `WT_PACKET`: every packet the driver has queued, newest last.
     *
     * `WTPacketsGet` rather than `WTPacket(hCtx, serial, …)` on purpose. The measurement in the probe
     * showed the message arriving **400 times a second**, and the two arguments the driver sends do not
     * carry a serial this reader can use — decoding them produced no sample at all. Reading the queue by
     * the context handle instead is what Wintab's own documentation recommends for a high-rate device,
     * and it cannot lose a packet to a message that was coalesced away.
     *
     * A lift clears the contact, so a mouse stroke that follows can never wear a stale pressure; a
     * hovering pen reports packets with no tip button, and those are not contacts.
     */
    fun drain() {
        val size = WintabPacket().size()
        val read = runCatching { api.WTPacketsGet(context, MAX_BATCH, batch) }.getOrDefault(0)
        if (read <= 0) return
        for (index in 0 until read.coerceAtMost(MAX_BATCH)) {
            val packet = WintabPacket(batch.share(index.toLong() * size))
            packet.read()
            consume(packet)
        }
    }

    /** Re-read `DVC_NPRESSURE.axMax` from the driver; updates [pressureMax] when the range changed. */
    fun refreshPressureMax(): Int {
        val axis = WintabAxis()
        val bytes = runCatching {
            api.WTInfoA(WintabApi.WTI_DEVICES, WintabApi.DVC_NPRESSURE, axis.pointer)
        }.getOrDefault(0)
        if (bytes <= 0) return pressureMax
        axis.read()
        val previous = pressureMax
        if (axis.axMax > 0 && axis.axMax != previous) {
            pressureMax = axis.axMax
            log("wintab: pressure range updated 0..$previous -> 0..${axis.axMax}")
        }
        return pressureMax
    }

    private fun consume(packet: WintabPacket) {
        val word = packet.buttons and WintabApi.BUTTON_WORD_MASK
        val buttons = WintabButtons.of(packet.buttons)
        if (!windowActive()) {
            latest = null
            if (wasTip) {
                val lift = PenContact.of(packet, pressureMax, System.nanoTime())
                emit(packet, lift, tip = false, near = false, barrel = false)
            }
            lastButtons = -1
            return
        }
        if (packet.pressure > pressureMax && pressureMax > 0) {
            val refreshed = refreshPressureMax()
            val adjusted = effectivePressureMax(refreshed, packet.pressure)
            if (adjusted > refreshed) {
                pressureMax = adjusted
                log("wintab: pressure reading ${packet.pressure} exceeded range, raised to 0..$adjusted")
            }
        }
        val onGlass = buttons.tip || packet.pressure > 0
        val inProximity = packet.status and WintabApi.TPS_PROXIMITY != 0
        if (inProximity) sawProximity = true
        // "Near" is the driver's own answer when it has one; a driver that never sets the bit keeps the
        // pen permanently near, which is the reading that cannot hide a ring that should be showing.
        val near = !sawProximity || inProximity
        // One line per **button edge**, which is the reading `--probe-tablet` exists to take: the stream
        // runs at 400 packets a second, so a line per packet would bury the press it is looking for.
        if (word != lastButtons) {
            lastButtons = word
            onEvent?.invoke(
                "wintab buttons buttons=0x${word.toString(16)} tip=${buttons.tip} " +
                    "barrel=${buttons.barrel} pressure=${packet.pressure} near=$near",
            )
        }
        val sample = PenContact.of(packet, pressureMax, System.nanoTime())
        if (!onGlass) {
            latest = null
            // The lift is a packet too, and it is what ends a stroke: a canvas that drew from these
            // never waits for the mouse message Windows may or may not send for the same contact.
            emit(packet, sample, tip = false, near = near, barrel = buttons.barrel)
            return
        }
        latest = sample
        samples++
        if (samples % 200 == 1) {
            onEvent?.invoke(
                "wintab sample ${sample.describe()} buttons=0x${word.toString(16)} " +
                    "barrel=${buttons.barrel}",
            )
        }
        emit(packet, sample, tip = true, near = near, barrel = buttons.barrel)
        onSample?.invoke(sample)
    }

    /**
     * A packet's screen coordinates as the window's client pixels, or null when it cannot be converted.
     *
     * The y axis is read through [screenY]'s mapping and then `ScreenToClient` applies the window's own
     * position — so the canvas only has to subtract its own corner.
     */
    private fun clientPoint(x: Int, y: Int): InkPoint? {
        if (!systemSpace) return InkPoint().apply { this.x = x; this.y = y }
        val point = InkPoint().apply {
            this.x = x
            this.y = screenY.of(y)
        }
        return if (runCatching { user32.ScreenToClient(hwnd, point) }.getOrDefault(false)) point else null
    }

    /** One packet to every listening canvas, in the window's client pixels. */
    private fun emit(packet: WintabPacket, sample: PenContact, tip: Boolean, near: Boolean, barrel: Boolean) {
        // The context is the system one, so x/y are screen pixels; the canvas needs client pixels, and
        // the y axis's direction is settled by which reading lands inside the window.
        val point = clientPoint(packet.x, packet.y) ?: return
        // One line at each stroke's first packet: the raw reading beside the converted one, which is how
        // a scale or an origin error in the mapping is seen instead of guessed at.
        if (tip && !wasTip) {
            onEvent?.invoke(
                "wintab stroke start screen=${packet.x},${packet.y} client=${point.x},${point.y}",
            )
        }
        wasTip = tip
        if (listeners.isEmpty()) return
        val next = PenPacket(
            x = point.x.toFloat(),
            y = point.y.toFloat(),
            pressure = sample.pressure,
            tiltRad = sample.tiltRad,
            azimuthRad = sample.azimuthRad,
            rotationRad = sample.rotationRad,
            tip = tip,
            near = near,
            barrel = barrel,
            eraser = sample.eraser,
            atNanos = sample.atNanos,
        )
        for (listener in listeners) {
            runCatching { listener(next) }
        }
    }

    override fun contact(): PenContact? {
        val contact = latest ?: return null
        return if (contact.fresh(System.nanoTime(), CONTACT_MS)) contact else null
    }

    override fun close() {
        runCatching { api.WTClose(context) }
        latest = null
        wasTip = false
        lastButtons = -1
    }

    companion object {

        /** How old a packet may be and still belong to the pointer event being handled. */
        const val CONTACT_MS = 120L

        /** Packets read per `WT_PACKET` — a 400 Hz stream queues several between two messages. */
        const val MAX_BATCH = 32

        /**
         * Open a context on [window], or answer null with the reason logged.
         *
         * [onPacket] receives every `WT_PACKET`'s serial number from the window procedure; the caller is
         * `DesktopTablet`, which hands it `TabletInk`'s message hook — one window procedure, two readers.
         */
        fun open(
            window: Window,
            log: (String) -> Unit,
            onSample: ((PenContact) -> Unit)? = null,
            onEvent: ((String) -> Unit)? = null,
            /** The part of the surface to map, or null for the driver's system context. */
            area: TabletWindowArea? = null,
            /** True while the owning window is focused; unfocused packets do not draw. */
            windowActive: () -> Boolean = { true },
        ): TabletWintab? {
            val api = runCatching {
                Native.load("wintab32", WintabApi::class.java) as WintabApi
            }.getOrElse {
                log("wintab: not loadable (${it.message})")
                return null
            }
            val hwnd = runCatching { Native.getWindowPointer(window) }.getOrNull()
            if (hwnd == null) {
                log("wintab: the window has no handle yet")
                return null
            }
            val pressure = WintabAxis()
            val pressureBytes = api.WTInfoA(WintabApi.WTI_DEVICES, WintabApi.DVC_NPRESSURE, pressure.pointer)
            pressure.read()
            if (pressureBytes <= 0 || pressure.axMax <= 0) {
                log("wintab: the driver declares no pressure axis")
                return null
            }
            val context = WintabLogContext()
            val filled = api.WTInfoA(WintabApi.WTI_DEFSYSCTX, 0, context.pointer)
            if (filled <= 0) {
                log("wintab: no default context")
                return null
            }
            context.read()
            context.options = context.options or WintabApi.CXO_MESSAGES
            context.msgBase = WintabApi.WT_PACKET
            context.pktData = WintabApi.PK_STATUS or WintabApi.PK_BUTTONS or WintabApi.PK_X or
                WintabApi.PK_Y or WintabApi.PK_NORMAL_PRESSURE or WintabApi.PK_ORIENTATION
            context.pktMode = 0
            // The active area, when Settings asked for one: the device context's own `lcIn`/`lcOut` narrow
            // the surface onto the window's client area. A driver that will not describe its axes, or a
            // context it refuses to open, keeps the system one below — an area that cannot be mapped is
            // one row that did not happen, never a pen that stopped drawing.
            val narrow = area?.let { deviceContext(api, window, context, it, log) }
            context.write()
            val handle = api.WTOpenA(hwnd, context, true)
            if (handle == null) {
                log("wintab: WTOpenA refused")
                return null
            }
            val discarded = flushStalePackets(api, handle)
            if (discarded > 0) log("wintab: flushed $discarded stale queued packet(s) on open")
            val systemSpace = narrow == null
            if (!systemSpace) log("wintab: ${area?.describe()}, mapped onto the window's client area")
            val user32 = runCatching {
                Native.load("user32", InkUser32::class.java) as InkUser32
            }.getOrElse {
                log("wintab: user32 unavailable (${it.message})")
                return null
            }
            val screenY = ScreenYMapping.of(context.sysOrgY, context.sysExtY)
            log("wintab: y ${screenY.describe()} (sysOrgY=${context.sysOrgY} sysExtY=${context.sysExtY})")
            log(
                "wintab: context opened, pressure 0..${pressure.axMax}, " +
                    "rate ${context.pktRate}/s, mask 0x${context.pktData.toString(16)}",
            )
            // The window's own geometry, so a coordinate that looks wrong can be attributed: screen
            // pixels, client pixels and the display's scale factor belong together in one reading.
            // Wrapped, because a window that is not on screen yet has no location to report.
            runCatching {
                val scale = window.graphicsConfiguration.defaultTransform.scaleX
                val insets = window.insets
                log(
                    "wintab: window origin ${window.locationOnScreen} scale=$scale " +
                        "insets=${insets.left},${insets.top}",
                )
            }.onFailure { log("wintab: window geometry unavailable (${it.message})") }
            return TabletWintab(
                api, user32, hwnd, handle, screenY, pressure.axMax, systemSpace, log, onSample, onEvent,
                windowActive = windowActive,
            )
        }

        /** Drain any leftover packets queued by the driver immediately after opening a context. */
        private fun flushStalePackets(api: WintabApi, context: Pointer): Int {
            val size = WintabPacket().size()
            val buffer = com.sun.jna.Memory((size * MAX_BATCH).toLong())
            var total = 0
            repeat(MAX_FLUSH_PASSES) {
                val read = runCatching { api.WTPacketsGet(context, MAX_BATCH, buffer) }.getOrDefault(0)
                if (read <= 0) return total
                total += read
                if (read < MAX_BATCH) return total
            }
            return total
        }

        /** Maximum drain passes on open so a noisy driver cannot stall the UI thread. */
        private const val MAX_FLUSH_PASSES = 8

        /**
         * Narrow [context] to [area] and answer true, or answer false with the reason logged.
         *
         * `lcIn*` is in the driver's own counts (the device axes `DVC_X`/`DVC_Y`, 0…50800 × 0…31750 on this
         * tablet) and `lcOut*` is the window's client area — the y extent is **negative** so the out space runs
         * downward from the top-left corner, which is what Compose's pointer coordinates are.
         */
        private fun deviceContext(
            api: WintabApi,
            window: Window,
            context: WintabLogContext,
            area: TabletWindowArea,
            log: (String) -> Unit,
        ): Boolean {
            val x = WintabAxis()
            val y = WintabAxis()
            api.WTInfoA(WintabApi.WTI_DEVICES, WintabApi.DVC_X, x.pointer)
            api.WTInfoA(WintabApi.WTI_DEVICES, WintabApi.DVC_Y, y.pointer)
            x.read()
            y.read()
            val inX = TabletAreaMap.deviceSpan(x.axMin, x.axMax, area.x0, area.x1)
            val inY = TabletAreaMap.deviceSpan(y.axMin, y.axMax, area.y0, area.y1)
            if (inX == null || inY == null) {
                log("wintab: the driver declares no usable axes (x ${x.axMin}..${x.axMax}, y ${y.axMin}..${y.axMax})")
                return false
            }
            val size = runCatching { window.insets.let { window.width - it.left - it.right to window.height - it.top - it.bottom } }
                .getOrNull()
            if (size == null || size.first <= 0 || size.second <= 0) {
                log("wintab: the window has no client area yet, so the area cannot be mapped")
                return false
            }
            // The area only exists in a context the driver maps itself: the screen mapping would ignore
            // every field below and keep reporting screen pixels.
            context.options = context.options and WintabApi.CXO_SYSTEM.inv()
            context.inOrgX = inX.first
            context.inExtX = inX.second
            context.inOrgY = inY.first
            context.inExtY = inY.second
            context.outOrgX = 0
            context.outOrgY = 0
            context.outExtX = size.first
            context.outExtY = -size.second
            return true
        }
    }
}

/**
 * Reads one packet in the editor's units, the way `PenContact.of(PenPointerInfo)` reads Windows Ink's.
 *
 * Wintab's pressure is `0..axMax` (16383 on this tablet, fourteen bits), its orientation is three
 * angles in **tenths of a degree** with `altitude` measured up from the tablet's surface — 900 for a pen
 * held upright — and `TPS_INVERT` is the eraser end. Azimuth 0 is `away from the user`, the same
 * convention as Windows Ink's, so a stroke drawn under either reader leans the same way.
 */
internal fun effectivePressureMax(declaredMax: Int, observedPressure: Int): Int =
    maxOf(declaredMax, observedPressure)

internal fun PenContact.Companion.of(
    packet: WintabPacket,
    pressureMax: Int,
    atNanos: Long,
): PenContact {
    val pressure = if (pressureMax > 0) PressureCurve.reading(packet.pressure.toFloat(), pressureMax.toFloat()) else null
    val hasOrientation = packet.azimuth != 0 || packet.altitude != 0 || packet.twist != 0
    // The altitude's own zero is the glass, so a pen lying on it is 90° from vertical.
    val tilt = if (hasOrientation) ((90 - packet.altitude / 10.0) * PI / 180.0).coerceAtLeast(0.0) else null
    val azimuth = if (hasOrientation) {
        ((packet.azimuth / 10.0) * PI / 180.0).mod(2.0 * PI)
    } else {
        null
    }
    return PenContact(
        pressure = pressure,
        tiltRad = tilt?.toFloat(),
        azimuthRad = azimuth?.toFloat(),
        rotationRad = if (hasOrientation) ((packet.twist / 10.0) * PI / 180.0).toFloat() else null,
        eraser = packet.status and WintabApi.TPS_INVERT != 0,
        rawPressure = packet.pressure,
        // The same bits `PenContact.mask` uses for Windows Ink — pressure, rotation, tilt x and y — so
        // one diagnostics log reads both streams.
        mask = 0x01 or (if (hasOrientation) 0x02 or 0x04 or 0x08 else 0),
        atNanos = atNanos,
    )
}
