package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.shell.CURSOR_MIN_PX
import com.mobixournal.desktop.shell.toolCursorDiameterPx
import com.mobixournal.desktop.shell.toolPointerIcon
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.tooltipLabel

import androidx.compose.ui.input.pointer.PointerIcon
import com.mobixournal.render.eraserRadiusPt
import java.awt.Cursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pen's pointer: a ring the size of the line the tool will write.
 *
 * What the window must not get wrong is the size: a ring that says 4 pt and a stroke that lands at 12 pt
 * is worse than the arrow it replaced. The eraser is the interesting case — its geometry is a **radius**
 * (`eraserRadiusPt`), so the ring is not the pen's width doubled, and a test that assumed so would pass
 * while the window drew half a rubber.
 */
class DesktopCursorTest {

    @Test
    fun `the ring is the tool's width on screen, with a floor`() {
        // A 10 pt pen at 100 % on a 1× display: 10 pixels across.
        assertEquals(10f, toolCursorDiameterPx(DesktopTool.PEN, 10f, zoom = 1f, density = 1f)!!, 1e-4f)
        // At 200 % the line is twice as wide on screen, so the ring is too.
        assertEquals(20f, toolCursorDiameterPx(DesktopTool.PEN, 10f, zoom = 2f, density = 1f)!!, 1e-4f)
        assertEquals(
            "and a highlighter is a band of its own width",
            10.0,
            toolCursorDiameterPx(DesktopTool.HIGHLIGHTER, 10f, zoom = 1f, density = 1f)!!.toDouble(),
            1e-4,
        )
        assertEquals(
            "a 0.5 pt pen still has to be findable",
            CURSOR_MIN_PX.toDouble(),
            toolCursorDiameterPx(DesktopTool.PEN, 0.5f, zoom = 1f, density = 1f)!!.toDouble(),
            1e-4,
        )
    }

    @Test
    fun `the eraser's ring is its effective diameter across both modes with no hidden floor`() {
        val partial = toolCursorDiameterPx(DesktopTool.ERASER, 16f, zoom = 1f, density = 1f)!!
        val whole = toolCursorDiameterPx(DesktopTool.ERASER_WHOLE, 16f, zoom = 1f, density = 1f)!!
        assertEquals(
            "the shared eraser geometry decides the size",
            eraserRadiusPt(16f) * 2.0,
            partial.toDouble(),
            1e-4,
        )
        assertEquals("both eraser modes share the exact same diameter", partial, whole, 1e-4f)
        assertEquals(8.0, toolCursorDiameterPx(DesktopTool.ERASER, 8f, zoom = 1f, density = 1f)!!.toDouble(), 1e-4)
        assertEquals(16.0, toolCursorDiameterPx(DesktopTool.ERASER, 8f, zoom = 2f, density = 1f)!!.toDouble(), 1e-4)
    }

    /**
     * The pointer over the sheet is the **tool's**: no arrow beside the ring, the hand for the hand.
     *
     * A ring drawn beside the mouse's arrow pointed at nothing — two marks for one point, one of them
     * saying the wrong thing — so a tool whose ring is up wears a cursor with no picture, and the ring is
     * the pointer. The Hand moves the page and gets the hand, and Space (the hand's pan with any tool
     * picked) wears the hand too.
     */
    @Test
    fun `the pointer is the tool's, not always the arrow`() {
        val blank = toolPointerIcon(DesktopTool.PEN, ringVisible = true)
        assertEquals("a drawing tool's ring is the pointer", blank, toolPointerIcon(DesktopTool.ERASER, true))
        assertEquals("and a highlighter's too", blank, toolPointerIcon(DesktopTool.HIGHLIGHTER, true))
        assertTrue(
            "which is not the desktop's arrow",
            blank != toolPointerIcon(DesktopTool.PEN, ringVisible = false),
        )
        assertEquals(
            "the hand pans, so it wears the hand",
            toolPointerIcon(DesktopTool.HAND, ringVisible = false),
            toolPointerIcon(DesktopTool.PEN, ringVisible = false, panMode = true),
        )
    }

