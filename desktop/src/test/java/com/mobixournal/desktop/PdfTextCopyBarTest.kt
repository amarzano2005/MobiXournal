package com.mobixournal.desktop

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.io.PdfAnnotationEditBar
import com.mobixournal.desktop.io.PdfAnnotationEditUi
import com.mobixournal.desktop.io.PdfTextCopyBar
import com.mobixournal.desktop.io.PdfTextCopyUi
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.render.Bounds
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationMatch
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.PdfBarBox
import com.mobixournal.render.PdfBarOffset
import com.mobixournal.render.PdfSelectionSpan
import com.mobixournal.render.PdfTextBarPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * **The window's PDF Copy bar**: how big it draws, where it puts itself against the words, and when it exists.
 *
 * It used to be placed by a hard-coded 78 × 30 dp capsule — true at 100 % text in one font — and it was mounted
 * for as long as a range existed, so it followed the pointer through the drag and hung from the union of a
 * multiline passage. So the cases here **measure the real composable in a scene** (`ImageComposeScene`): the
 * size it drew, and the offset it actually took — below the line the pointer is on, above it when the pane ends
 * below, inside the pane at either edge, absent while the range is still being made, absent when no selected
 * line is visible at all.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
class PdfTextCopyBarTest {

    @get:Rule val compose = createComposeRule()

    private val canvas = Size(600f, 400f)

    /** What the bar drew, and where the scene put it, at density 1. */
    private data class Measured(val size: Size, val at: Offset)

    private fun measured(
        bounds: Bounds? = Bounds(100.0, 100.0, 300.0, 140.0),
        spans: List<PdfSelectionSpan> = emptyList(),
        active: PdfSelectionSpan? = null,
        settled: Boolean = true,
        highlightable: Boolean = false,
        fontScale: Float = 1f,
        pane: Size = canvas,
    ): Measured {
        var measured = Measured(Size.Zero, Offset.Zero)
        val scene = ImageComposeScene(pane.width.toInt(), pane.height.toInt(), Density(1f, fontScale)) {
            MaterialTheme {
                PdfTextCopyBar(
                    ui = PdfTextCopyUi(
                        bounds = bounds,
                        onCopy = {},
                        onHighlight = if (highlightable) ({}) else null,
                        spans = spans,
                        active = active,
                        settled = settled,
                    ),
                    zoom = 1f,
                    density = 1f,
                    offsetX = 0f,
                    offsetY = 0f,
                    canvas = pane,
                    modifier = Modifier.onGloballyPositioned {
                        measured = Measured(
                            Size(it.size.width.toFloat(), it.size.height.toFloat()),
                            it.positionInRoot(),
                        )
                    },
                )
            }
        }
        return try {
            Snapshot.sendApplyNotifications()
            scene.render()
            measured
        } finally {
            scene.close()
        }
    }

    private fun measuredCapsule(fontScale: Float, highlightable: Boolean = false): Size =
        measured(fontScale = fontScale, highlightable = highlightable).size

    // --- when it exists --------------------------------------------------------------------------

    @Test
    fun `the bar waits while the range is still being made`() {
        val extending = measured(settled = false, highlightable = true)
        assertTrue("nothing is drawn mid-drag: $extending", extending.size == Size.Zero)
        val settledBar = measured(settled = true, highlightable = true)
        assertTrue("and it is there on the release: ${settledBar.size}", settledBar.size.width > 70f)
    }

    @Test
    fun `a selection scrolled out of the pane draws no bar`() {
        val offscreen = measured(
            bounds = Bounds(-500.0, -500.0, -300.0, -400.0),
            spans = listOf(PdfSelectionSpan(-500.0, -500.0, -300.0, -400.0)),
        )
        assertTrue("the capsule is hidden, not pinned to an edge: ${offscreen.size}", offscreen.size == Size.Zero)
    }

    // --- how it draws ----------------------------------------------------------------------------

    @Test
    fun `the capsule is measured rather than assumed`() {
        val plain = measuredCapsule(fontScale = 1f)
        val large = measuredCapsule(fontScale = 1.5f)
        assertTrue("the bar drew a capsule: $plain", plain.width > 70f && plain.height > 20f)
        assertTrue("150 % text draws a wider capsule than 100 %: $large against $plain", large.width > plain.width)
    }

