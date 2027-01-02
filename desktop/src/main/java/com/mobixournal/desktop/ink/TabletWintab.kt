package com.mobixournal.desktop.ink

import com.mobixournal.render.PressureCurve
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI

/**
 * **Wintab** — the tablet's own packet stream, opened and driven exclusively on the HWND thread.
 *
 * Native ABI types and constants live in [WintabNative.kt]; hot-plug and focus policy live in
 * [TabletLifecycle.kt]. Like `TabletInk`, this reader is a single contact/packet source: each
 * `WT_PACKET` drains the driver queue via `WTPacketsGet`, converts coordinates to client pixels,
 * and delivers [PenPacket] readings to subscribed canvases.
 */
internal class TabletWintab private constructor(
    private val api: WintabApi,
    private val user32: InkUser32,
    private val windowApi: Win32WindowApi?,
    private val hwnd: Pointer,
    private val context: Pointer,
    val deviceIndex: Int,
    val pktRate: Int,
    val deviceName: String,
    /** How the driver's system y maps onto Windows screen pixels. */
    @Volatile
    private var screenY: ScreenYMapping,
    /** The driver's full-scale pressure reading, 0 when it declares pressure but no range. */
    @Volatile
    var pressureMax: Int,
    @Volatile
    var signature: WintabDeviceSignature,
    /** True for system-space contexts whose packets arrive in screen pixels. */
    private val systemSpace: Boolean,
    private val log: (String) -> Unit,
    private val onSample: ((PenContact) -> Unit)?,
    private val onEvent: ((String) -> Unit)?,
    private val windowActive: () -> Boolean = { true },
    private val onStatusChanged: (() -> Unit)? = null,
) : PenContactStream, PenPacketSource, AutoCloseable {

    @Volatile
    private var latest: PenContact? = null

    private val listeners = CopyOnWriteArrayList<(PenPacket) -> Unit>()

    override fun listen(listener: (PenPacket) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    private var wasTip = false
    private var wasNear = false
    /** True while the pen tip is touching the surface (owned by the HWND thread). */
    val isTipDown: Boolean get() = wasTip
    private var lastClientX = 0f
    private var lastClientY = 0f
    private var lastButtons = -1
    private var lastQueueErrAtNanos = 0L

    @Volatile
    var samples: Int = 0
        private set

    private val batch = Memory((WintabPacket().size() * MAX_BATCH).toLong())

    /** True when [lParam] matches this context handle (or is zero for drivers that omit it). */
    fun matchesContext(lParam: Long): Boolean =
        lParam == 0L || lParam == Pointer.nativeValue(context)

    /** Enable/disable this context and optionally move it to the top of the overlap stack. */
    fun setEnabled(enabled: Boolean, bringToTop: Boolean) {
        runCatching { api.WTEnable(context, enabled) }
        if (enabled && bringToTop) {
            runCatching { api.WTOverlap(context, true) }
        }
    }

    /** Drain every queued packet for this context, newest last. */
    fun drain() {
        val size = WintabPacket().size()
        repeat(MAX_DRAIN_PASSES) {
            val read = runCatching { api.WTPacketsGet(context, MAX_BATCH, batch) }.getOrDefault(0)
            if (read <= 0) return
            val count = read.coerceAtMost(MAX_BATCH)
            for (index in 0 until count) {
                val packet = WintabPacket(batch.share(index.toLong() * size))
                packet.read()
                consume(packet)
            }
            if (read < MAX_BATCH) return
        }
    }

    /** Re-read `DVC_NPRESSURE.axMax` for this context's device (tracks both upward and downward shifts). */
    fun refreshPressureMax(): Int {
        val axis = WintabAxis()
        val bytes = runCatching {
            api.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_NPRESSURE, axis.pointer)
        }.getOrDefault(0)
        if (bytes <= 0) return pressureMax
        axis.read()
        val previous = pressureMax
        if (axis.axMax > 0 && axis.axMax != previous) {
            pressureMax = axis.axMax
            signature = signature.copy(pressureMax = axis.axMax)
            log("wintab: pressure range updated 0..$previous -> 0..${axis.axMax}")
            onStatusChanged?.invoke()
        }
        return pressureMax
    }

    /** Immediately release contact and hover state (proximity exit, focus loss, or close). */
    fun emitSyntheticLift() {
        latest = null
        lastButtons = -1
        if (!wasTip && !wasNear) return
        wasTip = false
        wasNear = false
        if (listeners.isEmpty()) return
        val lift = PenPacket(
            x = lastClientX,
            y = lastClientY,
            pressure = null,
            tiltRad = null,
            azimuthRad = null,
            rotationRad = null,
            tip = false,
            near = false,
            barrel = false,
            eraser = false,
            atNanos = System.nanoTime(),
        )
        for (listener in listeners) {
            runCatching { listener(lift) }
        }
    }

    /**
     * Refresh system y mapping and window-space `lcOut` after resize, DPI change, or monitor change.
     * Skips updates while minimized so `[-25600, -25600]` is never sampled.
     */
    fun updateGeometry(area: TabletWindowArea?) {
        if (isWindowMinimized(windowApi, hwnd)) return
        val sys = WintabLogContext()
        val filled = runCatching { api.WTInfoA(WintabApi.WTI_DEFSYSCTX, 0, sys.pointer) }.getOrDefault(0)
        if (filled > 0) {
            sys.read()
            val nextScreenY = ScreenYMapping.of(sys.sysOrgY, sys.sysExtY)
            if (nextScreenY != screenY) {
                screenY = nextScreenY
                signature = signature.copy(sysOrgY = sys.sysOrgY, sysExtY = sys.sysExtY)
                log("wintab: system y updated to ${nextScreenY.describe()} (sysOrgY=${sys.sysOrgY} sysExtY=${sys.sysExtY})")
            }
        }
        if (systemSpace || area == null) return
        val rect = InkRect()
        if (!runCatching { user32.GetClientRect(hwnd, rect) }.getOrDefault(false)) return
        val width = rect.right - rect.left
        val height = rect.bottom - rect.top
        if (width <= 0 || height <= 0) return
        val lc = WintabLogContext()
        if (!runCatching { api.WTGetA(context, lc) }.getOrDefault(false)) return
        lc.read()
        if (lc.outOrgX == 0 && lc.outOrgY == 0 && lc.outExtX == width && lc.outExtY == -height) return
        lc.outOrgX = 0
        lc.outOrgY = 0
        lc.outExtX = width
        lc.outExtY = -height
        lc.write()
        if (runCatching { api.WTSetA(context, lc) }.getOrDefault(false)) {
            log("wintab: updated active-area output rect to ${width}x$height")
        }
    }

    private fun consume(packet: WintabPacket) {
        val word = packet.buttons and WintabApi.BUTTON_WORD_MASK
        val buttons = WintabButtons.of(packet.buttons)
        if (!windowActive()) {
            emitSyntheticLift()
            return
        }
        if (packet.pressure > pressureMax && pressureMax > 0) {
            val refreshed = refreshPressureMax()
            val adjusted = effectivePressureMax(refreshed, packet.pressure)
            if (adjusted > refreshed) {
                pressureMax = adjusted
                signature = signature.copy(pressureMax = adjusted)
                log("wintab: pressure reading ${packet.pressure} exceeded range, raised to 0..$adjusted")
                onStatusChanged?.invoke()
            }
        }
        val now = System.nanoTime()
        if ((packet.status and WintabApi.TPS_QUEUE_ERR) != 0 && now - lastQueueErrAtNanos >= QUEUE_ERR_LOG_INTERVAL_NANOS) {
            lastQueueErrAtNanos = now
            val msg = "wintab: packet queue overflow status=0x${packet.status.toString(16)}"
            log(msg)
            onEvent?.invoke(msg)
        }
        val onGlass = buttons.tip || packet.pressure > 0
        // Per wintab.h, TPS_PROXIMITY (0x0001) is set when the cursor leaves the context.
        val near = (packet.status and WintabApi.TPS_PROXIMITY) == 0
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

    private fun clientPoint(x: Int, y: Int): InkPoint? {
        if (!systemSpace) return InkPoint().apply { this.x = x; this.y = y }
        val point = InkPoint().apply {
            this.x = x
            this.y = screenY.of(y)
        }
        return if (runCatching { user32.ScreenToClient(hwnd, point) }.getOrDefault(false)) point else null
    }

    private fun emit(packet: WintabPacket, sample: PenContact, tip: Boolean, near: Boolean, barrel: Boolean) {
        val point = clientPoint(packet.x, packet.y) ?: return
        lastClientX = point.x.toFloat()
        lastClientY = point.y.toFloat()
        if (tip && !wasTip) {
            onEvent?.invoke(
                "wintab stroke start screen=${packet.x},${packet.y} client=${point.x},${point.y}",
            )
        }
        wasTip = tip
        wasNear = near
        if (listeners.isEmpty()) return
        val next = PenPacket(
            x = lastClientX,
            y = lastClientY,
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
        emitSyntheticLift()
        runCatching { api.WTClose(context) }
        latest = null
        wasTip = false
        wasNear = false
        lastButtons = -1
    }

    companion object {
        const val CONTACT_MS = 120L
        const val MAX_BATCH = 32
        private const val MAX_DRAIN_PASSES = 16
        private const val MAX_FLUSH_PASSES = 8
        private const val QUEUE_ERR_LOG_INTERVAL_NANOS = 1_000_000_000L

        /** Lightweight read-only probe (`WTInfoA` only; never opens a context). */
        fun querySignature(api: WintabApi?): WintabDeviceSignature? {
            val lib = api ?: loadApi() ?: return null
            val deviceCountRef = IntByReference(0)
            val countBytes = runCatching {
                lib.WTInfoA(WintabApi.WTI_INTERFACE, WintabApi.IFC_NDEVICES, deviceCountRef.pointer)
            }.getOrDefault(0)
            val deviceCount = if (countBytes > 0) deviceCountRef.value else 0
            val ctx = WintabLogContext()
            val filled = runCatching { lib.WTInfoA(WintabApi.WTI_DEFSYSCTX, 0, ctx.pointer) }.getOrDefault(0)
            if (filled <= 0) return null
            ctx.read()
            val deviceIndex = ctx.device.coerceAtLeast(0)
            val pressure = WintabAxis()
            val pBytes = runCatching {
                lib.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_NPRESSURE, pressure.pointer)
            }.getOrDefault(0)
            pressure.read()
            if (pBytes <= 0 || pressure.axMax <= 0) return null
            val name = readDeviceName(lib, deviceIndex)
            return WintabDeviceSignature(
                deviceCount = deviceCount.coerceAtLeast(1),
                deviceIndex = deviceIndex,
                deviceName = name,
                pressureMax = pressure.axMax,
                pktRate = ctx.pktRate,
                sysOrgY = ctx.sysOrgY,
                sysExtY = ctx.sysExtY,
            )
        }

        fun loadApi(): WintabApi? =
            runCatching { Native.load("wintab32", WintabApi::class.java) as WintabApi }.getOrNull()

        fun open(
            hwnd: Pointer,
            log: (String) -> Unit,
            onSample: ((PenContact) -> Unit)? = null,
            onEvent: ((String) -> Unit)? = null,
            area: TabletWindowArea? = null,
            windowActive: () -> Boolean = { true },
            cachedApi: WintabApi? = null,
            onStatusChanged: (() -> Unit)? = null,
        ): TabletWintab? {
            val api = cachedApi ?: loadApi() ?: run {
                log("wintab: not loadable")
                return null
            }
            val user32 = runCatching {
                Native.load("user32", InkUser32::class.java) as InkUser32
            }.getOrElse {
                log("wintab: user32 unavailable (${it.message})")
                return null
            }
            val windowApi = runCatching {
                Native.load("user32", Win32WindowApi::class.java) as Win32WindowApi
            }.getOrNull()
            val context = WintabLogContext()
            val filled = runCatching { api.WTInfoA(WintabApi.WTI_DEFSYSCTX, 0, context.pointer) }.getOrDefault(0)
            if (filled <= 0) {
                log("wintab: no default context")
                return null
            }
            context.read()
            val deviceIndex = context.device.coerceAtLeast(0)
            val pressure = WintabAxis()
            val pressureBytes = runCatching {
                api.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_NPRESSURE, pressure.pointer)
            }.getOrDefault(0)
            pressure.read()
            if (pressureBytes <= 0 || pressure.axMax <= 0) {
                log("wintab: the driver declares no pressure axis")
                return null
            }
            context.options = context.options or WintabApi.CXO_MESSAGES
            context.msgBase = WintabApi.WT_PACKET
            context.pktData = WintabApi.PK_STATUS or WintabApi.PK_BUTTONS or WintabApi.PK_X or
                WintabApi.PK_Y or WintabApi.PK_NORMAL_PRESSURE or WintabApi.PK_ORIENTATION
            context.pktMode = 0
            context.moveMask = context.pktData
            context.btnDnMask = -1
            context.btnUpMask = -1
            val narrow = area?.let { deviceContext(api, user32, hwnd, context, deviceIndex, it, log) }
            context.write()
            val handle = runCatching { api.WTOpenA(hwnd, context, true) }.getOrNull() ?: run {
                log("wintab: WTOpenA refused")
                return null
            }
            configureQueueSize(api, handle, log)
            val discarded = flushStalePackets(api, handle)
            if (discarded > 0) log("wintab: flushed $discarded stale queued packet(s) on open")
            val systemSpace = narrow == null
            if (!systemSpace) log("wintab: ${area?.describe()}, mapped onto the window's client area")
            val sig = buildSignature(api, deviceIndex, pressure.axMax, context)
            val screenY = ScreenYMapping.of(context.sysOrgY, context.sysExtY)
            logOpenSummary(user32, windowApi, hwnd, sig, screenY, context.pktData, log)
            return TabletWintab(
                api = api,
                user32 = user32,
                windowApi = windowApi,
                hwnd = hwnd,
                context = handle,
                deviceIndex = deviceIndex,
                pktRate = context.pktRate,
                deviceName = sig.deviceName,
                screenY = screenY,
                pressureMax = pressure.axMax,
                signature = sig,
                systemSpace = systemSpace,
                log = log,
                onSample = onSample,
                onEvent = onEvent,
                windowActive = windowActive,
                onStatusChanged = onStatusChanged,
            )
        }

        private fun buildSignature(
            api: WintabApi,
            deviceIndex: Int,
            pressureMax: Int,
            context: WintabLogContext,
        ): WintabDeviceSignature {
            val deviceName = readDeviceName(api, deviceIndex)
            val deviceCountRef = IntByReference(0)
            val countBytes = runCatching {
                api.WTInfoA(WintabApi.WTI_INTERFACE, WintabApi.IFC_NDEVICES, deviceCountRef.pointer)
            }.getOrDefault(0)
            val deviceCount = if (countBytes > 0) deviceCountRef.value.coerceAtLeast(1) else 1
            return WintabDeviceSignature(
                deviceCount = deviceCount,
                deviceIndex = deviceIndex,
                deviceName = deviceName,
                pressureMax = pressureMax,
                pktRate = context.pktRate,
                sysOrgY = context.sysOrgY,
                sysExtY = context.sysExtY,
            )
        }

        private fun logOpenSummary(
            user32: InkUser32,
            windowApi: Win32WindowApi?,
            hwnd: Pointer,
            sig: WintabDeviceSignature,
            screenY: ScreenYMapping,
            pktData: Int,
            log: (String) -> Unit,
        ) {
            log("wintab: y ${screenY.describe()} (sysOrgY=${sig.sysOrgY} sysExtY=${sig.sysExtY})")
            log(
                "wintab: context opened dev=${sig.deviceIndex} (${sig.deviceName}), pressure 0..${sig.pressureMax}, " +
                    "rate ${sig.pktRate}/s, mask 0x${pktData.toString(16)}",
            )
            if (isWindowMinimized(windowApi, hwnd)) return
            val rect = InkRect()
            if (runCatching { user32.GetClientRect(hwnd, rect) }.getOrDefault(false)) {
                log("wintab: client rect ${rect.right - rect.left}x${rect.bottom - rect.top}")
            }
        }

        private fun readDeviceName(api: WintabApi, deviceIndex: Int): String {
            val size = runCatching {
                api.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_NAME, null)
            }.getOrDefault(0)
            if (size <= 0) return "Wintab tablet"
            val buf = Memory(size.toLong().coerceAtLeast(1L))
            val read = runCatching {
                api.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_NAME, buf)
            }.getOrDefault(0)
            if (read <= 0) return "Wintab tablet"
            val raw = buf.getByteArray(0, read.coerceAtMost(size))
            val end = raw.indexOf(0).let { if (it < 0) raw.size else it }
            return String(raw, 0, end, Charset.defaultCharset()).trim().ifEmpty { "Wintab tablet" }
        }

        private fun isWindowMinimized(windowApi: Win32WindowApi?, hwnd: Pointer): Boolean =
            windowApi?.let { runCatching { it.IsIconic(hwnd) }.getOrDefault(false) } == true

        private fun configureQueueSize(api: WintabApi, context: Pointer, log: (String) -> Unit) {
            for (size in PREFERRED_QUEUE_SIZES) {
                if (runCatching { api.WTQueueSizeSet(context, size) }.getOrDefault(false)) break
            }
            val actual = runCatching { api.WTQueueSizeGet(context) }.getOrDefault(0)
            log("wintab: packet queue size $actual")
        }

        private val PREFERRED_QUEUE_SIZES = intArrayOf(128, 64, 32)

        private fun flushStalePackets(api: WintabApi, context: Pointer): Int {
            val size = WintabPacket().size()
            val buffer = Memory((size * MAX_BATCH).toLong())
            var total = 0
            repeat(MAX_FLUSH_PASSES) {
                val read = runCatching { api.WTPacketsGet(context, MAX_BATCH, buffer) }.getOrDefault(0)
                if (read <= 0) return total
                total += read
                if (read < MAX_BATCH) return total
            }
            return total
        }

        private fun deviceContext(
            api: WintabApi,
            user32: InkUser32,
            hwnd: Pointer,
            context: WintabLogContext,
            deviceIndex: Int,
            area: TabletWindowArea,
            log: (String) -> Unit,
        ): Boolean {
            val x = WintabAxis()
            val y = WintabAxis()
            api.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_X, x.pointer)
            api.WTInfoA(WintabApi.WTI_DEVICES + deviceIndex, WintabApi.DVC_Y, y.pointer)
            x.read()
            y.read()
            val inX = TabletAreaMap.deviceSpan(x.axMin, x.axMax, area.x0, area.x1)
            val inY = TabletAreaMap.deviceSpan(y.axMin, y.axMax, area.y0, area.y1)
            if (inX == null || inY == null) {
                log("wintab: the driver declares no usable axes (x ${x.axMin}..${x.axMax}, y ${y.axMin}..${y.axMax})")
                return false
            }
            val rect = InkRect()
            val size = if (runCatching { user32.GetClientRect(hwnd, rect) }.getOrDefault(false)) {
                (rect.right - rect.left) to (rect.bottom - rect.top)
            } else {
                null
            }
            if (size == null || size.first <= 0 || size.second <= 0) {
                log("wintab: the window has no client area yet, so the area cannot be mapped")
                return false
            }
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

/** Reads one Wintab packet into the shared [PenContact] representation. */
internal fun PenContact.Companion.of(
    packet: WintabPacket,
    pressureMax: Int,
    atNanos: Long,
): PenContact {
    val pressure = if (pressureMax > 0) PressureCurve.reading(packet.pressure.toFloat(), pressureMax.toFloat()) else null
    val hasOrientation = packet.azimuth != 0 || packet.altitude != 0 || packet.twist != 0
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
        mask = 0x01 or (if (hasOrientation) 0x02 or 0x04 or 0x08 else 0),
        atNanos = atNanos,
    )
}
