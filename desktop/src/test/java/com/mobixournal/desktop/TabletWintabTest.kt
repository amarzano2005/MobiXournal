package com.mobixournal.desktop

import com.mobixournal.desktop.ink.PenContact
import com.mobixournal.desktop.ink.ScreenYMapping
import com.mobixournal.desktop.ink.WintabApi
import com.mobixournal.desktop.ink.WintabButtons
import com.mobixournal.desktop.ink.WintabLogContext
import com.mobixournal.desktop.ink.WintabPacket
import com.mobixournal.desktop.ink.effectivePressureMax
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.reopenDelayMs
import com.mobixournal.desktop.ink.settleDelayMs
import com.mobixournal.desktop.tools.Field

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wintab, as arithmetic and as the bytes the driver reads.
 *
 * A tablet cannot be faked on a build machine, so what is pinned here is everything around the packets:
 * the **layout** of the two structures the driver's DLL reads (`LOGCONTEXT` is 172 bytes on x64 and the
 * packet is its mask's fields in their bit order — a struct that drifted reads a pressure out of the
 * wrong four bytes), and the **units** the readings come in: fourteen-bit pressure, angles in tenths of
 * a degree with altitude measured up from the glass, and `TPS_INVERT` for the eraser end.
 *
 * The readings themselves were measured on the machine the window runs on, with `wintab32.dll` and the
 * correct `wintab.h` indices (`x` 0…50800, `y` 0…31750, `pressure` 0…16383, `orientation` 0…3600); the
 * table is in `docs/desktop-workstation.md`.
 */
class TabletWintabTest {

    @Test
    fun `the context structure is the size the driver reads`() {
        assertEquals(
            "sizeof(LOGCONTEXT) on x64 — the size the earlier probe measured against the driver",
            WintabLogContext.SIZE_BYTES,
            WintabLogContext().size(),
        )
    }

