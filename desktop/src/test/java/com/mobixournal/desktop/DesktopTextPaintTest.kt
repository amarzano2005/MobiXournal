package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.PagePicture
import com.mobixournal.desktop.sheet.PageView
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.sheet.number
import com.mobixournal.desktop.tools.TextBoxDraft
import com.mobixournal.desktop.tools.TextBoxHost

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.TextElement
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A text box is painted at its **point size**, on any display — and the one being retyped is left to
 * the in-place field instead of being painted under it.
 *
 * The page is measured in pt and painted in px (`pxPerPt = zoom × density`), so a 40 pt box has to be
 * 40 px tall per point of density — twice as many pixels at density 2, not four times. Asking for `.sp`
 * on a page point multiplied the density in a second time, so every box (and every formula, which asks
 * the same question — `TexPainter`) was painted [density] times too large while its own position stayed
 * right: on a 150 % Windows display the words spilled out of the place they were written.
 *
 * The ratio is measured through a real scene, because the density is the scene's and the size is only
 * visible in the pixels it produces.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopTextPaintTest {

    private fun page(): Page = Page(
        width = 200.0,
        height = 60.0,
        background = Background.Solid(color = 0xFFFFFFFF.toInt(), style = "plain"),
        layers = listOf(
            Layer(
                listOf(
                    TextElement(
                        font = "Sans",
                        size = 40.0,
                        x = 10.0,
                        y = 8.0,
                        color = 0xFF000000.toInt(),
                        content = "Hxg",
                    ),
                ),
            ),
        ),
    )

    /** How many device pixels tall the words are, painted at [density]. */
    private fun inkHeight(density: Float): Int {
        val page = page()
        val scene = ImageComposeScene(
            (page.width * density).toInt(),
            (page.height * density).toInt(),
            Density(density),
        ) { PageView(page = page, scale = 1f) }
        try {
            val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            val image = ImageIO.read(ByteArrayInputStream(png))
            var top = Int.MAX_VALUE
            var bottom = -1
            val pixels = IntArray(image.width * image.height)
            image.getRGB(0, 0, image.width, image.height, pixels, 0, image.width)
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    val argb = pixels[y * image.width + x]
                    // Transparent is the desk around the sheet; the paper is white. Only the words
                    // (and their antialiasing) are dark and opaque.
                    if (argb ushr 24 and 0xFF != 0xFF) continue
                    val r = argb shr 16 and 0xFF
                    val g = argb shr 8 and 0xFF
                    val b = argb and 0xFF
                    if ((r + g + b) / 3 >= 160) continue
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
            assertTrue("the fixture paints some words at density $density", bottom >= 0)
            return bottom - top + 1
        } finally {
            scene.close()
        }
    }

    /**
     * The sheet leaves the box the in-place field has taken over to the field.
     *
     * Without it the old words are painted under the new ones for the whole of a retype — the doubled
     * text that made correcting a box unreadable. The skip is part of the picture's key, so opening and
     * closing a box re-records the sheet once each: that is the price of hiding an element already in
     * the recording, and it is paid once per edit, not per frame.
     */
    @Test
    fun `the box being retyped is not painted under the field`() {
        val page = page()
        val box = page.layers.single().elements.single()
        val picture = PagePicture()
        var skip by mutableStateOf<Element?>(null)
        val scene = ImageComposeScene(200, 60, Density(1f)) {
            val measurer = rememberTextMeasurer()
            Canvas(Modifier.fillMaxSize()) {
                picture.draw(this, page, Viewport(zoom = 1f), 1f, 1f, null, emptySet(), measurer, skip)
            }
        }
        try {
            assertTrue("the words are painted while nothing is being retyped", darkPixels(scene.render()) > 20)

            skip = box
            Snapshot.sendApplyNotifications()
            scene.render()

            assertEquals("with the box hidden, nothing of it is left on the sheet", 0, darkPixels(scene.render()))
            assertEquals("and hiding it recorded the sheet once", 2, picture.records)
        } finally {
            scene.close()
            picture.close()
        }
    }

    /** The opaque, dark pixels of a frame — the words, without the desk or the paper. */
    private fun darkPixels(frame: org.jetbrains.skia.Image): Int {
        val png = frame.encodeToData()?.bytes ?: error("Skia produced no image")
        val image = ImageIO.read(ByteArrayInputStream(png))
        val pixels = IntArray(image.width * image.height)
        image.getRGB(0, 0, image.width, image.height, pixels, 0, image.width)
        return pixels.count { argb ->
            argb ushr 24 and 0xFF == 0xFF && ((argb shr 16 and 0xFF) + (argb shr 8 and 0xFF) + (argb and 0xFF)) / 3 < 160
        }
    }

    /**
     * The in-place field is the **page's own ink**, not a surface over it.
     *
     * It used to wear the window's floating glass, so typing opened a charcoal slab across a third of a
     * white sheet — the one material class the element does not belong to (what is being typed is page
     * content, like the strokes a draft draws). With no fill, the paper showing through a point inside the
     * box's width and away from its glyphs is the check that the slab is gone.
     */
    @Test
    fun `the field paints no slab over the page`() {
        val draft = TextBoxDraft(
            tabKey = "field.mobix",
            page = 0,
            pageW = 300.0,
            pageH = 200.0,
            x = 20.0,
            y = 20.0,
            size = 20.0,
            colour = 0xFF000000.toInt(),
            typing = TextFieldValue("Hi"),
        )
        val scene = ImageComposeScene(300, 200, Density(1f)) {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                TextBoxHost(
                    box = draft,
                    zoom = 1f,
                    density = 1f,
                    offsetX = 0f,
                    offsetY = 0f,
                    onChange = {},
                )
            }
        }
        try {
            val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            val image = ImageIO.read(ByteArrayInputStream(png))
            // Inside the box's third of the page (20…120 pt) and past the two glyphs, so this pixel is
            // either the field's fill or the paper.
            val inside = image.getRGB(100, 26)
            assertTrue("the box's fill is gone, not merely faint: ${Integer.toHexString(inside)}", isPaper(inside))
        } finally {
            scene.close()
        }
    }

    /** Opaque white, to within antialiasing's tolerance. */
    private fun isPaper(argb: Int): Boolean {
        if (argb ushr 24 and 0xFF != 0xFF) return false
        return (argb shr 16 and 0xFF) >= 250 && (argb shr 8 and 0xFF) >= 250 && (argb and 0xFF) >= 250
    }

    /**
     * The selected field's frame has the tablet's breathing room (8 dp padding), its handles sit on
     * the outer border, and the Move pill floats 8 dp clear of the frame. The PNG is kept under
     * `build/desktop-render/` so the balance can be looked at.
     */
    @Test
    fun `the open field pads its frame and lifts the move pill clear of the border`() {
        val previousLight = DesktopTheme.isLight
        DesktopTheme.use(false)
        val page = Page(
            width = 520.0,
            height = 220.0,
            background = Background.Solid(color = 0xFFFFFFFF.toInt(), style = "graph"),
            layers = emptyList(),
        )
        val boxX = 130.0
        val boxY = 105.0
        val text = "Casella di testo"
        val draft = TextBoxDraft(
            tabKey = "field.mobix",
            page = 0,
            pageW = page.width,
            pageH = page.height,
            x = boxX,
            y = boxY,
            size = 18.0,
            colour = 0xFF000000.toInt(),
            typing = TextFieldValue(text, TextRange(text.length)),
            widthPt = 260.0,
        )
        val scene = ImageComposeScene(520, 220, Density(1f)) {
            DesktopTheme.Apply {
                Box(Modifier.fillMaxSize()) {
                    PageView(page = page, scale = 1f)
                    TextBoxHost(
                        box = draft,
                        zoom = 1f,
                        density = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        onChange = {},
                    )
                }
            }
        }
        try {
            val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            val out = File("build/desktop-render/text-box-handles.png").apply { parentFile?.mkdirs() }
            out.writeBytes(png)
            val image = ImageIO.read(ByteArrayInputStream(png))
            val frameLeft = boxX.toInt() - 8
            val frameTop = boxY.toInt() - 8
            assertTrue(
                "the frame's left border is 8 dp outside the text point",
                anyAccent(image, frameLeft - 1, frameTop + 6, frameLeft + 2, frameTop + 10),
            )
            assertTrue(
                "the frame's top border is 8 dp above the text point",
                anyAccent(image, frameLeft + 80, frameTop - 1, frameLeft + 120, frameTop + 2),
            )
            // No floating Move pill is painted above the frame at rest or on hover; moving uses the 4-side border.
            assertFalse(
                "no floating Move pill is painted above the frame at rest",
                anyAccent(image, frameLeft + 110, frameTop - 22, frameLeft + 160, frameTop - 5),
            )
            // Hover the frame and verify no floating Move pill appears above it.
            scene.sendPointerEvent(
                androidx.compose.ui.input.pointer.PointerEventType.Enter,
                androidx.compose.ui.geometry.Offset(frameLeft + 40f, frameTop + 20f),
            )
            val hoveredPng = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            out.writeBytes(hoveredPng)
            val hoveredImage = ImageIO.read(ByteArrayInputStream(hoveredPng))
            assertFalse(
                "no floating Move pill appears above the frame on hover",
                anyAccent(hoveredImage, frameLeft + 110, frameTop - 21, frameLeft + 160, frameTop - 5),
            )
        } finally {
            scene.close()
            DesktopTheme.use(previousLight)
        }
    }

    @Test
    fun `dragging the top border strip of a text box moves it with MOVE cursor`() {
        val boxX = 80.0
        val boxY = 60.0
        var movedX = 0.0
        var movedY = 0.0
        val cursors = mutableListOf<Int?>()
        val draft = TextBoxDraft(
            tabKey = "move-border",
            page = 0,
            pageW = 500.0,
            pageH = 300.0,
            x = boxX,
            y = boxY,
            size = 16.0,
            colour = 0xFF000000.toInt(),
            widthPt = 200.0,
            typing = TextFieldValue("Hello world", TextRange(5)),
        )
        val scene = ImageComposeScene(520, 220, Density(1f)) {
            DesktopTheme.Apply {
                Box(Modifier.fillMaxSize()) {
                    TextBoxHost(
                        box = draft,
                        zoom = 1f,
                        density = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        onChange = {},
                        textUi = com.mobixournal.desktop.tools.TextBoxUi(
                            box = draft,
                            onMoveBy = { dx, dy -> movedX += dx; movedY += dy },
                        ),
                        onDragCursor = { cursors += it },
                    )
                }
            }
        }
        try {
            scene.render()
            // Top border strip sits at y = boxY - 8 (frameTop), offset -4 dp with height 10 dp -> centered around boxY - 7.
            val start = androidx.compose.ui.geometry.Offset((boxX + 100.0).toFloat(), (boxY - 7.0).toFloat())
            val mid = androidx.compose.ui.geometry.Offset(start.x + 25f, start.y + 15f)
            val end = androidx.compose.ui.geometry.Offset(start.x + 50f, start.y + 30f)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, start)
            scene.render()
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, mid)
            scene.render()
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, end)
            scene.render()
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, end)
            scene.render()
            assertTrue("dragging the top border should move horizontally (movedX=$movedX)", movedX > 20.0)
            assertTrue("dragging the top border should move vertically (movedY=$movedY)", movedY > 10.0)
            assertTrue("drag should request MOVE_CURSOR", java.awt.Cursor.MOVE_CURSOR in cursors)
            assertEquals("release should clear drag cursor", null, cursors.lastOrNull())
        } finally {
            scene.close()
        }
    }

    /** Any accent-blue pixel in the inclusive rectangle, on the white page. */
    private fun anyAccent(image: BufferedImage, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
        for (y in y0..y1) {
            for (x in x0..x1) {
                if (x !in 0 until image.width || y !in 0 until image.height) continue
                val argb = image.getRGB(x, y)
                val r = argb shr 16 and 0xFF
                val b = argb and 0xFF
                if (b > 140 && b > r + 25) return true
            }
        }
        return false
    }

    @Test
    fun `a text box doubles its pixels with the density, instead of quadrupling them`() {
        val single = inkHeight(1f)
        val double = inkHeight(2f)

        // 40 pt at density 1 is a cap-plus-descender height of roughly 30 px; the exact number is the
        // font's, so the assertion is the ratio.
        val ratio = double.toDouble() / single
        assertTrue(
            "the words are twice as tall at density 2 (were $single px then $double px, ×$ratio)",
            ratio in 1.7..2.3,
        )
    }

    @Test
    fun `the framed text box stays locked to page coordinates across zoom levels`() {
        val previousLight = DesktopTheme.isLight
        DesktopTheme.use(false)
        try {
            val boxX = 120.0
            val boxY = 80.0
            val boxW = 180.0
            val boxH = 80.0
            val padPt = 8.0
            val draft = TextBoxDraft(
                tabKey = "zoom-lock",
                page = 0,
                pageW = 800.0,
                pageH = 600.0,
                x = boxX,
                y = boxY,
                size = 16.0,
                colour = 0xFF000000.toInt(),
                widthPt = boxW,
                minHeightPt = boxH,
                typing = TextFieldValue("Hello zoom", TextRange(5)),
            )
            val cases = listOf(
                Triple(0.5f, 40f, 30f),
                Triple(1.0f, 25f, 18f),
                Triple(2.0f, -15f, -10f),
            )
            val measured = mutableListOf<DoubleArray>()
            for ((zoom, ox, oy) in cases) {
                val scene = ImageComposeScene(800, 500, Density(1f)) {
                    DesktopTheme.Apply {
                        Box(Modifier.fillMaxSize().background(Color.White)) {
                            TextBoxHost(box = draft, zoom = zoom, density = 1f, offsetX = ox, offsetY = oy, onChange = {})
                        }
                    }
                }
                val image = try {
                    val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
                    ImageIO.read(ByteArrayInputStream(png))
                } finally {
                    scene.close()
                }
                val expL = ((boxX - padPt) * zoom + ox).toInt()
                val expT = ((boxY - padPt) * zoom + oy).toInt()
                val expR = ((boxX + boxW + padPt) * zoom + ox).toInt()
                val expB = ((boxY + boxH + padPt) * zoom + oy).toInt()
                val scanX = expL + ((expR - expL) * 0.25).toInt()
                val scanY = expT + ((expB - expT) * 0.25).toInt()
                val topPx = firstAccentY(image, scanX, expT - 10, expT + 10)
                val botPx = lastAccentY(image, scanX, expB - 10, expB + 10)
                val leftPx = firstAccentX(image, scanY, expL - 10, expL + 10)
                val rightPx = lastAccentX(image, scanY, expR - 10, expR + 10)
                val lPt = (leftPx - ox) / zoom.toDouble()
                val tPt = (topPx - oy) / zoom.toDouble()
                val rPt = (rightPx + 1 - ox) / zoom.toDouble()
                val bPt = (botPx + 1 - oy) / zoom.toDouble()
                assertEquals("left edge at zoom=$zoom", boxX - padPt, lPt, 1.5)
                assertEquals("top edge at zoom=$zoom", boxY - padPt, tPt, 1.5)
                assertEquals("right edge at zoom=$zoom", boxX + boxW + padPt, rPt, 1.5)
                assertEquals("bottom edge at zoom=$zoom", boxY + boxH + padPt, bPt, 1.5)
                measured += doubleArrayOf(rPt - lPt, bPt - tPt)
            }
            for (i in 1 until measured.size) {
                assertEquals("page-space width stays constant across zoom", measured[0][0], measured[i][0], 2.0)
                assertEquals("page-space height stays constant across zoom", measured[0][1], measured[i][1], 2.0)
            }

            // A compact single-line box at zoom=0.5 must stay scaled in page points (<= 24 px), not 44 px.
            val compactDraft = draft.copy(size = 12.0, minHeightPt = null, typing = TextFieldValue("Hi"))
            val compactScene = ImageComposeScene(600, 300, Density(1f)) {
                DesktopTheme.Apply {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        TextBoxHost(box = compactDraft, zoom = 0.5f, density = 1f, offsetX = 40f, offsetY = 30f, onChange = {})
                    }
                }
            }
            val compactImg = try {
                val png = compactScene.render().encodeToData()?.bytes ?: error("Skia produced no image")
                ImageIO.read(ByteArrayInputStream(png))
            } finally {
                compactScene.close()
            }
            val cScanX = ((boxX + boxW * 0.25) * 0.5 + 40).toInt()
            val cTop = firstAccentY(compactImg, cScanX, 55, 80)
            val cBot = lastAccentY(compactImg, cScanX, 70, 130)
            val compactHeightPx = cBot - cTop + 1
            assertTrue("compact single-line box at zoom=0.5 should be <= 24 px tall, was $compactHeightPx", compactHeightPx <= 24)
        } finally {
            DesktopTheme.use(previousLight)
        }
    }

    private fun isAccent(argb: Int): Boolean {
        val r = argb shr 16 and 0xFF
        val b = argb and 0xFF
        return b > 140 && b > r + 25
    }

    private fun firstAccentY(image: BufferedImage, x: Int, y0: Int, y1: Int): Int {
        for (y in y0..y1) if (x in 0 until image.width && y in 0 until image.height && isAccent(image.getRGB(x, y))) return y
        error("no accent pixel on vertical scan x=$x y=$y0..$y1")
    }

    private fun lastAccentY(image: BufferedImage, x: Int, y0: Int, y1: Int): Int {
        for (y in y1 downTo y0) if (x in 0 until image.width && y in 0 until image.height && isAccent(image.getRGB(x, y))) return y
        error("no accent pixel on vertical scan x=$x y=$y0..$y1")
    }

    private fun firstAccentX(image: BufferedImage, y: Int, x0: Int, x1: Int): Int {
        for (x in x0..x1) if (x in 0 until image.width && y in 0 until image.height && isAccent(image.getRGB(x, y))) return x
        error("no accent pixel on horizontal scan y=$y x=$x0..$x1")
    }

    private fun lastAccentX(image: BufferedImage, y: Int, x0: Int, x1: Int): Int {
        for (x in x1 downTo x0) if (x in 0 until image.width && y in 0 until image.height && isAccent(image.getRGB(x, y))) return x
        error("no accent pixel on horizontal scan y=$y x=$x0..$x1")
    }
}
