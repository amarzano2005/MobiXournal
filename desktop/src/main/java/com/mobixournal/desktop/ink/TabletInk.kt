package com.mobixournal.desktop.ink

import com.mobixournal.render.PressureCurve
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Window
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * **Windows Ink** (`WM_POINTER`) reader — both a [PenContactStream] and a first-class
 * [PenPacketSource] backed by `GetPointerPenInfoHistory` and composable `comctl32` subclassing
 * ([Win32WindowHook]).
 */
internal interface InkUser32 : StdCallLibrary {

    fun GetPointerType(pointerId: Int, type: IntByReference): Boolean

    fun GetPointerPenInfo(pointerId: Int, info: PenPointerInfo): Boolean

    fun GetPointerPenInfoHistory(pointerId: Int, entriesCount: IntByReference, penInfo: Pointer?): Boolean

    fun SetWindowLongPtrW(hwnd: Pointer, index: Int, value: Pointer): Pointer?

    fun CallWindowProcW(previous: Pointer, hwnd: Pointer, message: Int, wParam: Long, lParam: Long): Pointer

    fun GetMessageExtraInfo(): Pointer?

    fun ScreenToClient(hwnd: Pointer, point: InkPoint): Boolean

    fun GetClientRect(hwnd: Pointer, rect: InkRect): Boolean

    fun GetSystemMetrics(index: Int): Int

    fun IsIconic(hwnd: Pointer): Boolean

    companion object {
        const val GWLP_WNDPROC = -4
        const val SM_YVIRTUALSCREEN = 77
        const val SM_CYVIRTUALSCREEN = 79

        const val WM_POINTERUPDATE = 0x0245
        const val WM_POINTERDOWN = 0x0246
        const val WM_POINTERUP = 0x0247
        const val WM_POINTERENTER = 0x0249
        const val WM_POINTERLEAVE = 0x024A
        const val WM_POINTERCAPTURECHANGED = 0x024C

        const val WM_MOUSEWHEEL = 0x020A
        const val WM_MOUSEHWHEEL = 0x020E

        const val WM_DEVICECHANGE = 0x0219
        const val DBT_DEVICEARRIVAL = 0x8000L
        const val DBT_DEVICEREMOVECOMPLETE = 0x8004L
        const val DBT_DEVNODES_CHANGED = 0x0007L

        const val PT_PEN = 3

        const val POINTER_FLAG_INRANGE = 0x00000002
        const val POINTER_FLAG_INCONTACT = 0x00000004

        const val PEN_FLAG_BARREL = 0x00000001
        const val PEN_FLAG_INVERTED = 0x00000002
        const val PEN_FLAG_ERASER = 0x00000004

        const val PEN_MASK_PRESSURE = 0x00000001
        const val PEN_MASK_ROTATION = 0x00000002
        const val PEN_MASK_TILT_X = 0x00000004
        const val PEN_MASK_TILT_Y = 0x00000008

        const val PRESSURE_MAX = 1024f
    }
}

/** Legacy `WNDPROC` signature kept for `GWLP_WNDPROC` fallback in [Win32WindowHook]. */
internal fun interface InkWindowProcedure : StdCallLibrary.StdCallCallback {
    fun callback(hwnd: Pointer, message: Int, wParam: Long, lParam: Long): Pointer?
}

internal class InkRect : Structure() {
    @JvmField var left: Int = 0
    @JvmField var top: Int = 0
    @JvmField var right: Int = 0
    @JvmField var bottom: Int = 0

    override fun getFieldOrder(): List<String> = listOf("left", "top", "right", "bottom")

    fun holds(x: Int, y: Int): Boolean = x in left until right && y in top until bottom
}

internal class InkPoint : Structure() {
    @JvmField var x: Int = 0
    @JvmField var y: Int = 0

    override fun getFieldOrder(): List<String> = listOf("x", "y")
}