    /**
     * The **pen-tip ring** does not swap the pointer: its faces are aimed at with the tool's own ring, which the
     * ring's layer paints above the glass, so the cursor stays picture-free and no arrow appears beside it.
     */
    @Test
    fun `the open ring keeps the tool's pointer, not an arrow`() {
        assertEquals(
            "a drawing tool's ring is still the pointer over the ring's own faces",
            toolPointerIcon(DesktopTool.PEN, ringVisible = true),
            toolPointerIcon(DesktopTool.ERASER, ringVisible = true),
        )
        assertTrue(
            "and it is not the desktop's arrow",
            toolPointerIcon(DesktopTool.PEN, ringVisible = true) != PointerIcon.Default,
        )
    }

    /**
     * The hand's pointer is the hand **even when a shape's ring is offered** — Space held with the pen
     * picked is the hand's pan, and a ring over it would promise ink that is not going to land.
     */
    @Test
    fun `the hand beats the ring, and a figure wears the ring`() {
        assertEquals(
            "space with any tool is the hand's pan",
            PointerIcon.Hand,
            toolPointerIcon(DesktopTool.RECTANGLE, ringVisible = true, panMode = true),
        )
        assertEquals(
            "and the hand itself",
            PointerIcon.Hand,
            toolPointerIcon(DesktopTool.HAND, ringVisible = false),
        )
        assertTrue(
            "a figure's ring is the pointer, with no arrow beside it",
            toolPointerIcon(DesktopTool.RECTANGLE, ringVisible = true) !=
                toolPointerIcon(DesktopTool.RECTANGLE, ringVisible = false),
        )
    }

    /**
     * Every tool that marks the page **at the pen's width** wears the ring; the hand and Text do not.
     *
     * A figure, a circuit, vertical space and the selection all write at the pen's width, and the person
     * drawing at 27 % needs the same width readout they get from the pen — the window used to draw the
     * ring for the pen and the highlighter only, so half the tools acted at a point nobody could see.
     *
     * **Text** is the one marking slot that is not a band of ink: a circle the size of the nib promised a
     * width no character has, so it wears the text cursor instead and the field shows the caret.
     *
     * **Audio tap** is the other: it picks the stroke under the pointer and replays it, so a ring the pen's
     * size would promise ink it never lays down (`desktop-audio-tap-and-y-key`).
     *
     * **The guides** are the third: the slot poses an instrument laid on the page rather than drawing a band
     * of its own, and its strokes are the pen's (`docs/drawing-tools.md`).
     */
    @Test
    fun `the ring is for the tools that lay ink at a width`() {
        for (tool in DesktopTool.entries) {
            val ring = toolCursorDiameterPx(tool, 4f, zoom = 1f, density = 1f)
            // The PDF text slot selects words with an I-beam; a nib-sized ring would promise ink.
            if (tool == DesktopTool.HAND || tool == DesktopTool.TEXT || tool == DesktopTool.AUDIO ||
                tool == DesktopTool.PDF_TEXT_SELECT || tool == DesktopTool.SETSQUARE ||
                tool == DesktopTool.COMPASS
            ) {
                assertNull("$tool is not a band of ink, so it has no ring", ring)
            } else {
                assertTrue("$tool marks the page, so it wears a ring", ring != null && ring > 0f)
            }
        }
    }

