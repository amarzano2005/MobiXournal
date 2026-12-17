package com.mobixournal.desktop
import com.mobixournal.desktop.tools.InspectorSizing
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class DesktopInspectorSizingTest {
    @Test fun resizingIsBoundedAndKeepsCanvasSpaceOnNarrowWindows() {
        val sizing = InspectorSizing()
        assertEquals(340.dp, sizing.width)
        sizing.resize((-1000).dp); assertEquals(480.dp, sizing.width)
        sizing.resize(1000.dp); assertEquals(300.dp, sizing.width)
        assertTrue(sizing.effective(400.dp) <= 220.dp)
        sizing.reset(); assertEquals(340.dp, sizing.width)
    }
    /**
     * A group's heading is a **sign, not a control**: the lane's chevron was the window's only fold, and it
     * promised a behaviour the Settings page, the Pages menu and the dialogs did not have. So a click on a
     * heading must change nothing, and its fields are visible from the first frame.
     */
    @Test fun groupHeadingIsAlwaysOpenAndKeepsItsControlsVisible() {
        val scene = androidx.compose.ui.ImageComposeScene(380, 180, androidx.compose.ui.unit.Density(1f)) {
            androidx.compose.foundation.layout.Column {
                com.mobixournal.desktop.tools.SectionCard("Domain") { androidx.compose.material3.Text("Visible field") }
            }
        }
        fun pixels(): IntArray {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            val image = scene.render().encodeToData()!!.bytes
            val bitmap = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(image))
            return bitmap.getRGB(0, 20, 380, 140, null, 0, 380)
        }
        fun click() {
            val at = androidx.compose.ui.geometry.Offset(80f, 30f)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at,
                buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at,
                buttons = androidx.compose.ui.input.pointer.PointerButtons())
        }
        try {
            val first = pixels()
            click()
            assertArrayEquals("a group heading answers nothing", first, pixels())
        } finally { scene.close() }
    }
    @Test fun focusedInspectorControlsOwnTheirNavigationKeysWithoutSwallowingOtherShortcuts() {
        val first = Any(); val second = Any()
        val keys = com.mobixournal.desktop.shell.WindowKeys
        val left = androidx.compose.ui.input.key.Key.DirectionLeft
        val space = androidx.compose.ui.input.key.Key.Spacebar
        val home = androidx.compose.ui.input.key.Key.Home
        try {
            keys.focusControl(first, true)
            assertFalse("a plain button leaves arrows to page navigation", keys.defersControlKey(left))
            assertTrue(keys.defersControlKey(space))
            assertFalse(keys.defersControlKey(androidx.compose.ui.input.key.Key.S))
            keys.focusNavigation(first, true)
            assertTrue("a navigation control keeps its arrows", keys.defersControlKey(left))
            keys.focusControl(second, true)
            keys.focusControl(first, false)
            assertTrue(keys.defersControlKey(home))
            assertFalse("a plain control takes no arrows", keys.defersControlKey(left))
        } finally {
            keys.focusControl(first, false); keys.focusControl(second, false)
        }
        assertFalse(keys.defersControlKey(left))
    }

    @Test fun aFocusedButtonLeavesLeftAndRightToTheShell() {
        val keys = com.mobixournal.desktop.shell.WindowKeys
        val button = Any()
        var pages = 0
        keys.onKey = { event ->
            if (event.key == androidx.compose.ui.input.key.Key.DirectionLeft ||
                event.key == androidx.compose.ui.input.key.Key.DirectionRight
            ) pages++
            true
        }
        try {
            keys.focusControl(button, true)
            keys.handle(androidx.compose.ui.input.key.KeyEvent(
                androidx.compose.ui.input.key.Key.DirectionRight,
                androidx.compose.ui.input.key.KeyEventType.KeyDown,
            ))
            keys.handle(androidx.compose.ui.input.key.KeyEvent(
                androidx.compose.ui.input.key.Key.DirectionLeft,
                androidx.compose.ui.input.key.KeyEventType.KeyDown,
            ))
            assertEquals("arrows survive a focused page button", 2, pages)
        } finally {
            keys.focusControl(button, false)
            keys.onKey = null
        }
    }

    /**
     * A field being typed in takes its keys: the window must not read `x` as the text tool.
     *
     * This is the lane's own bug: the shortcut table runs **before** the composition (`WindowKeys`), so a
     * letter typed into a cell was a tool's accelerator instead of text, and picking a tool drops the
     * selection — which closed the lane the value was being written into.
     */
    @Test fun aFocusedLaneFieldTakesItsKeysInsteadOfTheWindowShortcuts() {
        val keys = com.mobixournal.desktop.shell.WindowKeys
        val field = Any()
        var shellSaw = 0
        val press = androidx.compose.ui.input.key.KeyEvent(
            androidx.compose.ui.input.key.Key.X,
            androidx.compose.ui.input.key.KeyEventType.KeyDown,
        )
        keys.onKey = { shellSaw++; true }
        try {
            keys.focusField(field, true)
            assertFalse("the caret's field types the key", keys.handle(press))
            assertEquals("and the window's table never sees it", 0, shellSaw)

            keys.focusField(field, false)
            assertTrue("without a field the table is back", keys.handle(press))
            assertEquals(1, shellSaw)
        } finally {
            keys.focusField(field, false)
            keys.onKey = null
        }
    }
}
