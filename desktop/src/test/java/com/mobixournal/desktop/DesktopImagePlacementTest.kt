package com.mobixournal.desktop

import com.mobixournal.desktop.io.DesktopImagePlacement
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool

import com.mobixournal.format.model.ImageElement
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.mobixournal.render.ExifOrientation
import java.awt.Color
import java.io.ByteArrayInputStream
import org.jetbrains.skia.Image as SkiaImage

/**
 * Headless test for image placement arithmetic, file insertion, undo/redo, and selection hand-over.
 */
class DesktopImagePlacementTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun samplePng(width: Int = 100, height: Int = 50, colorArgb: Int = 0xFF0000FF.toInt()): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until width) {
            for (y in 0 until height) {
                img.setRGB(x, y, colorArgb)
            }
        }
        val baos = ByteArrayOutputStream()
        ImageIO.write(img, "png", baos)
        return baos.toByteArray()
    }

    private fun newTab(): Pair<DesktopShellState, DesktopTab> {
        val state = DesktopShellState()
        state.newDocument()
        val tab = requireNotNull(state.tabs.active) { "newDocument must open an active tab" }
        return state to tab
    }

    @Test
    fun calculateBoundsPreservesAspectRatioAndScalesWithinMaxLimits() {
        // Image aspect ratio: 800 / 400 = 2.0
        // Page dimensions: 500 x 400. 60% max limits: maxW = 300.0, maxH = 240.0
        // Target width constrained by maxW (300.0), so targetHeight = 150.0 (well within maxH)
        val bounds = DesktopImagePlacement.calculateBounds(
            imageWidthPx = 800.0,
            imageHeightPx = 400.0,
            pageWidthPt = 500.0,
            pageHeightPt = 400.0,
            centerX = 250.0,
            centerY = 200.0,
        )

        val w = bounds.right - bounds.left
        val h = bounds.bottom - bounds.top
        assertEquals(2.0, w / h, 0.001)
        assertEquals(300.0, w, 0.001)
        assertEquals(150.0, h, 0.001)
        assertEquals(100.0, bounds.left, 0.001)
        assertEquals(400.0, bounds.right, 0.001)
        assertEquals(125.0, bounds.top, 0.001)
        assertEquals(275.0, bounds.bottom, 0.001)
    }

    @Test
    fun calculateBoundsClampsWithinPageBoundaries() {
        // Placement center pushed against bottom-right corner
        val bounds = DesktopImagePlacement.calculateBounds(
            imageWidthPx = 100.0,
            imageHeightPx = 100.0,
            pageWidthPt = 200.0,
            pageHeightPt = 200.0,
            centerX = 195.0,
            centerY = 195.0,
        )

        assertTrue("Bounds must not exceed page width", bounds.right <= 200.0)
        assertTrue("Bounds must not exceed page height", bounds.bottom <= 200.0)
        assertTrue("Bounds left must be >= 0", bounds.left >= 0.0)
        assertTrue("Bounds top must be >= 0", bounds.top >= 0.0)
    }

    @Test
    fun insertBytesCreatesImageElementWithSingleUndoStepAndHandsToSelection() {
        val (state, tab) = newTab()
        assertFalse("Initial tab has no undo", tab.canUndo)
        assertEquals(0, tab.document.page(0).layers[0].elements.size)

        val png = samplePng(200, 100)
        val success = DesktopImagePlacement.insertBytes(state, tab, png)
        assertTrue("Image insertion must succeed", success)

        val elements = tab.document.page(0).layers[0].elements
        assertEquals(1, elements.size)
        val image = elements[0] as ImageElement
        assertTrue(png.contentEquals(image.data))

        // Tool handed over to Marquee selection
        assertEquals(DesktopTool.MARQUEE, state.tools.current)

        // Selection bounds match image and element reference is selected
        val sel = tab.selection
        assertNotNull("Tab must have an active selection", sel)
        assertEquals(1, sel!!.refs.size)

        // Exactly one undo step registered
        assertTrue("Tab has undo step", tab.canUndo)
        assertTrue("Undo restores clean page", tab.undo())
        assertEquals(0, tab.document.page(0).layers[0].elements.size)

        // Redo restores the element
        assertTrue(tab.canRedo)
        assertTrue(tab.redo())
        assertEquals(1, tab.document.page(0).layers[0].elements.size)
    }

    @Test
    fun insertBytesDownscalesLargePhotoToSharedCeiling() {
        val (state, tab) = newTab()
        assertTrue(DesktopImagePlacement.insertBytes(state, tab, samplePng(3000, 1500)))

        val image = tab.document.page(0).layers[0].elements.single() as ImageElement
        val decoded = SkiaImage.makeFromEncoded(image.data)
        try {
            assertEquals("longest edge is clamped to 2048", 2048, decoded.width)
            assertEquals("aspect ratio is preserved", 1024, decoded.height)
        } finally {
            decoded.close()
        }
    }

    private fun jpegWithOrientation(orientation: Int, width: Int = 4, height: Int = 2): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color.RED
        graphics.fillRect(0, 0, width / 2, height)
        graphics.color = Color.BLUE
        graphics.fillRect(width / 2, 0, width - width / 2, height)
        graphics.dispose()
        val jpegOut = ByteArrayOutputStream()
        assertTrue(ImageIO.write(image, "jpg", jpegOut))
        val tiff = ByteArray(26)
        tiff[0] = 'I'.code.toByte()
        tiff[1] = 'I'.code.toByte()
        tiff[2] = 42
        tiff[4] = 8
        tiff[8] = 1
        tiff[10] = 0x12
        tiff[11] = 0x01
        tiff[12] = 3
        tiff[14] = 1
        tiff[18] = orientation.toByte()
        val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val length = payload.size + 2
        val app1 = byteArrayOf(
            0xFF.toByte(), 0xE1.toByte(),
            (length shr 8).toByte(), length.toByte(),
        ) + payload
        val jpeg = jpegOut.toByteArray()
        return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size)
    }

    @Test
    fun insertBytesAppliesExifOrientationBeforeKeepingSmallPhoto() {
        val (state, tab) = newTab()
        val rotated = jpegWithOrientation(orientation = 6)
        assertEquals(ExifOrientation.ROTATE_90_CW, ExifOrientation.read(rotated))
        assertTrue(DesktopImagePlacement.insertBytes(state, tab, rotated))

        val image = tab.document.page(0).layers[0].elements.single() as ImageElement
        assertEquals("the stale EXIF tag is gone after re-encoding", ExifOrientation.NORMAL, ExifOrientation.read(image.data))
        val upright = ImageIO.read(ByteArrayInputStream(image.data))
        assertEquals("stored 4x2 rotates to upright 2x4", 2, upright.width)
        assertEquals(4, upright.height)
        val top = upright.getRGB(0, 0)
        val bottom = upright.getRGB(0, 3)
        assertTrue("top of the portrait photo comes from the stored left (red)", (top shr 16 and 0xFF) > 150 && (top and 0xFF) < 100)
        assertTrue("bottom comes from the stored right (blue)", (bottom and 0xFF) > 150 && (bottom shr 16 and 0xFF) < 100)
        assertEquals("placement box uses the upright portrait ratio", 0.5, (image.right - image.left) / (image.bottom - image.top), 0.01)
    }

    @Test
    fun insertBytesRevealsACentredImageThatWasOutsideTheScrolledViewport() {
        val (state, tab) = newTab()
        val page = tab.document.page(0)
        tab.fit = com.mobixournal.desktop.sheet.FitMode.NONE
        tab.viewWidth = 1000f
        tab.viewHeight = 700f
        tab.viewport = Viewport(zoom = 2f, offsetX = 0f, offsetY = 0f)

        assertTrue(
            DesktopImagePlacement.insertBytes(
                state,
                tab,
                samplePng(200, 100),
                targetCenter = page.width / 2.0 to page.height / 2.0,
            ),
        )

        val image = tab.document.page(0).layers[0].elements.single() as ImageElement
        val top = image.top.toFloat() * tab.viewport.zoom + tab.viewport.offsetY
        val bottom = image.bottom.toFloat() * tab.viewport.zoom + tab.viewport.offsetY
        assertTrue("the image is brought into view", top >= 0f && bottom <= tab.viewHeight)
        assertEquals("the image stays selected", 1, tab.selection?.refs?.size)
        assertEquals(DesktopTool.MARQUEE, state.tools.current)
    }

    @Test
    fun insertBytesInFitPageWithStaleZeroOffsetCentersOnVisibleSheet() {
        val (state, tab) = newTab()
        val page = tab.document.page(0)
        tab.fit = com.mobixournal.desktop.sheet.FitMode.PAGE
        tab.viewWidth = 1400f
        tab.viewHeight = 800f
        tab.chrome = com.mobixournal.desktop.sheet.ChromeInset(left = 32f, right = 32f, top = 16f)
        tab.viewport = Viewport(zoom = 1f, offsetX = 0f, offsetY = 0f)

        assertTrue(DesktopImagePlacement.insertBytes(state, tab, samplePng(200, 100)))
        val image = tab.document.page(0).layers[0].elements.single() as ImageElement
        assertEquals(page.width / 2.0, (image.left + image.right) / 2.0, 0.5)
        assertEquals(page.height / 2.0, (image.top + image.bottom) / 2.0, 0.5)
        assertEquals("already visible fitted sheet keeps its stored viewport", 0f, tab.viewport.offsetX, 0.01f)
    }

    @Test
    fun insertBytesOnTallPageUsesVisibleCenterAndFitsVisibleHeight() {
        val (state, tab) = newTab()
        tab.document.editPage(0) { it.copy(width = 850.0, height = 2834.0) }
        tab.fit = com.mobixournal.desktop.sheet.FitMode.NONE
        tab.viewWidth = 1000f
        tab.viewHeight = 600f
        tab.viewport = Viewport(zoom = 1f, offsetX = 0f, offsetY = -100f)

        assertTrue(DesktopImagePlacement.insertBytes(state, tab, samplePng(1200, 1200)))
        val image = tab.document.page(0).layers[0].elements.single() as ImageElement
        // Visible center Y = (300 - (-100)) / 1 = 400 pt (NOT 1417 pt page center).
        assertEquals(400.0, (image.top + image.bottom) / 2.0, 1.0)
        assertTrue("image height fits inside the visible viewport", (image.bottom - image.top) <= 600.0 * 0.75 + 0.5)
    }

    @Test
    fun insertFromFileReadsFileAndPlacesImage() {
        val (state, tab) = newTab()
        val imageFile = File(temp.root, "photo.png")
        val png = samplePng(60, 60)
        imageFile.writeBytes(png)

        val placed = DesktopImagePlacement.insertFromFile(state, tab, imageFile)
        assertTrue("Insertion from file must succeed", placed)

        val elements = tab.document.page(0).layers[0].elements
        assertEquals(1, elements.size)
        assertTrue(elements[0] is ImageElement)
    }
}
