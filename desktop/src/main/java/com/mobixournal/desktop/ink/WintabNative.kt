package com.mobixournal.desktop.ink

import com.sun.jna.Library
import com.sun.jna.Pointer
import com.sun.jna.Structure

/**
 * Native JNA ABI definitions for `wintab32.dll`, quoted from `wintab.h`.
 *
 * Extracted from `TabletWintab.kt` so both stay well under the file-size ceiling.
 */
internal interface WintabApi : Library {

    fun WTInfoA(category: Int, index: Int, buffer: Pointer?): Int

    fun WTOpenA(hwnd: Pointer?, context: WintabLogContext, enable: Boolean): Pointer?

    fun WTClose(context: Pointer?): Boolean

    fun WTEnable(context: Pointer?, enable: Boolean): Boolean

    fun WTOverlap(context: Pointer?, toTop: Boolean): Boolean

    fun WTGetA(context: Pointer?, logContext: WintabLogContext): Boolean

    fun WTSetA(context: Pointer?, logContext: WintabLogContext): Boolean

    fun WTPacket(context: Pointer?, serial: Int, packet: Pointer?): Boolean

    fun WTPacketsGet(context: Pointer?, maximum: Int, packets: Pointer?): Int

    fun WTQueueSizeGet(context: Pointer?): Int

    fun WTQueueSizeSet(context: Pointer?, nPkts: Int): Boolean

    companion object {
        /** Info categories and the device indices this reader asks about (`wintab.h`). */
        const val WTI_INTERFACE = 1
        const val IFC_SPECVERSION = 2
        const val IFC_NDEVICES = 4
        const val WTI_DEVICES = 100
        const val DVC_NAME = 1
        const val DVC_X = 12
        const val DVC_Y = 13
        const val DVC_NPRESSURE = 15
        const val DVC_ORIENTATION = 17

        /** The default **device** context: template for a context of the window's own. */
        const val WTI_DEFCONTEXT = 3

        /** The default **system** context: coordinates already mapped to the screen. */
        const val WTI_DEFSYSCTX = 4

        /** `CXO_SYSTEM`: driver maps coordinates to the screen and ignores `lcIn`/`lcOut`. */
        const val CXO_SYSTEM = 0x0001

        /** `CXO_MESSAGES`: deliver `WT_PACKET` and lifecycle messages to the owning window. */
        const val CXO_MESSAGES = 0x0004

        /** Wintab window message base and lifecycle messages (`WT_DEFBASE = 0x7FF0`). */
        const val WT_DEFBASE = 0x7FF0
        const val WT_PACKET = 0x7FF0
        const val WT_CTXOPEN = 0x7FF1
        const val WT_CTXCLOSE = 0x7FF2
        const val WT_CTXUPDATE = 0x7FF3
        const val WT_CTXOVERLAP = 0x7FF4
        const val WT_PROXIMITY = 0x7FF5
        const val WT_INFOCHANGE = 0x7FF6

        /** Packet masks: what the context reports, in the order the struct decodes them. */
        const val PK_STATUS = 0x0002
        const val PK_BUTTONS = 0x0040
        const val PK_X = 0x0080
        const val PK_Y = 0x0100
        const val PK_NORMAL_PRESSURE = 0x0400
        const val PK_ORIENTATION = 0x1000

        /** `TPS_PROXIMITY`: the cursor is **out** of the context's sensing range (clear = in proximity). */
        const val TPS_PROXIMITY = 0x0001

        /** `TPS_QUEUE_ERR`: the context's packet queue overflowed and dropped packets. */
        const val TPS_QUEUE_ERR = 0x0002

        /** `TPS_INVERT`: the eraser end of the pen is active. */
        const val TPS_INVERT = 0x0010

        /** Button numbers in `pkButtons` low word. */
        const val BTN_TIP = 1
        const val BTN_STYLUS = 2

        /** `pkButtons` low word holds pressed buttons; high word is the change mask. */
        const val BUTTON_WORD_MASK = 0xFFFF

        /** `TU_CIRCLE`: orientation angles are in tenths of a degree. */
        const val TU_CIRCLE = 3
    }
}

/**
 * Lightweight snapshot of the active Wintab device used to tell real hardware changes
 * apart from unrelated `WM_DEVICECHANGE` (`DBT_DEVNODES_CHANGED`) broadcasts.
 */
internal data class WintabDeviceSignature(
    val deviceCount: Int,
    val deviceIndex: Int,
    val deviceName: String,
    val pressureMax: Int,
    val pktRate: Int,
    val sysOrgY: Int,
    val sysExtY: Int,
)

/**
 * The pen's buttons decoded from a packet's `pkButtons`.
 *
 * Wintab puts one bit per button in the low word ([WintabApi.BUTTON_WORD_MASK]) and its change mask
 * above it; masking here prevents a change flag from reading as a permanently held button.
 */
internal data class WintabButtons(val tip: Boolean, val barrel: Boolean) {

    companion object {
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
 * `LOGCONTEXT`, the context description `WTInfoA` fills and `WTOpenA` / `WTGetA` / `WTSetA` take.
 *
 * Its 172-byte size on x64 is asserted by `TabletWintabTest`.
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
 * A packet in the order `PK_STATUS | PK_BUTTONS | PK_X | PK_Y | PK_NORMAL_PRESSURE | PK_ORIENTATION`
 * lays out its fields.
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
 * The system context's y axis mapping into Windows screen pixels.
 *
 * When `sysExtY >= 0`, Wintab measures y upward from `sysOrgY + sysExtY`; when negative,
 * coordinates are already top-down.
 */
internal data class ScreenYMapping(private val bottom: Int, val bottomUp: Boolean) {

    fun of(y: Int): Int = if (bottomUp) bottom - y else y

    fun describe(): String =
        if (bottomUp) "bottom-up from $bottom" else "already top-down (sysExtY is negative)"

    companion object {
        fun of(sysOrgY: Int, sysExtY: Int): ScreenYMapping =
            if (sysExtY >= 0) ScreenYMapping(sysOrgY + sysExtY, bottomUp = true) else ScreenYMapping(sysOrgY, false)
    }
}

internal fun effectivePressureMax(declaredMax: Int, observedPressure: Int): Int =
    maxOf(declaredMax, observedPressure)
