package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PageCanvas
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.sheet.placeLivingElement
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.TextBoxUi

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TextElement
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The Text slot, end to end through a headless scene: a real press on the sheet opens a box **where the
 * press landed**, the field is painted over the page, the typing reaches the draft, and the commit writes
 * exactly one `TextElement` as one undo step.
 *
 * The placement arithmetic is [DesktopTextAuthoringTest]'s; what only a scene can prove is that Compose's
 * own dispatch reaches the canvas with the Text tool, that the field is on screen (the frame changes
 * without a character being typed), and that the same press does **not** start a stroke.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopTextSceneTest {

    @get:Rule
    val temp = TemporaryFolder()

    /** A view narrower than the page, so the sheet is not centred and pointer = page point. */
    private val viewW = 500
    private val viewH = 700

    private fun notebook(): File = temp.newFile("text-scene.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
    }

    private class Fixture(val state: DesktopShellState, val tab: DesktopTab, val scene: ImageComposeScene)

    private fun fixture(): Fixture {
        val state = DesktopShellState()
        val tab = state.tabs.open(DocumentLoader.load(notebook()))
        tab.fit = FitMode.NONE
        tab.viewport = Viewport(zoom = 1f)
        val scene = ImageComposeScene(viewW, viewH, Density(1f)) {
            PageCanvas(
                tab = tab,
                panMode = false,
                tool = DesktopTool.TEXT,
                ink = state.ink,
                text = TextBoxUi(
                    box = state.textBox.box,
                    onPress = { x, y, pageW, pageH ->
                        state.textBox.begin(tab, x, y, pageW, pageH, state.ink) { _, _ -> }
                    },
                    onChange = { typed -> state.textBox.change(typed) },
                ),
                onViewport = {},
                onFit = {},
            )
        }
        scene.render()
        Snapshot.sendApplyNotifications()
        return Fixture(state, tab, scene)
    }

    @Test
    fun `a press opens a box where it landed, drawn over the page`() {
        val fixture = fixture()
        try {
            val before = frame(fixture.scene)
            tap(fixture.scene, 150f, 200f)

            val box = fixture.state.textBox.box
            assertNotNull("the Text slot opens a box", box)
            assertEquals("the box's caret is the press point", 150.0, box!!.x, 1.0)
            assertEquals(200.0, box.y, 1.0)
            assertEquals("", box.text)
            assertEquals("nothing was written yet", emptyList<String>(), texts(fixture.tab))
            assertFalse("and nothing is in the history", fixture.tab.canUndo)
            // The field's own mark on an **empty** box is its caret, and a caret blinks: sampling one
            // frame can land on the dark half of the blink and compare two identical pictures. Four
            // samples half a second apart cover both halves, so this fails only when nothing is painted —
            // which is the claim, unchanged.
            assertTrue(
                "the field is painted over the sheet, or the press would be invisible",
                (0..3).any { step -> !frameAt(fixture.scene, 1_200L + step * 500L).contentEquals(before) },
            )

            // A drag on empty paper leaves no ink and closes the active empty box; a fresh tap opens there.
            val strokes = strokes(fixture.tab)
            drag(fixture.scene, 300f, 320f, 380f, 360f)
            assertEquals("a Text drag leaves no ink", strokes, strokes(fixture.tab))
            assertNull("clicking outside closes the open box", fixture.state.textBox.box)
            tap(fixture.scene, 300f, 320f)
            assertEquals("and the next tap opens at the new spot", 300.0, fixture.state.textBox.box!!.x, 1.0)
        } finally {
            fixture.scene.close()
            fixture.tab.document.close()
        }
    }

    @Test
    fun `typing then committing writes one element and one undo step`() {
        val fixture = fixture()
        try {
            tap(fixture.scene, 150f, 200f)
            type(fixture.state, "Hello page")
            val typed = frame(fixture.scene)

            fixture.state.textBox.commit(fixture.tab) { _, _ -> }

            val written = elements(fixture.tab).filterIsInstance<TextElement>().single()
            assertEquals("Hello page", written.content)
            assertEquals(150.0, written.x, 1.0)
            assertEquals("the ink's colour, as the strip is set", fixture.state.ink.colour, written.color)
            assertNull("the field closes on its commit", fixture.state.textBox.box)
            assertTrue("the commit is one undo step", fixture.tab.canUndo)
            assertNull("in Text mode, commit leaves no selection box over the text", fixture.tab.selection)
            assertNotEquals(
                "the page now paints the text",
                typed.toList(),
                frame(fixture.scene).toList(),
            )

            assertTrue(fixture.tab.undo())
            assertTrue("undo takes the whole box back", elements(fixture.tab).none { it is TextElement })
        } finally {
            fixture.scene.close()
            fixture.tab.document.close()
        }
    }

    @Test
    fun `a second press commits the first box and closes, and the next opens a new box`() {
        val fixture = fixture()
        try {
            tap(fixture.scene, 140f, 180f)
            type(fixture.state, "first")
            tap(fixture.scene, 320f, 420f)

            assertEquals("the first box was written", listOf("first"), texts(fixture.tab))
            assertNull("clicking empty paper closes the active box", fixture.state.textBox.box)
            assertTrue("and it is an undo step of its own", fixture.tab.canUndo)

            tap(fixture.scene, 320f, 420f)
            val second = fixture.state.textBox.box
            assertNotNull("the next press opens a new box", second)
            assertEquals(320.0, second!!.x, 1.0)
            assertEquals("", second.text)
        } finally {
            fixture.scene.close()
            fixture.tab.document.close()
        }
    }

    /**
     * The tablet's rule, through the same canvas a click goes through: words already on the page are
     * **edited**, not covered by a second box. This is the whole path a press to correct text takes —
     * Compose's dispatch, the padded hit test, the field opened on that element, one in-place write.
     */
    @Test
    fun `a press on words already on the page re-opens them, not a new box`() {
        val fixture = fixture()
        try {
            placeLivingElement(
                fixture.tab,
                TextElement("Sans Bold", 20.0, 120.0, 200.0, 0xFF000000.toInt(), "existing"),
            )
            val before = frame(fixture.scene)
            tap(fixture.scene, 140f, 208f)

            val box = fixture.state.textBox.box
            assertNotNull("the field opens on the words", box)
            assertEquals("with the box's own words in it", "existing", box!!.text)
            assertNotNull("retyping them rather than starting a new box", box.editing)
            assertEquals("the box's own face", "Sans Bold", box.font)
            assertEquals("and nothing on the page changed yet", listOf("existing"), texts(fixture.tab))
            assertNotEquals(
                "the field is painted over the sheet",
                before.toList(),
                frame(fixture.scene).toList(),
            )

            type(fixture.state, "corrected")
            fixture.state.textBox.commit(fixture.tab) { _, _ -> }
            assertEquals("one box, corrected where it stood", listOf("corrected"), texts(fixture.tab))
        } finally {
            fixture.scene.close()
            fixture.tab.document.close()
        }
    }

    /**
     * A press **inside** words opens the box with the caret where the click landed.
     *
     * This is the difference between "the words can be edited" and "the words can be edited naturally":
     * a box opened with the caret at the end made every correction in the middle of a line start with a
     * run of arrow keys. The index comes from the field's own layout, so the claim is the field's: a third
     * of the way into the line is a third of the way into its characters.
     */
    @Test
    fun `a press inside words puts the caret at that point`() {
        val fixture = fixture()
        try {
            placeLivingElement(
                fixture.tab,
                TextElement("Sans", 24.0, 60.0, 300.0, 0xFF000000.toInt(), "words here", id = "txt_caret"),
            )
            frame(fixture.scene)
            tap(fixture.scene, 60f + 24f, 300f + 12f)

            val box = fixture.state.textBox.box
            assertNotNull("the words are re-opened", box)
            assertEquals("the element under the press", "txt_caret", box!!.editing?.id)
            val caret = box.typing.selection
            assertEquals("one caret, not a range", caret.start, caret.end)
            assertTrue(
                "the caret is at the click, not at the end (index ${caret.start})",
                caret.start in 1 until "words here".length,
            )
            assertTrue(
                "and in the first half of the line, where the click was (index ${caret.start})",
                caret.start <= "words here".length / 2,
            )
        } finally {
            fixture.scene.close()
            fixture.tab.document.close()
        }
    }

    /**
     * The field lays the words out **the way the page will**, so nothing re-flows while it is being edited.
     *
     * A `.xopp` `<text>` carries no width: the painter breaks a box's lines on its own newlines and nothing
     * else. The field used to invent one — a third of the page — so a longer line wrapped while it was being
     * typed and snapped back to one line on the commit, and a caret placed from that wrapped layout pointed
     * at a letter the page does not draw there. One line here is far wider than a third of the page.
     */
    @Test
    fun `the field lays the words out as the page will`() {
        val fixture = fixture()
        try {
            placeLivingElement(
                fixture.tab,
                TextElement(
                    "Sans",
                    18.0,
                    20.0,
                    300.0,
                    0xFF000000.toInt(),
                    "a long line of words that runs past a third of the page",
                    id = "txt_nowrap",
                ),
            )
            frame(fixture.scene)
            tap(fixture.scene, 40f, 310f)
            assertNotNull("the box is open", fixture.state.textBox.box)

            // One line occupies y 300..324 at 18 pt; a wrapped second line would put ink in 330..352.
            val painted = ImageIO.read(ByteArrayInputStream(frame(fixture.scene)))
            var below = 0
            // Exclude the right 10 dp scrollbar track (x >= 490) when sampling wrapped text ink.
            for (y in 330 until 352) {
                for (x in 0 until 486) {
                    val rgb = painted.getRGB(x, y)
                    val r = (rgb shr 16) and 0xFF
                    val g = (rgb shr 8) and 0xFF
                    val b = rgb and 0xFF
                    if (r < 0x60 && g < 0x60 && b < 0x60) below++
                }
            }
            assertEquals("the field adds no line the page does not draw", 0, below)
        } finally {
            fixture.scene.close()
            fixture.tab.document.close()
        }
    }

    /** Type [text] into the open box, the way the field hands it over (caret at the end). */
    private fun type(state: DesktopShellState, text: String) =
        state.textBox.change(TextFieldValue(text, TextRange(text.length)))

    private fun elements(tab: DesktopTab) = tab.document.page(tab.page).layers.flatMap { it.elements }

    private fun texts(tab: DesktopTab): List<String> =
        elements(tab).filterIsInstance<TextElement>().map { it.content }

    private fun strokes(tab: DesktopTab): Int = elements(tab).count { it is Stroke }

    private fun frame(scene: ImageComposeScene): ByteArray {
        Snapshot.sendApplyNotifications()
        return requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
    }

    /** The same frame, drawn at [millis] on the scene's clock — how a blinking caret is sampled. */
    private fun frameAt(scene: ImageComposeScene, millis: Long): ByteArray {
        Snapshot.sendApplyNotifications()
        return requireNotNull(scene.render(millis * 1_000_000L).encodeToData()?.bytes) { "Skia produced no PNG" }
    }

    private fun drag(scene: ImageComposeScene, fromX: Float, fromY: Float, toX: Float, toY: Float) {
        mouse(scene, PointerEventType.Press, fromX, fromY, 2_000L)
        mouse(scene, PointerEventType.Move, (fromX + toX) / 2f, (fromY + toY) / 2f, 2_016L)
        mouse(scene, PointerEventType.Move, toX, toY, 2_032L)
        mouse(scene, PointerEventType.Release, toX, toY, 2_048L, pressed = false)
    }

    private fun tap(scene: ImageComposeScene, x: Float, y: Float) {
        mouse(scene, PointerEventType.Press, x, y, 1_000L)
        mouse(scene, PointerEventType.Release, x, y, 1_032L, pressed = false)
    }

    private fun mouse(
        scene: ImageComposeScene,
        type: PointerEventType,
        x: Float,
        y: Float,
        time: Long,
        pressed: Boolean = true,
    ) {
        scene.sendPointerEvent(
            eventType = type,
            pointers = listOf(
                ComposeScenePointer(
                    id = PointerId(1),
                    position = Offset(x, y),
                    pressed = pressed,
                    type = PointerType.Mouse,
                    pressure = 1f,
                ),
            ),
            buttons = if (pressed) PointerButtons(isPrimaryPressed = true) else PointerButtons(),
            timeMillis = time,
        )
        Snapshot.sendApplyNotifications()
        scene.render()
    }
}