    /** The Text slot wears the platform's **text cursor**: what a press there produces is a caret. */
    @Test
    fun `text wears the text cursor, not a blank pointer`() {
        val text = toolPointerIcon(DesktopTool.TEXT, ringVisible = false)
        assertEquals(
            "the bar every text field on the desktop wears",
            PointerIcon(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR)),
            text,
        )
        assertTrue("and not the arrow", text != PointerIcon.Default)
        assertEquals(
            "Space still pans with the hand",
            PointerIcon.Hand,
            toolPointerIcon(DesktopTool.TEXT, ringVisible = false, panMode = true),
        )
    }

    @Test
    fun `pdf word hover shows I-beam only in Hand and PDF text select, not Marquee or Lasso`() {
        val iBeam = PointerIcon(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR))
        assertEquals(iBeam, toolPointerIcon(DesktopTool.HAND, ringVisible = false, overPdfWord = true))
        assertEquals(iBeam, toolPointerIcon(DesktopTool.PDF_TEXT_SELECT, ringVisible = false, overPdfWord = true))
        assertTrue(toolPointerIcon(DesktopTool.MARQUEE, ringVisible = true, overPdfWord = true) != iBeam)
        assertTrue(toolPointerIcon(DesktopTool.LASSO, ringVisible = true, overPdfWord = true) != iBeam)
        assertEquals("Hand", DesktopTool.HAND.label)
        assertTrue(DesktopTool.HAND.tooltipLabel().contains("PDF text", ignoreCase = true))
    }

    @Test
    fun `the pen cursor ring stays hollow across HiDPI scales and respects minimum dp floor`() {
        for (density in listOf(1f, 1.25f, 1.5f, 2f)) {
            for (widthPt in listOf(0.5f, 2f, 10f)) {
                val diameter = toolCursorDiameterPx(DesktopTool.PEN, widthPt, zoom = 1f, density = density)!!
                assertTrue(
                    "minimum cursor diameter scales with DPI at $density (got $diameter)",
                    diameter >= CURSOR_MIN_PX * density - 1e-4f,
                )
                val metrics = com.mobixournal.desktop.shell.cursorRingMetrics(diameter, density)
                assertTrue(
                    "ring must remain hollow at density=$density width=$widthPt (inner=${metrics.innerClearRadiusPx})",
                    metrics.innerClearRadiusPx > 0.5f,
                )
            }
        }
    }

    @Test
    fun `page canvas gates tool cursor on overPage and clears hover unconditionally on Exit`() {
        val repoRoot = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }
            .first { java.io.File(it, "AGENTS.md").isFile && java.io.File(it, "docs").isDirectory }
        val source = java.io.File(repoRoot, "desktop/src/main/java/com/mobixournal/desktop/sheet/PageCanvas.kt").readText()
        assertTrue(
            "hoverTracking Exit must clear hover even after Wintab packets",
            source.contains(".onPointerEvent(PointerEventType.Exit) { pointer.hover.value = null }"),
        )
        assertTrue(
            "drawSheetChrome must gate drawToolCursor on overPage",
            source.contains("if (!overPage) return"),
        )
        val cursorSource = java.io.File(repoRoot, "desktop/src/main/java/com/mobixournal/desktop/shell/DesktopCursor.kt").readText()
        assertTrue(
            "eraser cursor must draw a hollow circle, not the eraser glyph",
            !cursorSource.contains("ToolGlyph.ERASER") && cursorSource.contains("PathEffect.dashPathEffect"),
        )
    }

    @Test
    fun `desktop eraser width settings persist independently from pen ink width`() {
        val file = java.nio.file.Files.createTempFile("mobix-eraser-test-", ".properties").toFile()
        try {
            val settings = com.mobixournal.desktop.settings.DesktopSettings(file)
            assertEquals(16f, settings.eraserWidth, 1e-4f)
            assertEquals(listOf(8f, 16f, 32f), settings.eraserWidths)

            var tool = DesktopTool.ERASER
            val inkState = com.mobixournal.desktop.ink.DesktopInkState(settings) { tool }
            val initialPenWidth = settings.inkWidth

            inkState.pickWidth(32f)
            assertEquals(32f, inkState.eraserWidth, 1e-4f)
            assertEquals(32f, settings.eraserWidth, 1e-4f)
            assertEquals(initialPenWidth, settings.inkWidth, 1e-4f)

            tool = DesktopTool.ERASER_WHOLE
            inkState.stepWidth(-1)
            assertEquals(16f, inkState.eraserWidth, 1e-4f)
            assertEquals(initialPenWidth, settings.inkWidth, 1e-4f)

            inkState.redefineEraserWidthSlot(1, 20f)
            assertEquals(20f, inkState.eraserWidth, 1e-4f)
            assertEquals(listOf(8f, 20f, 32f), settings.eraserWidths)
            assertEquals(initialPenWidth, settings.inkWidth, 1e-4f)

            val reloaded = com.mobixournal.desktop.settings.DesktopSettings(file)
            assertEquals(20f, reloaded.eraserWidth, 1e-4f)
            assertEquals(listOf(8f, 20f, 32f), reloaded.eraserWidths)
        } finally {
            file.delete()
        }
    }
}
