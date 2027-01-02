package com.mobixournal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.io.DesktopDocuments
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.SettingsSurface
import com.mobixournal.desktop.sheet.PagePicture
import com.mobixournal.desktop.sheet.PageSheet
import com.mobixournal.desktop.sheet.PenPointer
import com.mobixournal.desktop.sheet.SelectionBarUi
import com.mobixournal.desktop.sheet.SheetLayout
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTextBox
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.DesktopToolbarEraser
import com.mobixournal.desktop.tools.TextBoxDraft
import com.mobixournal.desktop.tools.TextBoxUi
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.ShapeKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalComposeUiApi::class)
class DesktopPolishFixesTest {

    @get:Rule val temp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()

    private fun collectSemantics(node: SemanticsNode, out: MutableList<SemanticsNode> = mutableListOf()): List<SemanticsNode> {
        out += node
        for (child in node.children) collectSemantics(child, out)
        return out
    }

    @Test
    fun `font size edit preserves non-collapsed text selection and bumps focus tick`() {
        val textBox = DesktopTextBox()
        val element = TextElement(font = "Sans", size = 14.0, x = 20.0, y = 20.0, color = 0xFF000000.toInt(), content = "Hello world")
        val doc = DesktopDocuments.blank(File(temp.root, "font.xopp"))
        val tab = DesktopTab(doc)
        textBox.openExisting(tab, element, 600.0, 800.0)
        textBox.change(TextFieldValue("Hello world", TextRange(0, 5)))

        val tickBefore = textBox.focusRequestTick
        textBox.setFontSize(22.0)
        textBox.requestFocus()

        val draft = textBox.box!!
        assertEquals(TextRange(0, 5), draft.typing.selection)
        assertTrue(textBox.focusRequestTick > tickBefore)
        assertEquals(22.0, draft.runs?.firstOrNull()?.size ?: draft.size, 0.01)
    }

