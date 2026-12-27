package com.mobixournal.desktop.ink

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Window
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * **The tablet's wheel**, told apart from the mouse's by reading `WM_INPUT` through `GetRawInputData`
 * and resolving the originating device path via `GetRawInputDeviceInfoW`.
 */
internal interface RawInputUser32 : StdCallLibrary {

    fun RegisterRawInputDevices(devices: Pointer, count: Int, size: Int): Boolean

    fun GetRawInputData(
        hRawInput: Pointer?,
        uiCommand: Int,
        pData: Pointer?,
        pcbSize: IntByReference,
        cbSizeHeader: Int,
    ): Int

    fun GetRawInputDeviceInfoW(device: Pointer?, command: Int, data: Pointer?, size: IntByReference): Int

    companion object {
        const val WM_INPUT = 0x00FF
        const val RID_INPUT = 0x10000003
        const val RIDI_DEVICENAME = 0x20000007
        const val RIDEV_INPUTSINK = 0x00000100
        const val RIDEV_REMOVE = 0x00000001
        const val HID_USAGE_PAGE_GENERIC: Short = 0x01
        const val HID_USAGE_GENERIC_MOUSE: Short = 0x02

        const val RI_MOUSE_WHEEL = 0x0400
        const val RI_MOUSE_HWHEEL = 0x0800
        const val RIM_TYPEMOUSE = 0
        const val WHEEL_DELTA = 120

        /** `sizeof(RAWINPUTHEADER)`: two 32-bit ints plus two pointers (24 on x64, 16 on x86). */
        val RAWINPUTHEADER_SIZE: Int get() = 8 + 2 * Native.POINTER_SIZE
    }
}

/** `RAWINPUTDEVICE`: one usage to listen for, and the window that hears it. */
internal class RawInputDevice : Structure() {
    @JvmField var usUsagePage: Short = 0
    @JvmField var usUsage: Short = 0
    @JvmField var dwFlags: Int = 0
    @JvmField var hwndTarget: Pointer? = null

    override fun getFieldOrder(): List<String> = listOf("usUsagePage", "usUsage", "dwFlags", "hwndTarget")
}

/** `RAWINPUT`, flattened over its mouse report union (48 bytes on x64). */
internal class RawInput(pointer: Pointer? = null) : Structure(pointer) {
    @JvmField var dwType: Int = 0
    @JvmField var dwSize: Int = 0
    @JvmField var hDevice: Pointer? = null
    @JvmField var wParam: Long = 0
    @JvmField var usFlags: Short = 0
    @JvmField var ulButtons: Int = 0
    @JvmField var ulRawButtons: Int = 0
    @JvmField var lLastX: Int = 0
    @JvmField var lLastY: Int = 0
    @JvmField var ulExtraInformation: Int = 0

    override fun getFieldOrder(): List<String> = listOf(
        "dwType", "dwSize", "hDevice", "wParam", "usFlags", "ulButtons", "ulRawButtons",
        "lLastX", "lLastY", "ulExtraInformation",
    )

    companion object {
        const val SIZE_BYTES = 48
    }
}

/** Device-path fragments identifying common drawing tablet virtual HID stacks. */
private val TABLET_DEVICE_HINTS = listOf(
    "tablethid",
    "huion",
    "gaomon",
    "vmulti",
    "wacom",
    "xppen",
    "xp-pen",
    "ugee",
    "veikk",
    "xencelabs",
    "artisul",
    "parblo",
    "bosto",
    "simbans",
    "vid_256c", // Huion / Gaomon
    "vid_056a", // Wacom
    "vid_28bd", // XP-Pen / Ugee / Hanvon
    "vid_2feb", // Veikk
    "vid_32b6", // Xencelabs
    "vid_2179", // Parblo
    "vid_0b57", // Hanvon / Bosto
)

/** True when a raw-input device interface path belongs to a known drawing tablet. */
internal fun isTabletDevice(path: String?): Boolean {
    if (path.isNullOrBlank()) return false
    val lower = path.lowercase(Locale.ROOT)
    return TABLET_DEVICE_HINTS.any { lower.contains(it) }
}

/**
 * The tablet's wheel, registered on [TabletWheel.open]'s window.
 *
 * Uses `GetRawInputData(hRawInput, RID_INPUT, ...)` into a reusable buffer instead of dereferencing
 * `lParam` directly (which is an opaque `HRAWINPUT` handle, not a pointer to `RAWINPUT`).
 */
