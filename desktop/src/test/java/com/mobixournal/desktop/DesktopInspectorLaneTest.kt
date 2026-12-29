package com.mobixournal.desktop

import com.mobixournal.desktop.shell.confirmPlacement
import com.mobixournal.desktop.shell.placeOrAsk
import com.mobixournal.desktop.tools.selectTool
import com.mobixournal.desktop.tools.withItalic
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.sheet.LivingTarget
import com.mobixournal.desktop.sheet.SelectionAction
import com.mobixournal.desktop.sheet.attachedLivingEditor
import com.mobixournal.desktop.sheet.livingSummary
import com.mobixournal.desktop.sheet.number
import com.mobixournal.desktop.sheet.placeLivingElement
import com.mobixournal.desktop.sheet.plotWithEquation
import com.mobixournal.desktop.sheet.plotWithoutEquation
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool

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
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.Bounds
import com.mobixournal.render.ElementRef
import com.mobixournal.render.LivingPlacement
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.PageSelection
import com.mobixournal.render.rectRegion
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The inspector lane: **open only while there is something to edit** (a placement asking its values, or an
 * element opened with the pencil), never for a selection alone — the page keeps that width — and with a
 * header that says *which* element is being edited rather than only which family.
 *
 * The regression this file exists for is one of presence: a lane that stood open on an empty selection was
 * 300 dp of labels about nothing, and one that appeared for a selection was width the sheet lost on every
 * pick. Both are a pixel here, and so is a header that cannot tell two plots apart.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopInspectorLaneTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun notebook(): File = temp.newFile("lane.mobix").also { file ->
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
    }

    /**
     * A window on **its own** settings: this file clicks the lane's rows by pixel, and where the lane
     * stands depends on the strip placement, the sidebar and the inspector policy — a store shared with
     * another test (or with the installed window) would move the row out from under the click. The
     * first run's format question is marked answered for the same reason: its card takes the clicks.
     */
    private fun shell(): DesktopShellState =
        DesktopShellState(
            DesktopSettings(File(temp.root, "lane.properties")).also { it.documentFormatChosen = true },
        ).also { it.open(notebook()) }

    /**
     * The lane's own column, just inside its right edge: past the cards' 12 dp padding, so the pixel is the
     * lane's own glass and not a card's tone — and it is the page's own pixel when no lane is drawn.
     */
    private val lanePixelX = 992
    private val lanePixelY = 320

    @Test fun plotInspectorLayoutFixture() {
        val state = shell()
        try {
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(state.active!!, LivingSlot.PLOT, Bounds(100.0, 120.0, 340.0, 264.0))
            for (mode in listOf(com.mobixournal.desktop.settings.DesktopThemeMode.DARK,
                com.mobixournal.desktop.settings.DesktopThemeMode.LIGHT)) {
                state.prefs.appearance.chooseTheme(mode)
                val image = render(state)
                val file = File("build/desktop-render/inspector-plot-${mode.name.lowercase()}.png").also { it.parentFile.mkdirs() }
                ImageIO.write(image, "png", file)
                assertNearLane("the property dock is visible", image)
            }
        } finally { DesktopTheme.use(false); state.tabs.closeAll() }
    }

    /** The component's editor, filed beside the others: the group the user reads fields in. */
    @Test fun circuitInspectorLayoutFixture() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.CIRCUIT)
            state.placeOrAsk(tab, LivingSlot.CIRCUIT, Bounds(100.0, 120.0, 300.0, 220.0))
            state.runSelection(SelectionAction.EDIT)
            val image = render(state)
            val file = File("build/desktop-render/inspector-circuit.png").also { it.parentFile.mkdirs() }
            ImageIO.write(image, "png", file)
            assertNearLane("the component lane is visible", image)

            // The lane's own range, so both ends of the row shape are filed beside the default: at 320 dp
            // the row folds back to a name over its control, and at 520 dp no chip or swatch is clipped.
            for ((name, delta) in listOf("wide" to (-140).dp, "narrow" to 60.dp)) {
                state.prefs.inspectorSizing.reset()
                state.prefs.inspectorSizing.resize(delta)
                val at = File("build/desktop-render/inspector-circuit-$name.png").also { it.parentFile.mkdirs() }
                ImageIO.write(render(state), "png", at)
            }
        } finally { state.tabs.closeAll() }
    }

    /** The table's question, filed beside the plot's: its header and its Grid group are the same two bands. */
    @Test fun tableInspectorLayoutFixture() {
        val state = shell()
        try {
            state.selectTool(DesktopTool.TABLE)
            state.placeOrAsk(state.active!!, LivingSlot.TABLE, Bounds(100.0, 120.0, 340.0, 264.0))
            val image = render(state)
            val file = File("build/desktop-render/inspector-table.png").also { it.parentFile.mkdirs() }
            ImageIO.write(image, "png", file)
            assertNearLane("the table question's lane is visible", image)
        } finally { state.tabs.closeAll() }
    }

    @Test
    fun `the lane is closed until there is something to edit`() {
        val state = shell()
        try {
            assertNotLane("nothing selected: the page keeps the width", render(state))

            // A selection alone is the bar's business, not the lane's.
            val tab = state.tabs.active!!
            tab.selection = PageSelection(rectRegion(80.0, 90.0, 260.0, 240.0), emptySet())
            assertNotLane("a selection does not open a column of labels", render(state))
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `the lane opens while an element is edited, and closes with it`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(tab, LivingSlot.PLOT, Bounds(100.0, 120.0, 340.0, 264.0))
            assertNearLane("the question owns the lane", render(state))

            state.confirmPlacement()
            assertNotLane("the question answered, the lane goes", render(state))

            state.runSelection(SelectionAction.EDIT)
            assertNearLane("the pencil opens it again", render(state))

            state.closeLivingEditor()
            assertNotLane("and Done closes it", render(state))
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `the header names the element, not only its family`() {
        val plot: PlotElement = LivingPlacement.plot(
            bounds = Bounds(0.0, 0.0, 240.0, 160.0),
            colour = PenPalette.BLUE,
            strokeWidthPt = 1.5,
            formula = "sin(x)",
            xMin = -6.0,
            xMax = 6.0,
        )
        val summary = livingSummary(LivingTarget(LivingFamily.PLOT, ElementRef(0, 0), plot))
        assertTrue("the formula is in the summary: $summary", summary.contains("sin(x)"))
        assertTrue("and the range: $summary", summary.contains("-6") && summary.contains("6"))

        val table = LivingPlacement.table(Bounds(0.0, 0.0, 200.0, 120.0))
        val tableSummary = livingSummary(LivingTarget(LivingFamily.TABLE, ElementRef(0, 0), table))
        assertEquals(
            "a table's summary is its grid, and its header if it has one",
            "${table.colWidths.size} × ${table.rowHeights.size}" + if (table.headerRow) " · header" else "",
            tableSummary,
        )
    }

    @Test
    fun `the graph preview draws the equation before it is placed`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(tab, LivingSlot.PLOT, Bounds(60.0, 60.0, 360.0, 240.0))
            state.pendingPlacement!!.formulas[0] = "sin(x)"

            val image = render(state)
            var paper = 0
            var curve = 0
            for (x in 712 until 988) {
                for (y in 60 until 260) {
                    val rgb = image.getRGB(x, y) and 0xFFFFFF
                    if (rgb == 0xFFFFFF) paper++
                    if ((rgb and 255) > 130 && ((rgb shr 16) and 255) < 130) curve++
                }
            }
            assertTrue("the preview has no white plate in the lane ($paper px)", paper < 100)
            assertTrue("with a visible contrast-adapted curve ($curve px)", curve > 20)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `a plot carries every equation the card was given`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(tab, LivingSlot.PLOT, Bounds(60.0, 60.0, 360.0, 240.0))
            val pending = state.pendingPlacement!!
            assertEquals("a fresh graph starts on the tablet's own formula", 1, pending.formulas.size)

            pending.formulas[0] = "x^2"
            pending.addFormula()
            pending.formulas[1] = "2*x"
            pending.addFormula()
            pending.formulas[2] = "   "
            assertTrue("an unanswered row does not stop the graph", pending.ready)
            assertTrue(
                "and the preview has something to draw",
                pending.plotIn(com.mobixournal.render.PlotBox(0.0, 0.0, 320.0, 140.0), 1.0) != null,
            )

            state.confirmPlacement()
            val plot = elements(tab).filterIsInstance<PlotElement>().single()
            assertEquals(
                "both equations are in the placed graph, the blank one dropped",
                listOf("x^2", "2*x"),
                plot.curves.map { it.source },
            )
        } finally {
            state.tabs.closeAll()
        }
    }

    /**
     * A placement **keeps its slot in hand**, as on the tablet: the table it wrote is what stays selected, and
     * a press with the Table slot on that table selects it (`PlacementPick`), so the slot does not have to be
     * taken away to keep the next drag from placing another one.
     */
    @Test
    fun `a placement leaves the slot in hand and the element selected`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.TABLE)
            state.placeOrAsk(tab, LivingSlot.TABLE, Bounds(60.0, 60.0, 300.0, 220.0))
            state.confirmPlacement()

            assertEquals("the slot stays in hand", DesktopTool.TABLE, state.tools.current)
            assertTrue(
                "and what it placed is what stays selected",
                tab.selection?.refs?.singleOrNull() != null,
            )
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `the lane closes when the selection leaves the element being edited`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(tab, LivingSlot.PLOT, Bounds(60.0, 60.0, 360.0, 240.0))
            state.confirmPlacement()
            state.runSelection(SelectionAction.EDIT)
            assertTrue(
                "the pencil opens an editor on the element it names",
                attachedLivingEditor(tab, state.editingLiving) != null,
            )

            tab.selection = null
            assertNull(
                "a selection that no longer names it cannot keep an editor open",
                attachedLivingEditor(tab, state.editingLiving),
            )
            assertNotLane("so the column goes with it", render(state))
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `the editor adds and removes equations`() {
        val plot: PlotElement = LivingPlacement.plot(
            bounds = Bounds(0.0, 0.0, 240.0, 160.0),
            colour = PenPalette.BLUE,
            strokeWidthPt = 1.5,
            formula = "sin(x)",
        )
        val two = plotWithEquation(plot, PenPalette.BLUE)
        assertEquals(
            "Add equation appends the tablet's default row",
            listOf("sin(x)", LivingPlacement.DEFAULT_PLOT_FORMULA),
            two.curves.map { it.source },
        )
        assertEquals("in the colour the card gave it", PenPalette.BLUE, two.curves[1].color)
        assertEquals("at the plot's own width", 1.5, two.curves[1].strokeWidth, 1e-9)
        assertNull("and the one-curve analysis is dropped", two.summaryText)

        assertEquals(
            "a removal drops only its own row",
            listOf(LivingPlacement.DEFAULT_PLOT_FORMULA),
            plotWithoutEquation(two, 0).curves.map { it.source },
        )
        assertEquals("the last equation stays", 1, plotWithoutEquation(plot, 0).curves.size)
    }

    @Test
    fun `the editor previews the graph it is editing`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(tab, LivingSlot.PLOT, Bounds(60.0, 60.0, 360.0, 240.0))
            state.confirmPlacement()
            state.runSelection(SelectionAction.EDIT)

            val image = render(state)
            var paper = 0
            var curve = 0
            for (x in 712 until 988) {
                for (y in 60 until 260) {
                    val rgb = image.getRGB(x, y) and 0xFFFFFF
                    if (rgb == 0xFFFFFF) paper++
                    if ((rgb and 255) > 130 && ((rgb shr 16) and 255) < 130) curve++
                }
            }
            assertTrue("the editor preview has no white plate ($paper px)", paper < 100)
            assertTrue("with a visible contrast-adapted curve ($curve px)", curve > 20)
        } finally {
            state.tabs.closeAll()
        }
    }

    /**
     * Text boxes are formatted inline via `TextFormattingRibbon`, never in the inspector lane.
     * Editing a text box or typing in the in-place field keeps the canvas full-width while
     * `commitLiving` still persists font updates on the element.
     */
    @Test
    fun `a text box does not open the inspector lane`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            placeLivingElement(
                tab,
                TextElement("Sans Bold", 18.0, 120.0, 200.0, 0xFF112233.toInt(), "words", id = "txt_lane"),
            )
            assertNotLane("a selection alone opens no column", render(state))

            state.runSelection(SelectionAction.EDIT)
            assertNotLane("editing a text box keeps the inspector lane closed", render(state))

            state.textBox.begin(tab, 120.0, 200.0, 595.0, 842.0, state.ink) { _, _ -> }
            state.textBox.change(TextFieldValue("typing", TextRange(6)))
            assertNotLane("typing in the in-place field keeps the inspector lane closed", render(state))
            state.textBox.commit(tab) { _, _ -> }
        } finally {
            state.tabs.closeAll()
        }
    }

    /** One click at a window pixel: press and release, then a frame so the lane can rebuild. */
    private fun click(scene: ImageComposeScene, x: Int, y: Int) {
        val at = Offset(x.toFloat(), y.toFloat())
        scene.sendPointerEvent(
            eventType = PointerEventType.Press,
            pointers = listOf(ComposeScenePointer(PointerId(1), at, pressed = true, type = PointerType.Mouse, pressure = 1f)),
            buttons = PointerButtons(isPrimaryPressed = true),
            timeMillis = 1_000,
        )
        scene.sendPointerEvent(
            eventType = PointerEventType.Release,
            pointers = listOf(ComposeScenePointer(PointerId(1), at, pressed = false, type = PointerType.Mouse, pressure = 1f)),
            buttons = PointerButtons(),
            timeMillis = 1_032,
        )
        Snapshot.sendApplyNotifications()
        scene.render()
    }

    // --- rendering ------------------------------------------------------------------------------

    private fun render(state: DesktopShellState, expandPreview: Boolean = false): BufferedImage {
        val scene = ImageComposeScene(1000, 700, Density(1f)) {
            DesktopShell(state = state, onOpenPicker = {})
        }
        return try {
            Snapshot.sendApplyNotifications()
            if (expandPreview) { scene.render(); click(scene, 700, 133) }
            val png = requireNotNull(scene.render().encodeToData()) { "Skia produced no PNG" }.bytes
            ImageIO.read(ByteArrayInputStream(png))
        } finally {
            scene.close()
        }
    }

    /** A pixel of the lane: the settings surface's near-solid glass over the desk, within a rounding step. */
    private fun assertNearLane(message: String, image: BufferedImage) =
        assertTrue(message, nearLane(image.getRGB(lanePixelX, lanePixelY) and 0xFFFFFF))

    /** No lane: the column the lane would take is page or desk, not the lane's glass. */
    private fun assertNotLane(message: String, image: BufferedImage) =
        assertTrue(message, !nearLane(image.getRGB(lanePixelX, lanePixelY) and 0xFFFFFF))

    /**
     * The lane's fill composited over the desk: `DesktopTheme.sidebarBand` — the unified perimeter
     * material shared with the page sidebar, tab strip, and status bar.
     */
    private fun nearLane(actual: Int): Boolean {
        val fill = DesktopTheme.sidebarBand
        val desk = DesktopTheme.desk
        val alpha = fill.alpha
        fun over(foreground: Float, background: Float): Int =
            ((foreground * alpha + background * (1f - alpha)) * 255f).toInt()
        val expected = listOf(over(fill.red, desk.red), over(fill.green, desk.green), over(fill.blue, desk.blue))
        val got = listOf((actual shr 16) and 0xFF, (actual shr 8) and 0xFF, actual and 0xFF)
        return expected.indices.all { kotlin.math.abs(expected[it] - got[it]) <= 3 }
    }

    private fun elements(tab: DesktopTab): List<com.mobixournal.format.model.Element> =
        tab.document.page(tab.page).layers.flatMap { it.elements }

    private fun textBox(tab: DesktopTab): TextElement = elements(tab).filterIsInstance<TextElement>().single()

    @Test
    fun `living edit session coalesces multiple commits into one undo step and reverts cleanly`() {
        val state = shell()
        try {
            val tab = state.tabs.active!!
            state.selectTool(DesktopTool.PLOT)
            state.placeOrAsk(tab, LivingSlot.PLOT, Bounds(100.0, 120.0, 340.0, 264.0))
            state.confirmPlacement()
            val baseline = elements(tab).filterIsInstance<PlotElement>().single()

            state.runSelection(SelectionAction.EDIT)
            assertTrue("fresh session starts clean", !state.editingLivingDirty)

            // Drain any placement undo step so we measure exactly what this edit session records.
            val undoCountBefore = run {
                var count = 0
                while (tab.canUndo) { tab.undo(); count++ }
                repeat(count) { tab.redo() }
                count
            }
            assertTrue("placement recorded an undo step", undoCountBefore >= 1)

            state.commitLiving(baseline.copy(xMin = -5.0))
            state.commitLiving(baseline.copy(xMin = -3.0))
            state.commitLiving(baseline.copy(xMin = -2.0))
            assertTrue("session is dirty after commits", state.editingLivingDirty)

            // Revert restores baseline without adding an extra undo snapshot.
            state.revertLivingEditor()
            assertEquals("revert restores baseline element", baseline, elements(tab).filterIsInstance<PlotElement>().single())
            assertTrue("session is clean after revert", !state.editingLivingDirty)

            // Re-edit stays coalesced into the single session undo step.
            state.commitLiving(baseline.copy(xMin = -8.0))
            assertTrue("session is dirty after re-edit", state.editingLivingDirty)
            assertEquals(-8.0, elements(tab).filterIsInstance<PlotElement>().single().xMin, 0.001)

            // One single undo returns directly to the baseline element.
            tab.undo()
            assertEquals("single undo reverts entire edit session", baseline, elements(tab).filterIsInstance<PlotElement>().single())
        } finally {
            state.tabs.closeAll()
        }
    }
}