    @Test
    fun `a packet is its mask's fields, in bit order`() {
        // status, buttons, x, y, pressure, orientation (three ints) — eight 32-bit fields.
        val packet = WintabPacket().apply {
            status = 1
            buttons = 2
            x = 3
            y = 4
            pressure = 5
            azimuth = 6
            altitude = 7
            twist = 8
        }
        packet.write()
        assertEquals("eight 32-bit fields, and no padding between them", 32, packet.size())
        // Field-by-field, because JNA reads them in the order the struct declares: a shift would put
        // the pressure where the altitude belongs.
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8), (0 until 8).map { packet.pointer.getInt(it * 4L) })
    }

    @Test
    fun `fourteen bit pressure becomes the shared zero to one`() {
        val max = 16383
        assertEquals(0f, contact(pressure = 0, pressureMax = max).pressure!!, 1e-6f)
        assertEquals(1f, contact(pressure = max, pressureMax = max).pressure!!, 1e-6f)
        assertEquals(0.5f, contact(pressure = max / 2, pressureMax = max).pressure!!, 1e-3f)
        assertEquals(
            "a reading past the declared range cannot draw wider than the pen",
            1f,
            contact(pressure = max * 2, pressureMax = max).pressure!!,
            1e-6f,
        )
        assertNull(
            "a device that declares no pressure draws at the tool's width, never at zero",
            contact(pressure = 100, pressureMax = 0).pressure,
        )
    }

    @Test
    fun `altitude measures up from the glass and the angles are tenths of a degree`() {
        val upright = contact(pressure = 800, pressureMax = 16383, altitude = 900, azimuth = 0, twist = 0)
        assertEquals("a pen held upright has no tilt", 0f, upright.tiltRad!!, 1e-4f)
        assertEquals("with no azimuth, no direction", 0f, upright.azimuthRad!!, 1e-4f)

        val leaning = contact(pressure = 800, pressureMax = 16383, altitude = 450, azimuth = 900, twist = 1800)
        assertEquals("altitude 45° is a pen at 45° from vertical", Math.PI / 4, leaning.tiltRad!!.toDouble(), 1e-4)
        assertEquals("azimuth 90° leans a quarter turn round", Math.PI / 2, leaning.azimuthRad!!.toDouble(), 1e-4)
        assertEquals("twist 180° is the pen turned over", Math.PI, leaning.rotationRad!!.toDouble(), 1e-4)
    }

    @Test
    fun `the system y is bottom-up, as the driver's own context declares`() {
        // WTInfo on this machine: sysOrgY = 0, sysExtY = 1440 — and a contact the pointer put at screen
        // y 415 arrived as system y 1025.
        val mapping = ScreenYMapping.of(sysOrgY = 0, sysExtY = 1440)
        assertTrue(mapping.bottomUp)
        assertEquals("the top of the desktop is the extent", 0, mapping.of(1440))
        assertEquals("and a contact is measured up from its bottom", 415, mapping.of(1025))

        val reversed = ScreenYMapping.of(sysOrgY = 0, sysExtY = -1440)
        assertFalse("a driver that declares a negative extent has reversed the axis itself", reversed.bottomUp)
        assertEquals("so its reading is taken as it comes", 1025, reversed.of(1025))
    }

    /**
     * The button word, decoded: the tip is its first bit, and **every other button that is down is the
     * side button** — the reading the ring is summoned with.
     *
     * The high word is Wintab's change mask and must never be read as a press: a driver that flags "button
     * 1 changed" would otherwise report the button held for ever, and a ring that opens on a press would
     * open on every packet.
     */
    @Test
    fun `the barrel is its own button bit`() {
        assertFalse("nothing down", WintabButtons.of(0).tip)
        assertFalse("nothing down", WintabButtons.of(0).barrel)

        assertTrue("the tip is the driver's button 1", WintabButtons.of(WintabApi.BTN_TIP).tip)
        assertFalse("and it is not the side button", WintabButtons.of(WintabApi.BTN_TIP).barrel)

        assertFalse("the first side button is not the tip", WintabButtons.of(WintabApi.BTN_STYLUS).tip)
        assertTrue("it is the barrel", WintabButtons.of(WintabApi.BTN_STYLUS).barrel)

        // A pen whose firmware numbered its button 3 — or a pen with two of them — still answers.
        assertTrue("any other button is a side button", WintabButtons.of(1 shl 2).barrel)
        assertTrue(
            "both at once: still no tip, still a barrel",
            WintabButtons.of(WintabApi.BTN_TIP or WintabApi.BTN_STYLUS).let { it.tip && it.barrel },
        )

        // The change mask lives above the button word: a bare change flag is no press at all.
        val changedOnly = 0x0001_0000
        assertFalse("a change flag alone is not the tip", WintabButtons.of(changedOnly).tip)
        assertFalse("nor the barrel", WintabButtons.of(changedOnly).barrel)
        assertTrue(
            "and a held button beside its own change flag is still one press",
            WintabButtons.of(WintabApi.BTN_STYLUS or changedOnly).barrel,
        )
    }

    @Test
    fun `the inverted cursor is the eraser end`() {
        assertTrue(contact(pressure = 500, pressureMax = 16383, status = WintabApi.TPS_INVERT).eraser)
        assertFalse(contact(pressure = 500, pressureMax = 16383, status = 0).eraser)
    }

    @Test
    fun `a pressure reading above the declared range expands the range instead of amplifying`() {
        assertEquals(16383, effectivePressureMax(declaredMax = 16383, observedPressure = 8000))
        assertEquals(16383, effectivePressureMax(declaredMax = 8191, observedPressure = 16383))
        assertEquals(0, effectivePressureMax(declaredMax = 0, observedPressure = 0))
    }

    @Test
    fun `reconnect backoff retries and then stops`() {
        assertEquals(400, reopenDelayMs(0))
        assertEquals(1000, reopenDelayMs(1))
        assertEquals(2000, reopenDelayMs(2))
        assertEquals(4000, reopenDelayMs(3))
        assertNull(reopenDelayMs(4))
    }

    @Test
    fun `signature settle schedule checks at 1s, 2_5s and 5s then stops`() {
        assertEquals(1000, settleDelayMs(0))
        assertEquals(1500, settleDelayMs(1))
        assertEquals(2500, settleDelayMs(2))
        assertNull(settleDelayMs(3))
    }

    @Test
    fun `wintab open never takes an AWT Window so AWT-Windows cannot deadlock on AWTTreeLock`() {
        val openMethods = com.mobixournal.desktop.ink.TabletWintab.Companion::class.java.declaredMethods
            .filter { it.name == "open" }
        assertTrue("TabletWintab.open must exist", openMethods.isNotEmpty())
        assertTrue(
            "TabletWintab.open must accept an HWND Pointer rather than java.awt.Window",
            openMethods.none { m -> m.parameterTypes.any { it == java.awt.Window::class.java } },
        )
    }

    @Test
    fun `wintab lifecycle message and info constants match wintab h`() {
        assertEquals(0x7FF0, WintabApi.WT_PACKET)
        assertEquals(0x7FF1, WintabApi.WT_CTXOPEN)
        assertEquals(0x7FF2, WintabApi.WT_CTXCLOSE)
        assertEquals(0x7FF3, WintabApi.WT_CTXUPDATE)
        assertEquals(0x7FF4, WintabApi.WT_CTXOVERLAP)
        assertEquals(0x7FF5, WintabApi.WT_PROXIMITY)
        assertEquals(0x7FF6, WintabApi.WT_INFOCHANGE)
        assertEquals(1, WintabApi.DVC_NAME)
        assertEquals(4, WintabApi.IFC_NDEVICES)
        assertEquals(0x0001, WintabApi.TPS_PROXIMITY)
        assertEquals(0x0002, WintabApi.TPS_QUEUE_ERR)
        assertEquals(0x0010, WintabApi.TPS_INVERT)
    }

    @Test
    fun `wintab api declares queue size get and set`() {
        val methods = WintabApi::class.java.declaredMethods.map { it.name }.toSet()
        assertTrue("WTQueueSizeGet must be declared", "WTQueueSizeGet" in methods)
        assertTrue("WTQueueSizeSet must be declared", "WTQueueSizeSet" in methods)
    }

    private fun contact(
        pressure: Int,
        pressureMax: Int,
        status: Int = 0,
        altitude: Int = 900,
        azimuth: Int = 0,
        twist: Int = 0,
    ): PenContact {
        val packet = WintabPacket().apply {
            this.status = status
            this.buttons = WintabApi.BTN_TIP
            this.pressure = pressure
            this.altitude = altitude
            this.azimuth = azimuth
            this.twist = twist
        }
        return PenContact.of(packet, pressureMax, atNanos = 1_000L)
    }
}
