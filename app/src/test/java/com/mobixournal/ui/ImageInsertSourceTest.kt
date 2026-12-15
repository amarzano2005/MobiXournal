package com.mobixournal.ui

import com.mobixournal.design.ChromeGlyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageInsertSourceTest {

    @Test
    fun `gallery is the default and the menu offers gallery then camera`() {
        assertEquals(ImageInsertSource.GALLERY, DEFAULT_IMAGE_INSERT_SOURCE)
        assertEquals(
            listOf(ImageInsertSource.GALLERY, ImageInsertSource.CAMERA),
            ImageInsertSource.entries.toList(),
        )
        assertEquals("Gallery", ImageInsertSource.GALLERY.label)
        assertEquals("Camera", ImageInsertSource.CAMERA.label)
        assertEquals(ChromeGlyph.GALLERY, ImageInsertSource.GALLERY.glyph)
        assertEquals(ChromeGlyph.CAMERA, ImageInsertSource.CAMERA.glyph)
    }

    @Test
    fun `only the camera source asks for the camera permission`() {
        assertTrue(ImageInsertSource.CAMERA.needsCameraPermission)
        assertFalse(ImageInsertSource.GALLERY.needsCameraPermission)
    }
}