internal class InkPointerInfo(pointer: Pointer? = null) : Structure(pointer) {
    @JvmField var pointerType: Int = 0
    @JvmField var pointerId: Int = 0
    @JvmField var frameId: Int = 0
    @JvmField var pointerFlags: Int = 0
    @JvmField var sourceDevice: Pointer? = null
    @JvmField var hwndTarget: Pointer? = null
    @JvmField var ptPixelLocation: InkPoint = InkPoint()
    @JvmField var ptHimetricLocation: InkPoint = InkPoint()
    @JvmField var ptPixelLocationRaw: InkPoint = InkPoint()
    @JvmField var ptHimetricLocationRaw: InkPoint = InkPoint()
    @JvmField var dwTime: Int = 0
    @JvmField var historyCount: Int = 0
    @JvmField var inputState: Int = 0
    @JvmField var dwKeyStates: Int = 0
    @JvmField var performanceCount: Long = 0
    @JvmField var buttonChangeType: Int = 0

    override fun getFieldOrder(): List<String> = listOf(
        "pointerType", "pointerId", "frameId", "pointerFlags", "sourceDevice", "hwndTarget",
        "ptPixelLocation", "ptHimetricLocation", "ptPixelLocationRaw", "ptHimetricLocationRaw",
        "dwTime", "historyCount", "inputState", "dwKeyStates", "performanceCount", "buttonChangeType",
    )
}

internal class PenPointerInfo(pointer: Pointer? = null) : Structure(pointer) {
    @JvmField var pointerInfo: InkPointerInfo = InkPointerInfo()
    @JvmField var penFlags: Int = 0
    @JvmField var penMask: Int = 0
    @JvmField var pressure: Int = 0
    @JvmField var rotation: Int = 0
    @JvmField var tiltX: Int = 0
    @JvmField var tiltY: Int = 0

    override fun getFieldOrder(): List<String> = listOf(
        "pointerInfo", "penFlags", "penMask", "pressure", "rotation", "tiltX", "tiltY",
    )
}

/** One pen sample in the editor's units, or the honest absence of unsupported axes. */
internal data class PenContact(
    val pressure: Float?,
    val tiltRad: Float?,
    val azimuthRad: Float?,
    val rotationRad: Float?,
    val eraser: Boolean,
    val rawPressure: Int,
    val mask: Int,
    val atNanos: Long,
) {
    fun fresh(nowNanos: Long, maxAgeMs: Long): Boolean {
        val ageMs = (nowNanos - atNanos) / 1_000_000L
        return ageMs in 0..maxAgeMs
    }

    fun describe(): String = String.format(
        Locale.ROOT,
        "ink p=%s raw=%d mask=0x%02X tilt=%s az=%s rot=%s eraser=%b",
        pressure?.let { String.format(Locale.ROOT, "%.3f", it) } ?: "-",
        rawPressure,
        mask,
        tiltRad?.let { degrees(it) } ?: "-",
        azimuthRad?.let { degrees(it) } ?: "-",
        rotationRad?.let { degrees(it) } ?: "-",
        eraser,
    )

    companion object {
        fun of(info: PenPointerInfo, atNanos: Long): PenContact {
            val mask = info.penMask
            val pressure = if (mask and InkUser32.PEN_MASK_PRESSURE != 0) {
                PressureCurve.reading(info.pressure.toFloat(), InkUser32.PRESSURE_MAX)
            } else {
                null
            }
            val hasTilt = mask and InkUser32.PEN_MASK_TILT_X != 0 && mask and InkUser32.PEN_MASK_TILT_Y != 0
            return PenContact(
                pressure = pressure,
                tiltRad = if (hasTilt) {
                    (hypot(info.tiltX.toDouble(), info.tiltY.toDouble()) * PI / 180.0).toFloat()
                } else {
                    null
                },
                azimuthRad = if (hasTilt) {
                    val clockwise = atan2(info.tiltX.toDouble(), info.tiltY.toDouble())
                    ((clockwise + 2.0 * PI) % (2.0 * PI)).toFloat()
                } else {
                    null
                },
                rotationRad = if (mask and InkUser32.PEN_MASK_ROTATION != 0) {
                    (info.rotation * PI / 180.0).toFloat()
                } else {
                    null
                },
                eraser = info.penFlags and (InkUser32.PEN_FLAG_ERASER or InkUser32.PEN_FLAG_INVERTED) != 0,
                rawPressure = info.pressure,
                mask = mask,
                atNanos = atNanos,
            )
        }

        private fun degrees(radians: Float): String =
            String.format(Locale.ROOT, "%.1f", radians * 180.0 / PI)
    }
}