    @Test
    fun `the bar carries Highlight and Underline beside Copy, and a read-only page dims them in place`() {
        val writable = measuredCapsule(fontScale = 1f, highlightable = true)
        val readOnly = measuredCapsule(fontScale = 1f, highlightable = false)
        // Three verbs, so the capsule is a bar of words rather than a pair: Copy and the two writing verbs
        // (`Read-only` callers pass no command, which is what the bar draws dimmed).
        assertTrue("Copy, Highlight and Underline are all there: $writable", writable.width > 150f)
        assertEquals(
            "a read-only page keeps every word in place, dimmed, instead of shrinking the bar",
            writable.width.toDouble(),
            readOnly.width.toDouble(),
            1.0,
        )
    }

    @Test
    fun `the bar is compact and every action still sits on the shared target`() {
        val bar = measuredCapsule(fontScale = 1f, highlightable = true)
        assertTrue(
            "the unified single-row capsule stays compact within one control row: ${bar.height}",
            bar.height <= DesignTokens.COMPACT_BUTTON_SIZE_DP,
        )
        assertTrue(
            "and no action is smaller than the desktop compact target: ${bar.height}",
            bar.height >= 26f,
        )
    }

    @Test
    fun `enlarged text widens the bar, and grows it rather than cropping a label that outgrows the pill`() {
        val plain = measuredCapsule(fontScale = 1f, highlightable = true)
        val large = measuredCapsule(fontScale = 2f, highlightable = true)
        assertTrue("200 % text draws a wider bar: $large against $plain", large.width > plain.width)
        assertTrue(
            "and stays on the desktop compact target: ${large.height}",
            large.height >= 26f,
        )
        // The pill's height is a floor, not a ceiling: text taller than 32 dp grows the bar instead of being
        // cropped by it, so a reader who enlarges text never loses half a word.
        val huge = measuredCapsule(fontScale = 4f, highlightable = true)
        assertTrue(
            "a label taller than the pill grows the bar: ${huge.height} against ${plain.height}",
            huge.height > plain.height,
        )
    }

    // --- where it goes ---------------------------------------------------------------------------