internal class TabletWheel internal constructor(
    private val library: RawInputUser32,
    private val hwnd: Pointer,
    private val onNotches: (Int) -> Unit,
    private val onEvent: ((String) -> Unit)?,
) : AutoCloseable {

    @Volatile
    private var lastDialNanos = 0L

    @Volatile
    var lastDevice: String? = null
        private set

    /** True once a wheel notch from a recognised drawing tablet virtual HID stack has arrived. */
    @Volatile
    var dialHardwareSeen: Boolean = false
        private set

    /** Exact FIFO correlation between Win32 `WM_INPUT` wheel stamps and Compose scroll events. */
    val correlator = WheelEventCorrelator()

    private var rawBuffer: Memory = Memory(INITIAL_BUFFER_BYTES.toLong())
    private val sizeRef = IntByReference()
    private val deviceNames = ConcurrentHashMap<Long, String>()

    /** True when the last dial notch arrived at most [maxAgeMs] ago. */
    fun recentDial(maxAgeMs: Long = 120): Boolean {
        val at = lastDialNanos
        if (at == 0L) return false
        return (System.nanoTime() - at) / 1_000_000L <= maxAgeMs
    }

    /** Consume the earliest matching Raw Input stamp for a Compose scroll event. */
    fun consumeStamp(scrollDeltaX: Float, scrollDeltaY: Float): RawWheelStamp? =
        correlator.consume(scrollDeltaX, scrollDeltaY)

    /** Drop cached `hDevice -> path` entries after `WM_DEVICECHANGE` so reused handles re-query. */
    fun clearDeviceCache() {
        deviceNames.clear()
        correlator.clear()
    }

    /** Decode one `WM_INPUT`'s `HRAWINPUT` (`lParam`) via `GetRawInputData`. */
    fun handle(lParam: Long) {
        if (lParam == 0L) return
        val hRawInput = Pointer.createConstant(lParam)
        val headerSize = RawInputUser32.RAWINPUTHEADER_SIZE
        sizeRef.value = 0
        val probe = runCatching {
            library.GetRawInputData(hRawInput, RawInputUser32.RID_INPUT, null, sizeRef, headerSize)
        }.getOrDefault(-1)
        if (probe < 0 || sizeRef.value < RawInput.SIZE_BYTES || sizeRef.value > MAX_BUFFER_BYTES) return
        val needed = sizeRef.value
        if (rawBuffer.size() < needed.toLong()) {
            rawBuffer = Memory(needed.toLong())
        }
        sizeRef.value = needed
        val read = runCatching {
            library.GetRawInputData(hRawInput, RawInputUser32.RID_INPUT, rawBuffer, sizeRef, headerSize)
        }.getOrDefault(-1)
        if (read < RawInput.SIZE_BYTES) return
        if (rawBuffer.getInt(0) != RawInputUser32.RIM_TYPEMOUSE) return
        if (rawBuffer.getInt(4) < RawInput.SIZE_BYTES) return
        val raw = RawInput(rawBuffer)
        raw.read()
        val flags = raw.ulButtons and 0xFFFF
        val wheelBits = flags and (RawInputUser32.RI_MOUSE_WHEEL or RawInputUser32.RI_MOUSE_HWHEEL)
        if (wheelBits == 0) return
        val data = (raw.ulButtons ushr 16).toShort().toInt()
        val rawNotches = data.toFloat() / RawInputUser32.WHEEL_DELTA.toFloat()
        val horizontal = wheelBits == RawInputUser32.RI_MOUSE_HWHEEL
        val device = deviceName(raw.hDevice)
        lastDevice = device
        val dial = isTabletDevice(device)
        correlator.record(rawNotches, horizontal = horizontal, isDial = dial)
        onEvent?.invoke(
            "raw wheel notches=${String.format(Locale.ROOT, "%.2f", rawNotches)} hw=$horizontal " +
                "dial=$dial device=${device ?: "-"}",
        )
        if (!dial) return
        dialHardwareSeen = true
        lastDialNanos = System.nanoTime()
        onNotches(data / RawInputUser32.WHEEL_DELTA)
    }

    private fun deviceName(device: Pointer?): String? {
        if (device == null) return null
        val key = Pointer.nativeValue(device)
        deviceNames[key]?.let { return it.ifEmpty { null } }
        val resolved = runCatching {
            val size = IntByReference(0)
            library.GetRawInputDeviceInfoW(device, RawInputUser32.RIDI_DEVICENAME, null, size)
            if (size.value <= 1) return@runCatching null
            val buffer = Memory(size.value.toLong() * 2L)
            val copied = library.GetRawInputDeviceInfoW(device, RawInputUser32.RIDI_DEVICENAME, buffer, size)
            if (copied <= 0) null else buffer.getWideString(0)
        }.getOrNull()
        deviceNames[key] = resolved.orEmpty()
        return resolved
    }

    override fun close() {
        lastDialNanos = 0L
        deviceNames.clear()
        correlator.clear()
        runCatching {
            val device = RawInputDevice().apply {
                usUsagePage = RawInputUser32.HID_USAGE_PAGE_GENERIC
                usUsage = RawInputUser32.HID_USAGE_GENERIC_MOUSE
                dwFlags = RawInputUser32.RIDEV_REMOVE
                write()
            }
            library.RegisterRawInputDevices(device.pointer, 1, device.size())
        }
    }

    companion object {
        private const val INITIAL_BUFFER_BYTES = 128
        private const val MAX_BUFFER_BYTES = 4096

        fun open(
            window: Window,
            log: (String) -> Unit,
            onNotches: (Int) -> Unit,
            onEvent: ((String) -> Unit)? = null,
        ): TabletWheel? {
            val library = runCatching {
                Native.load("user32", RawInputUser32::class.java) as RawInputUser32
            }.getOrElse {
                log("wheel: user32 unavailable (${it.message})")
                return null
            }
            val hwnd = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: run {
                log("wheel: the window has no handle yet")
                return null
            }
            val device = RawInputDevice().apply {
                usUsagePage = RawInputUser32.HID_USAGE_PAGE_GENERIC
                usUsage = RawInputUser32.HID_USAGE_GENERIC_MOUSE
                // Foreground capture only (`dwFlags = 0`): avoids background WM_INPUT traffic on 1000 Hz+ mice.
                dwFlags = 0
                hwndTarget = hwnd
                write()
            }
            val registered = library.RegisterRawInputDevices(device.pointer, 1, device.size())
            if (!registered) {
                log("wheel: RegisterRawInputDevices refused (${Native.getLastError()})")
                return null
            }
            log("wheel: raw input registered for mice")
            return TabletWheel(library, hwnd, onNotches, onEvent)
        }
    }
}