/** Win32 `GetPointerPenInfoHistory` returns newest-first; reverse to deliver samples chronologically. */
internal fun <T> orderPointerHistoryChronologically(entries: List<T>): List<T> =
    if (entries.size <= 1) entries else entries.asReversed()

/** Decode one `POINTER_PEN_INFO` and client-space position into a [PenPacket]. */
internal fun decodePointerPenPacket(
    info: PenPointerInfo,
    clientX: Float,
    clientY: Float,
    atNanos: Long,
): PenPacket {
    val contact = PenContact.of(info, atNanos)
    val flags = info.pointerInfo.pointerFlags
    val tip = flags and InkUser32.POINTER_FLAG_INCONTACT != 0
    val near = tip || (flags and InkUser32.POINTER_FLAG_INRANGE != 0)
    val barrel = info.penFlags and InkUser32.PEN_FLAG_BARREL != 0
    return PenPacket(
        x = clientX,
        y = clientY,
        pressure = contact.pressure,
        tiltRad = contact.tiltRad,
        azimuthRad = contact.azimuthRad,
        rotationRad = contact.rotationRad,
        tip = tip,
        near = near,
        barrel = barrel,
        eraser = contact.eraser,
        atNanos = atNanos,
    )
}

/**
 * Window-attached Windows Ink reader, subclassed via [Win32WindowHook].
 *
 * Also hosts the single message hook shared with `TabletWintab` and `TabletWheel`. Emits [PenPacket]
 * samples only when [emitPackets] is enabled (i.e. when Wintab is not active), preventing duplicate
 * ink paths while staying ready for automatic promotion when `PT_PEN` events arrive.
 */