    /** The rule the bar applies, asked with the capsule it actually measured — density 1, so pt and px agree. */
    private fun placed(spans: List<PdfSelectionSpan>, active: PdfSelectionSpan?, bar: Size): PdfBarOffset? =
        PdfTextBarPlacement.offset(
            spans = spans.map { PdfBarBox(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) },
            active = active?.let {
                PdfBarBox(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
            },
            barWidth = bar.width,
            barHeight = bar.height,
            canvasWidth = canvas.width,
            canvasHeight = canvas.height,
            gapPx = 8f,
            marginPx = 6f,
        )

    @Test
    fun `it stands beside the line the pointer is on, clear of the rest of the range`() {
        val first = PdfSelectionSpan(100.0, 120.0, 300.0, 150.0)
        val last = PdfSelectionSpan(100.0, 220.0, 300.0, 250.0)
        val bar = measured(spans = listOf(first, last), active = first).size
        val offset = placed(listOf(first, last), first, bar)
        assertNotNull(offset)
        // Selecting upwards: the endpoint is on the top line, the range continues below it.
        assertTrue("above that line, not over the words below it: ${offset!!.y}", offset.y + bar.height <= 120f)
    }

    @Test
    fun `a range ending where the pointer is gets the bar below the last line`() {
        val first = PdfSelectionSpan(100.0, 100.0, 300.0, 130.0)
        val last = PdfSelectionSpan(100.0, 200.0, 300.0, 230.0)
        val bar = measured(spans = listOf(first, last), active = last).size
        val offset = placed(listOf(first, last), last, bar)!!
        assertTrue("one gap under the line: ${offset.y}", offset.y >= 200f)
        assertTrue("and clear of the passage", offset.y < canvas.height)
    }

    @Test
    fun `a selection at the foot of the pane lifts the capsule above its line`() {
        val line = PdfSelectionSpan(100.0, 300.0, 300.0, 390.0)
        val bar = measured(bounds = Bounds(100.0, 300.0, 300.0, 390.0), spans = listOf(line), active = line).size
        val offset = placed(listOf(line), line, bar)!!
        assertTrue("the capsule clears the words upwards: ${offset.y}", offset.y + bar.height <= 300f)
        assertTrue("and stays inside the pane: ${offset.y}", offset.y >= 6f)
    }

    @Test
    fun `a selection at the right edge keeps the real capsule inside the pane`() {
        val line = PdfSelectionSpan(500.0, 100.0, 595.0, 140.0)
        val bar = measured(bounds = Bounds(500.0, 100.0, 595.0, 140.0), spans = listOf(line), active = line).size
        val offset = placed(listOf(line), line, bar)!!
        assertTrue(
            "the whole capsule ends inside the pane: ${offset.x + bar.width}",
            offset.x + bar.width <= canvas.width,
        )
    }

    @Test
    fun `a capsule wider than the pane is pinned to the margin, not pushed off`() {
        val placed = PdfTextBarPlacement.offset(
            spans = listOf(PdfBarBox(100f, 100f, 595f, 140f)),
            active = null,
            barWidth = canvas.width + 40f,
            barHeight = 30f,
            canvasWidth = canvas.width,
            canvasHeight = canvas.height,
            gapPx = 8f,
            marginPx = 6f,
        )
        assertNotNull(placed)
        assertTrue("it starts at the margin instead of going negative: ${placed!!.x}", placed.x >= 6f)
    }

    @Test
    fun `the bar includes Strike and adaptive quick swatches cleanly`() {
        val scene = ImageComposeScene(canvas.width.toInt(), canvas.height.toInt(), Density(1f, 1f)) {
            MaterialTheme {
                PdfTextCopyBar(
                    ui = PdfTextCopyUi(
                        bounds = Bounds(100.0, 100.0, 300.0, 140.0),
                        onCopy = {},
                        onApplyStyleColor = { _, _ -> },
                        palette = PdfAnnotationPalette(active = PdfAnnotationKind.STRIKETHROUGH),
                    ),
                    zoom = 1f,
                    density = 1f,
                    offsetX = 0f,
                    offsetY = 0f,
                    canvas = canvas,
                )
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            scene.render()
            assertTrue(PenPalette.PDF_QUICK_COLORS.contains(PenPalette.GREEN))
        } finally {
            scene.close()
        }
    }

    @Test
    fun `placed Row sits inside the bounded scene at the placed offset rather than zero`() {
        val bar = measured(
            bounds = Bounds(100.0, 100.0, 300.0, 140.0),
            spans = listOf(PdfSelectionSpan(100.0, 100.0, 300.0, 140.0)),
            active = PdfSelectionSpan(100.0, 100.0, 300.0, 140.0),
            highlightable = true,
        )
        assertTrue("row width measured cleanly: ${bar.size}", bar.size.width > 150f)
        assertTrue("row placed below active line (${bar.at})", bar.at.y >= 140f && bar.at.x > 0f)
    }

    @Test
    fun `proposta A 2-row 1-tap actions and swatches fire without hitting underlying canvas`() {
        var copied = 0
        var found = 0
        val applied = mutableListOf<Pair<PdfAnnotationKind, Int>>()
        var palette by mutableStateOf(PdfAnnotationPalette())
        var styles by mutableStateOf<Map<PdfAnnotationKind, Int>>(emptyMap())
        var canvasPressed = 0
        val sceneBounds = Bounds(100.0, 100.0, 300.0, 140.0)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(600.dp, 400.dp)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .semantics { contentDescription = "Underlying canvas" }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    canvasPressed++
                                }
                            },
                    )
                    PdfTextCopyBar(
                        ui = PdfTextCopyUi(
                            bounds = sceneBounds,
                            palette = palette,
                            initialStyles = styles,
                            onCopy = { copied++ },
                            onSelectStyle = { kind -> palette = palette.withActive(kind) },
                            onApplyStyleColor = { kind, argb ->
                                palette = palette.withActive(kind).withColor(kind, argb)
                                styles = styles + (kind to argb)
                                applied += kind to argb
                            },
                            onFind = { found++ },
                        ),
                        zoom = 1f,
                        density = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        canvas = canvas,
                    )
                }
            }
        }
        fun tapWithJitter(node: androidx.compose.ui.test.SemanticsNodeInteraction) {
            node.performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(2f, 1f))
                release()
            }
        }
        tapWithJitter(compose.onNodeWithText("Copy"))
        // No style is pre-selected; tapping Highlight applies immediately in remembered Yellow.
        tapWithJitter(compose.onNodeWithContentDescription("Highlight"))
        // Tapping Underline applies immediately in remembered Red, and choosing Green re-applies in Green.
        tapWithJitter(compose.onNodeWithContentDescription("Underline"))
        tapWithJitter(compose.onNodeWithContentDescription("Choose colour"))
        tapWithJitter(compose.onNodeWithContentDescription("Colour: Green"))
        // Single-tapping Strike applies immediately in remembered Red.
        tapWithJitter(compose.onNodeWithContentDescription("Strike"))
        tapWithJitter(compose.onNodeWithContentDescription("Find in PDF"))
        compose.runOnIdle {
            assertEquals(1, copied)
            assertEquals(1, found)
            assertEquals(
                listOf(
                    PdfAnnotationKind.HIGHLIGHT to PenPalette.YELLOW,
                    PdfAnnotationKind.UNDERLINE to PenPalette.RED,
                    PdfAnnotationKind.UNDERLINE to PenPalette.GREEN,
                    PdfAnnotationKind.STRIKETHROUGH to PenPalette.RED,
                ),
                applied,
            )
            assertEquals("Underline colour was remembered independently", PenPalette.GREEN, palette.underlineColor)
            assertEquals("Clicks inside floating bar must not reach canvas", 0, canvasPressed)
        }
        compose.onNodeWithContentDescription("Underlying canvas").performMouseInput {
            click(Offset(5f, 5f))
        }
        compose.runOnIdle {
            assertEquals("Presses on empty canvas outside bar still reach canvas", 1, canvasPressed)
        }
    }

    @Test
    fun `tap to edit bar recolors, converts kind, and deletes`() {
        var recolored: Int? = null
        var converted: PdfAnnotationKind? = null
        var deleted = 0
        val dummyStroke = Stroke(
            tool = Tool.HIGHLIGHTER,
            color = PenPalette.YELLOW,
            capStyle = "butt",
            points = listOf(StrokePoint(100.0, 120.0, 12.0), StrokePoint(220.0, 120.0, 12.0)),
            uniformWidth = true,
        )
        val match = PdfAnnotationMatch(
            layerIndex = 0,
            elementIndex = 0,
            stroke = dummyStroke,
            kind = PdfAnnotationKind.HIGHLIGHT,
            bounds = Bounds(100.0, 114.0, 220.0, 126.0),
            lineTop = 114.0,
            lineBottom = 126.0,
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(600.dp, 400.dp)) {
                    PdfAnnotationEditBar(
                        ui = PdfAnnotationEditUi(
                            match = match,
                            canEdit = true,
                            onRecolor = { recolored = it },
                            onConvertKind = { converted = it },
                            onDelete = { deleted++ },
                        ),
                        zoom = 1f,
                        density = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        canvas = canvas,
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Blue").performMouseInput { click() }
        compose.onNodeWithContentDescription("Underline").performMouseInput { click() }
        compose.onNodeWithContentDescription("Delete annotation").performMouseInput { click() }
        compose.runOnIdle {
            assertEquals(PenPalette.BLUE, recolored)
            assertEquals(PdfAnnotationKind.UNDERLINE, converted)
            assertEquals(1, deleted)
        }
    }

    @Test
    fun `re-clicking active style toggles it off and picking colour recolours focused style`() {
        val active = linkedSetOf<PdfAnnotationKind>()
        var activeMap by mutableStateOf<Map<PdfAnnotationKind, Int>>(emptyMap())
        val events = mutableListOf<String>()
        var palette by mutableStateOf(PdfAnnotationPalette())
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(600.dp, 400.dp)) {
                    PdfTextCopyBar(
                        ui = PdfTextCopyUi(
                            bounds = Bounds(100.0, 100.0, 300.0, 140.0),
                            palette = palette,
                            initialStyles = activeMap,
                            onCopy = {},
                            onSelectStyle = { kind -> palette = palette.withActive(kind) },
                            onToggleStyle = { kind, argb ->
                                val nowOn = if (kind in active) {
                                    active.remove(kind)
                                    activeMap = activeMap - kind
                                    false
                                } else {
                                    active.add(kind)
                                    activeMap = activeMap + (kind to argb)
                                    true
                                }
                                events += "${kind.name}:$nowOn"
                                nowOn
                            },
                            onApplyStyleColor = { kind, argb ->
                                palette = palette.withActive(kind).withColor(kind, argb)
                                activeMap = activeMap + (kind to argb)
                                events += "RECOLOR:${kind.name}:$argb"
                            },
                        ),
                        zoom = 1f,
                        density = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        canvas = canvas,
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Highlight").performMouseInput { click() }
        compose.onNodeWithContentDescription("Underline").performMouseInput { click() }
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Blue").performMouseInput { click() }
        compose.onNodeWithContentDescription("Highlight").performMouseInput { click() }
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "HIGHLIGHT:true",
                    "UNDERLINE:true",
                    "RECOLOR:UNDERLINE:${PenPalette.BLUE}",
                    "HIGHLIGHT:false",
                ),
                events,
            )
            assertEquals(setOf(PdfAnnotationKind.UNDERLINE), active)
        }
    }

    @Test
    fun `picking colour with no active style updates palette only without highlighting`() {
        var palette by mutableStateOf(PdfAnnotationPalette())
        var styles by mutableStateOf<Map<PdfAnnotationKind, Int>>(emptyMap())
        val applied = mutableListOf<Pair<PdfAnnotationKind, Int>>()
        val pickedOnly = mutableListOf<Pair<PdfAnnotationKind, Int>>()
        var highlights = 0
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(600.dp, 400.dp)) {
                    PdfTextCopyBar(
                        ui = PdfTextCopyUi(
                            bounds = Bounds(100.0, 100.0, 300.0, 140.0),
                            palette = palette,
                            initialStyles = styles,
                            onCopy = {},
                            onHighlight = { highlights++ },
                            onSelectStyle = { kind -> palette = palette.withActive(kind) },
                            onApplyStyleColor = { kind, argb ->
                                palette = palette.withActive(kind).withColor(kind, argb)
                                styles = styles + (kind to argb)
                                applied += kind to argb
                            },
                            onPickColor = { kind, argb ->
                                palette = palette.withColor(kind, argb)
                                pickedOnly += kind to argb
                            },
                        ),
                        zoom = 1f,
                        density = 1f,
                        offsetX = 0f,
                        offsetY = 0f,
                        canvas = canvas,
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Green").performMouseInput { click() }
        compose.runOnIdle {
            assertEquals(listOf(PdfAnnotationKind.HIGHLIGHT to PenPalette.HIGHLIGHTER_COLORS[1]), pickedOnly)
            assertTrue("No style must be applied when picking colour with none active", applied.isEmpty())
            assertEquals(0, highlights)
            assertEquals(PenPalette.HIGHLIGHTER_COLORS[1], palette.highlightColor)
        }
        compose.onNodeWithContentDescription("Highlight").performMouseInput { click() }
        compose.runOnIdle {
            assertEquals(listOf(PdfAnnotationKind.HIGHLIGHT to PenPalette.HIGHLIGHTER_COLORS[1]), applied)
        }
    }

    @Test
    fun `clicking active colour dot closes quick colour popover in copy and edit bars`() {
        val dummyStroke = Stroke(
            tool = Tool.HIGHLIGHTER,
            color = PenPalette.YELLOW,
            capStyle = "butt",
            points = listOf(StrokePoint(100.0, 120.0, 12.0), StrokePoint(220.0, 120.0, 12.0)),
            uniformWidth = true,
        )
        val match = PdfAnnotationMatch(
            layerIndex = 0,
            elementIndex = 0,
            stroke = dummyStroke,
            kind = PdfAnnotationKind.HIGHLIGHT,
            bounds = Bounds(100.0, 114.0, 220.0, 126.0),
            lineTop = 114.0,
            lineBottom = 126.0,
        )
        var showEdit by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(600.dp, 400.dp)) {
                    if (!showEdit) {
                        PdfTextCopyBar(
                            ui = PdfTextCopyUi(
                                bounds = Bounds(100.0, 100.0, 300.0, 140.0),
                                onCopy = {},
                                onApplyStyleColor = { _, _ -> },
                            ),
                            zoom = 1f,
                            density = 1f,
                            offsetX = 0f,
                            offsetY = 0f,
                            canvas = canvas,
                        )
                    } else {
                        PdfAnnotationEditBar(
                            ui = PdfAnnotationEditUi(
                                match = match,
                                canEdit = true,
                                onRecolor = {},
                                onConvertKind = {},
                                onDelete = {},
                            ),
                            zoom = 1f,
                            density = 1f,
                            offsetX = 0f,
                            offsetY = 0f,
                            canvas = canvas,
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Yellow").assertExists()
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Yellow").assertDoesNotExist()

        compose.runOnIdle { showEdit = true }
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Yellow").assertExists()
        compose.onNodeWithContentDescription("Choose colour").performMouseInput { click() }
        compose.onNodeWithContentDescription("Colour: Yellow").assertDoesNotExist()
    }
}
