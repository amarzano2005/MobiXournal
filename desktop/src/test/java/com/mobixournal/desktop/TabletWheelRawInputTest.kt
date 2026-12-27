package com.mobixournal.desktop

import com.mobixournal.desktop.ink.RawInput
import com.mobixournal.desktop.ink.RawInputUser32
import com.mobixournal.desktop.ink.TabletWheel
import com.mobixournal.desktop.ink.isTabletDevice
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletWheelRawInputTest {

    @Test
    fun `RawInput layout matches x64 SDK sizes`() {
        val raw = RawInput()
        assertEquals("sizeof(RAWINPUT) mouse report", RawInput.SIZE_BYTES, raw.size())
        raw.ulButtons = 0x0078_0400
        raw.write()
        assertEquals("ulButtons offset on x64", 0x0078_0400, raw.pointer.getInt(28L))
    }

    @Test
    fun `recognises major drawing tablet virtual HID paths and ignores mice`() {
        assertTrue(isTabletDevice("""\\?\HID#TABLETHID&COL01#1&4784345&2&0000#{884b96c3}"""))
        assertTrue(isTabletDevice("""\\?\HID#VID_256C&PID_006E#6&abc""")) // Huion / Gaomon
        assertTrue(isTabletDevice("""\\?\HID#VID_056A&PID_037A#6&abc""")) // Wacom
        assertTrue(isTabletDevice("""\\?\HID#VID_28BD&PID_0914#6&abc""")) // XP-Pen / Ugee
        assertTrue(isTabletDevice("""\\?\HID#VID_2FEB&PID_0001#6&abc""")) // Veikk
        assertTrue(isTabletDevice("""\\?\HID#VID_32B6&PID_0001#6&abc""")) // Xencelabs
        assertFalse(isTabletDevice("""\\?\HID#VID_046D&PID_C539#7&123""")) // Logitech mouse
        assertFalse(isTabletDevice(null))
        assertFalse(isTabletDevice(""))
    }

    @Test
    fun `handle reads via GetRawInputData, caches device names, and clears cache on demand`() {
        val tabletHandle = 0x1001L
        val mouseHandle = 0x2002L
        val fake = FakeRawInputUser32(
            devicePaths = mapOf(
                tabletHandle to """\\?\HID#VID_056A&PID_037A#6&123""",
                mouseHandle to """\\?\HID#VID_046D&PID_C539#7&456""",
            ),
        )
        val notchesSeen = mutableListOf<Int>()
        val wheel = TabletWheel(fake, Pointer.createConstant(0x9999L), { notchesSeen += it }, null)

        // Fake opaque HRAWINPUT handles — dereferencing them directly would crash the JVM!
        val hRawTablet = 0xDEAD_BEEF_0001L
        val hRawMouse = 0xDEAD_BEEF_0002L
        fake.reports[hRawTablet] = mouseWheelReport(tabletHandle, wheelDelta = 120)
        fake.reports[hRawMouse] = mouseWheelReport(mouseHandle, wheelDelta = -120)

        wheel.handle(hRawMouse)
        assertFalse("mouse wheel must not trigger dial", wheel.recentDial())
        assertTrue(notchesSeen.isEmpty())
        assertEquals(1, fake.nameLookups)

        wheel.handle(hRawTablet)
        assertTrue("tablet wheel must trigger dial", wheel.recentDial())
        assertEquals(listOf(1), notchesSeen)
        assertEquals(2, fake.nameLookups)

        // Second notch from same handle hits the cache.
        wheel.handle(hRawTablet)
        assertEquals(listOf(1, 1), notchesSeen)
        assertEquals("cached hDevice avoids repeated Win32 queries", 2, fake.nameLookups)

        // Clearing cache forces re-lookup after WM_DEVICECHANGE.
        wheel.clearDeviceCache()
        wheel.handle(hRawTablet)
        assertEquals(3, fake.nameLookups)
        assertTrue(wheel.dialHardwareSeen)
    }

    @Test
    fun `correlator preserves fractional high-res deltas and horizontal wheel direction`() {
        val tabletHandle = 0x1001L
        val fake = FakeRawInputUser32(
            devicePaths = mapOf(tabletHandle to """\\?\HID#VID_256C&PID_006E#6&abc"""),
        )
        val wheel = TabletWheel(fake, Pointer.createConstant(0x9999L), {}, null)
        val hRawFine = 0xCAFE_0001L
        val hRawHoriz = 0xCAFE_0002L
        fake.reports[hRawFine] = wheelReport(tabletHandle, RawInputUser32.RI_MOUSE_WHEEL, wheelDelta = 30)
        fake.reports[hRawHoriz] = wheelReport(tabletHandle, RawInputUser32.RI_MOUSE_HWHEEL, wheelDelta = -60)

        wheel.handle(hRawFine)
        wheel.handle(hRawHoriz)

        val fine = wheel.consumeStamp(0f, -0.25f)
        assertTrue(fine != null && fine.isDial && !fine.horizontal)
        assertEquals(0.25f, fine!!.notches, 1e-5f)

        val horiz = wheel.consumeStamp(0.5f, 0f)
        assertTrue(horiz != null && horiz.isDial && horiz.horizontal)
        assertEquals(-0.5f, horiz!!.notches, 1e-5f)
    }

    private fun mouseWheelReport(hDevice: Long, wheelDelta: Int): ByteArray =
        wheelReport(hDevice, RawInputUser32.RI_MOUSE_WHEEL, wheelDelta)

    private fun wheelReport(hDevice: Long, flag: Int, wheelDelta: Int): ByteArray {
        val raw = RawInput().apply {
            dwType = RawInputUser32.RIM_TYPEMOUSE
            dwSize = RawInput.SIZE_BYTES
            this.hDevice = Pointer.createConstant(hDevice)
            ulButtons = flag or (wheelDelta shl 16)
        }
        raw.write()
        return raw.pointer.getByteArray(0, RawInput.SIZE_BYTES)
    }

    private class FakeRawInputUser32(
        private val devicePaths: Map<Long, String>,
    ) : RawInputUser32 {
        val reports = mutableMapOf<Long, ByteArray>()
        var nameLookups = 0

        override fun RegisterRawInputDevices(devices: Pointer, count: Int, size: Int): Boolean = true

        override fun GetRawInputData(
            hRawInput: Pointer?,
            uiCommand: Int,
            pData: Pointer?,
            pcbSize: IntByReference,
            cbSizeHeader: Int,
        ): Int {
            assertEquals(RawInputUser32.RID_INPUT, uiCommand)
            assertEquals(8 + 2 * Native.POINTER_SIZE, cbSizeHeader)
            val bytes = reports[hRawInput?.let { Pointer.nativeValue(it) }] ?: return -1
            if (pData == null) {
                pcbSize.value = bytes.size
                return 0
            }
            val copy = bytes.size.coerceAtMost(pcbSize.value)
            pData.write(0, bytes, 0, copy)
            pcbSize.value = copy
            return copy
        }

        override fun GetRawInputDeviceInfoW(
            device: Pointer?,
            command: Int,
            data: Pointer?,
            size: IntByReference,
        ): Int {
            val path = devicePaths[device?.let { Pointer.nativeValue(it) }] ?: return -1
            val chars = path.length + 1
            if (data == null) {
                nameLookups++
                size.value = chars
                return 0
            }
            data.setWideString(0, path)
            size.value = chars
            return chars
        }
    }
}
