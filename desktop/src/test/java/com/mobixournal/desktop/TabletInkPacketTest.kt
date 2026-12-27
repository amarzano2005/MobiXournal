package com.mobixournal.desktop

import com.mobixournal.desktop.ink.InkUser32
import com.mobixournal.desktop.ink.PenPointerInfo
import com.mobixournal.desktop.ink.decodePointerPenPacket
import com.mobixournal.desktop.ink.orderPointerHistoryChronologically
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletInkPacketTest {

    @Test
    fun `history entries are reversed from Win32 newest-first into chronological order`() {
        val newest = "sample-3"
        val middle = "sample-2"
        val oldest = "sample-1"
        assertEquals(
            listOf(oldest, middle, newest),
            orderPointerHistoryChronologically(listOf(newest, middle, oldest)),
        )
        assertEquals(listOf("only"), orderPointerHistoryChronologically(listOf("only")))
        assertTrue(orderPointerHistoryChronologically(emptyList<String>()).isEmpty())
    }

    @Test
    fun `decodes contact, hover, barrel, eraser and pressure flags into PenPacket`() {
        val down = PenPointerInfo().apply {
            pointerInfo.pointerFlags = InkUser32.POINTER_FLAG_INCONTACT or InkUser32.POINTER_FLAG_INRANGE
            penFlags = InkUser32.PEN_FLAG_BARREL or InkUser32.PEN_FLAG_ERASER
            penMask = InkUser32.PEN_MASK_PRESSURE or InkUser32.PEN_MASK_TILT_X or InkUser32.PEN_MASK_TILT_Y
            pressure = 512
            tiltX = 30
            tiltY = 40
        }
        val packet = decodePointerPenPacket(down, clientX = 120f, clientY = 240f, atNanos = 99L)
        assertEquals(120f, packet.x, 1e-4f)
        assertEquals(240f, packet.y, 1e-4f)
        assertEquals(0.5f, packet.pressure!!, 1e-5f)
        assertTrue(packet.tip)
        assertTrue(packet.near)
        assertTrue(packet.barrel)
        assertTrue(packet.eraser)
        assertEquals(99L, packet.atNanos)

        val invertedHover = PenPointerInfo().apply {
            pointerInfo.pointerFlags = InkUser32.POINTER_FLAG_INRANGE
            penFlags = InkUser32.PEN_FLAG_INVERTED
            penMask = 0
        }
        val hoverPacket = decodePointerPenPacket(invertedHover, clientX = 50f, clientY = 60f, atNanos = 100L)
        assertFalse(hoverPacket.tip)
        assertTrue(hoverPacket.near)
        assertFalse(hoverPacket.barrel)
        assertTrue(hoverPacket.eraser)
    }
}
