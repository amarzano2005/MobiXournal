package com.mobixournal.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageInsertSourceTest {

    @Test
    fun `gallery is the default and the menu offers camera then gallery`() {
        assertEquals(ImageInsertSource.GALLERY, DEFAULT_IMAGE_INSERT_SOURCE)
        assertEquals(
            listOf(ImageInsertSource.CAMERA, ImageInsertSource.GALLERY),
            ImageInsertSource.entries.toList(),
        )
        assertEquals("Take photo", ImageInsertSource.CAMERA.label)
        assertEquals("Choose from gallery", ImageInsertSource.GALLERY.label)
    }

    @Test
    fun `only the camera source asks for the camera permission`() {
        assertTrue(ImageInsertSource.CAMERA.needsCameraPermission)
        assertFalse(ImageInsertSource.GALLERY.needsCameraPermission)
    }
}