internal class TabletInk private constructor(
    private val user32: InkUser32,
    private val hwnd: Pointer,
    private val onSample: ((PenContact) -> Unit)?,
    private val onEvent: ((String) -> Unit)?,
    private val onRawInput: ((Long) -> Unit)?,
    private val onWindowMessage: ((Int, Long, Long) -> Boolean)?,
    private val onPenDetected: (() -> Unit)?,
    private val windowActive: () -> Boolean,
) : PenContactStream, PenPacketSource, AutoCloseable {

    internal var hook: Win32WindowHook? = null
        private set

    /** True when this reader should broadcast [PenPacket]s (false while Wintab owns the pen). */
    @Volatile
    var emitPackets: Boolean = false

    @Volatile
    private var latest: PenContact? = null

    @Volatile
    var pointerType: Int = 0
        private set

    @Volatile
    var samples: Int = 0
        private set

    private val penDetected = AtomicBoolean(false)
    private val listeners = CopyOnWriteArrayList<(PenPacket) -> Unit>()

    private val penInfoSize = PenPointerInfo().size()
    private val historyBuffer = Memory((penInfoSize * MAX_HISTORY).toLong())
    private val historyCount = IntByReference()
    private val reusablePoint = InkPoint()

    private var wasTip = false
    private var wasNear = false
    private var lastClientX = 0f
    private var lastClientY = 0f

    override fun listen(listener: (PenPacket) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    internal fun post(msg: Int, wParam: Long = 0L, lParam: Long = 0L): Boolean =
        hook?.post(msg, wParam, lParam) == true

    internal fun setTimer(timerId: Long, delayMs: Int): Boolean =
        hook?.setTimer(timerId, delayMs) == true

    internal fun killTimer(timerId: Long) {
        hook?.killTimer(timerId)
    }

    internal fun isMinimized(): Boolean = hook?.isMinimized() == true

    internal fun isForeground(): Boolean = hook?.isForeground() == true

    internal fun isSameProcessWindow(otherHwnd: Long): Boolean = hook?.isSameProcessWindow(otherHwnd) == true

    /** Clear contact and hover state immediately (leave, capture loss, focus loss, or close). */
    fun emitSyntheticLift() {
        latest = null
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

    private fun handleMessage(message: Int, wParam: Long, lParam: Long): Boolean {
        val consumed = runCatching { onWindowMessage?.invoke(message, wParam, lParam) == true }.getOrDefault(false)
        if (consumed) return true
        runCatching { observe(message, wParam, lParam) }
        return false
    }

    private fun observe(message: Int, wParam: Long, lParam: Long) {
        if (message == RawInputUser32.WM_INPUT) {
            runCatching { onRawInput?.invoke(lParam) }
            return
        }
        if (message == InkUser32.WM_MOUSEWHEEL || message == InkUser32.WM_MOUSEHWHEEL) {
            val delta = (wParam ushr 16).toShort().toInt()
            val extra = runCatching { user32.GetMessageExtraInfo()?.let { Pointer.nativeValue(it) } }.getOrNull()
            val signature = extra?.let { String.format(Locale.ROOT, "0x%X", it) } ?: "-"
            onEvent?.invoke(
                "wheel msg=0x${message.toString(16)} delta=$delta extra=$signature " +
                    "keys=0x${(wParam and 0xFFFF).toString(16)} pos=0x${lParam.toString(16)}",
            )
            return
        }
        if (!isPointerMessage(message)) return
        val pointerId = (wParam and 0xFFFF).toInt()
        val kind = IntByReference()
        if (!user32.GetPointerType(pointerId, kind)) return
        pointerType = kind.value
        if (kind.value != InkUser32.PT_PEN) {
            onEvent?.invoke("pointer msg=0x${message.toString(16)} type=${kind.value} (not a pen)")
            return
        }
        if (penDetected.compareAndSet(false, true)) {
            onPenDetected?.invoke()
        }
        if (message == InkUser32.WM_POINTERLEAVE || message == InkUser32.WM_POINTERCAPTURECHANGED) {
            emitSyntheticLift()
            return
        }
        if (message == InkUser32.WM_POINTERUP) {
            handlePointerUp(pointerId)
            return
        }
        handlePointerBatch(pointerId)
    }

    private fun handlePointerUp(pointerId: Int) {
        latest = null
        if (!emitPackets) return
        val info = PenPointerInfo()
        val hasInfo = runCatching { user32.GetPointerPenInfo(pointerId, info) }.getOrDefault(false)
        if (!hasInfo) {
            emitSyntheticLift()
            return
        }
        val (cx, cy) = clientCoordsOf(info.pointerInfo.ptPixelLocation)
        val packet = decodePointerPenPacket(info, cx, cy, System.nanoTime()).copy(tip = false)
        dispatchPacket(packet)
    }

    private fun handlePointerBatch(pointerId: Int) {
        val now = System.nanoTime()
        if (!windowActive()) {
            emitSyntheticLift()
            return
        }
        val entries = readHistoryOrSingle(pointerId)
        for (entry in entries) {
            val (cx, cy) = clientCoordsOf(entry.pointerInfo.ptPixelLocation)
            val packet = decodePointerPenPacket(entry, cx, cy, now)
            if (packet.tip) {
                val sample = PenContact.of(entry, now)
                latest = sample
                samples++
                onSample?.invoke(sample)
            } else {
                latest = null
            }
            if (emitPackets) dispatchPacket(packet)
        }
    }

    private fun readHistoryOrSingle(pointerId: Int): List<PenPointerInfo> {
        historyCount.value = MAX_HISTORY
        val ok = runCatching {
            user32.GetPointerPenInfoHistory(pointerId, historyCount, historyBuffer)
        }.getOrDefault(false)
        val count = historyCount.value.coerceIn(0, MAX_HISTORY)
        if (ok && count > 0) {
            val list = ArrayList<PenPointerInfo>(count)
            for (i in 0 until count) {
                val entry = PenPointerInfo(historyBuffer.share(i.toLong() * penInfoSize))
                entry.read()
                list += entry
            }
            return orderPointerHistoryChronologically(list)
        }
        val single = PenPointerInfo()
        return if (runCatching { user32.GetPointerPenInfo(pointerId, single) }.getOrDefault(false)) {
            listOf(single)
        } else {
            emptyList()
        }
    }

    private fun clientCoordsOf(pt: InkPoint): Pair<Float, Float> {
        reusablePoint.x = pt.x
        reusablePoint.y = pt.y
        val ok = runCatching { user32.ScreenToClient(hwnd, reusablePoint) }.getOrDefault(false)
        return if (ok) {
            reusablePoint.x.toFloat() to reusablePoint.y.toFloat()
        } else {
            lastClientX to lastClientY
        }
    }

    private fun dispatchPacket(packet: PenPacket) {
        lastClientX = packet.x
        lastClientY = packet.y
        wasTip = packet.tip
        wasNear = packet.near
        if (listeners.isEmpty()) return
        for (listener in listeners) {
            runCatching { listener(packet) }
        }
    }

    private fun isPointerMessage(message: Int): Boolean =
        message == InkUser32.WM_POINTERENTER ||
            message == InkUser32.WM_POINTERDOWN ||
            message == InkUser32.WM_POINTERUPDATE ||
            message == InkUser32.WM_POINTERUP ||
            message == InkUser32.WM_POINTERLEAVE ||
            message == InkUser32.WM_POINTERCAPTURECHANGED

    override fun contact(): PenContact? = contactWithin(CONTACT_MS)

    fun contactWithin(maxAgeMs: Long): PenContact? {
        val contact = latest ?: return null
        return if (contact.fresh(System.nanoTime(), maxAgeMs)) contact else null
    }

    override fun close() {
        emitSyntheticLift()
        hook?.close()
        hook = null
        latest = null
    }

    companion object {
        const val CONTACT_MS = 120L
        const val MAX_HISTORY = 32

        fun open(
            window: Window,
            log: (String) -> Unit,
            onSample: ((PenContact) -> Unit)? = null,
            onEvent: ((String) -> Unit)? = null,
            onRawInput: ((Long) -> Unit)? = null,
            onWindowMessage: ((Int, Long, Long) -> Boolean)? = null,
            onPenDetected: (() -> Unit)? = null,
            windowActive: () -> Boolean = { true },
        ): TabletInk? {
            val user32 = runCatching {
                Native.load("user32", InkUser32::class.java) as InkUser32
            }.getOrElse {
                log("ink: user32 unavailable (${it.message})")
                return null
            }
            val handle = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: run {
                log("ink: the window has no handle yet")
                return null
            }
            val ink = TabletInk(
                user32 = user32,
                hwnd = handle,
                onSample = onSample,
                onEvent = onEvent,
                onRawInput = onRawInput,
                onWindowMessage = onWindowMessage,
                onPenDetected = onPenDetected,
                windowActive = windowActive,
            )
            val installed = Win32WindowHook.install(
                hwnd = handle,
                user32 = user32,
                log = log,
                onMessage = { _, msg, wParam, lParam -> ink.handleMessage(msg, wParam, lParam) },
            ) ?: return null
            ink.hook = installed
            return ink
        }
    }
}