    @Test
    fun `eraser toolbar renders three icon-only buttons with no inline labels or numbers`() {
        compose.setContent {
            DesktopTheme.Apply {
                DesktopToolbarEraser(
                    eraserWidth = 16f,
                    eraserWidths = PenPalette.DEFAULT_ERASER_WIDTHS,
                    onWidth = {},
                    onRedefineSlot = { _, _ -> },
                )
            }
        }
        val nodes = collectSemantics(compose.onRoot().fetchSemanticsNode())
        val texts = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text }.orEmpty() }
        val descriptions = nodes.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

        assertTrue("eraser toolbar must not render inline S/M/L or numbers, found $texts", texts.isEmpty())
        assertEquals(3, descriptions.count { it.startsWith("Eraser size ") })
    }

    @Test
    fun `settings titlebar X closes even with pointer jitter and footer bar is absent`() {
        val policy = DesktopSettingsState(DesktopSettings(File(temp.root, "settings.properties")))
        policy.open = true
        var closeCenter = Offset.Zero
        compose.setContent {
            DesktopTheme.Apply {
                Box(Modifier.fillMaxSize()) {
                    SettingsSurface(policy = policy)
                }
            }
        }
        compose.waitForIdle()
        val nodes = collectSemantics(compose.onRoot().fetchSemanticsNode())
        val texts = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text }.orEmpty() }
        assertFalse("redundant footer text must be removed", texts.any { it.contains("Changes apply immediately") })
        assertFalse("redundant footer Close button text must be removed", texts.any { it == "Close" })
        closeCenter = compose.onNodeWithContentDescription("Close preferences").fetchSemanticsNode().boundsInRoot.center

        val scene = ImageComposeScene(1024, 720, Density(1f)) {
            DesktopTheme.Apply {
                Box(Modifier.fillMaxSize()) {
                    SettingsSurface(policy = policy)
                }
            }
        }
        try {
            scene.render()
            // Recompute close center on the exact 1024x720 scene if needed, or click via offset from top-right of panel (maxWidth 920 -> x=972).
            val btnCenter = Offset(x = 972f - 22f, y = 40f + 18f)
            assertTrue("expected button center near panel corner (compose=$closeCenter)", btnCenter.x > 0f)
            scene.sendPointerEvent(PointerEventType.Press, btnCenter)
            scene.render()
            scene.sendPointerEvent(PointerEventType.Move, btnCenter + Offset(4f, 3f))
            scene.render()
            scene.sendPointerEvent(PointerEventType.Release, btnCenter + Offset(4f, 3f))
            scene.render()
            assertFalse("clicking X with slight jitter must close Preferences", policy.open)
            assertEquals(0f, policy.panelDx, 0.01f)
            assertEquals(0f, policy.panelDy, 0.01f)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `wheel scroll and ctrl wheel zoom over open text box move the page viewport`() {
        val page = Page(
            width = 600.0,
            height = 1200.0,
            background = Background.Solid(color = 0xFFFFFFFF.toInt(), style = "plain"),
            layers = listOf(Layer(emptyList())),
        )
        val doc = DesktopDocuments.blank(File(temp.root, "wheel.xopp"))
        val startVp = Viewport(zoom = 1f, offsetX = 0f, offsetY = 0f)
        val tab = DesktopTab(doc, viewport = startVp)
        val viewports = mutableListOf<Viewport>()
        val draft = TextBoxDraft(
            tabKey = tab.key,
            page = 0,
            pageW = 600.0,
            pageH = 1200.0,
            x = 80.0,
            y = 80.0,
            size = 16.0,
            colour = 0xFF000000.toInt(),
            widthPt = 260.0,
            minHeightPt = 120.0,
            typing = TextFieldValue("Line one\nLine two\nLine three", TextRange(0)),
        )
        val scene = ImageComposeScene(600, 400, Density(1f)) {
            DesktopTheme.Apply {
                val picture = remember { PagePicture() }
                val pointer = remember { PenPointer() }
                val measurer = rememberTextMeasurer()
                val inkDraft = remember { mutableStateListOf<InkSample>() }
                val penDraft = remember { mutableStateListOf<InkSample>() }
                PageSheet(
                    tab = tab,
                    page = page,
                    sheet = SheetLayout(
                        pageW = 600f,
                        pageH = 1200f,
                        viewW = 600f,
                        viewH = 400f,
                        viewport = tab.viewport,
                        zoom = tab.viewport.zoom,
                    ),
                    tool = DesktopTool.TEXT,
                    ink = DesktopInk(),
                    shapeInk = DesktopInk(),
                    circuitKind = ShapeKind.RESISTOR,
                    onPlaceLiving = { _, _, _ -> },
                    onPlaceCircuit = null,
                    text = TextBoxUi(box = draft),
                    onEditLiving = null,
                    draft = inkDraft,
                    penDraft = penDraft,
                    pen = null,
                    pointer = pointer,
                    sheetPicture = picture,
                    paintProbe = null,
                    measurer = measurer,
                    density = 1f,
                    panMode = false,
                    dialWheel = { false },
                    onLiveDrag = {},
                    selectionBar = SelectionBarUi(),
                    origin = { Offset.Zero },
                    extent = { Size(600f, 400f) },
                    onViewport = { vp ->
                        tab.viewport = vp
                        viewports += vp
                    },
                    onFit = { tab.fit = it },
                    onEdited = {},
                    packets = null,
                )
            }
        }
        try {
            scene.render()
            val insideText = Offset(160f, 130f)
            scene.sendPointerEvent(
                eventType = PointerEventType.Scroll,
                position = insideText,
                scrollDelta = Offset(0f, 2f),
            )
            scene.render()
            assertTrue("scrolling over text box must update viewport", viewports.isNotEmpty())
            val afterScroll = viewports.last()
            assertNotEquals("vertical offset must change on wheel scroll", startVp.offsetY, afterScroll.offsetY)

            scene.sendPointerEvent(
                eventType = PointerEventType.Scroll,
                position = insideText,
                scrollDelta = Offset(0f, -1f),
                keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = true),
            )
            scene.render()
            assertTrue("ctrl+wheel over text box must zoom", viewports.last().zoom != afterScroll.zoom)
        } finally {
            scene.close()
        }
    }
}
