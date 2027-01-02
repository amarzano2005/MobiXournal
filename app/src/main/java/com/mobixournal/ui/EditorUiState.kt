package com.mobixournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.Placement

/** Default point size for a newly authored text box, and the slider bounds for editing it. */
const val TEXT_SIZE_PT = 12.0
const val TEXT_SIZE_MIN = 6f
const val TEXT_SIZE_MAX = 96f

/**
 * The styling a *new* text box starts from. An edit of an existing box seeds from the element
 * instead; confirming a brand-new box writes its choices back here so the next one matches.
 */
@Stable
class TextDefaults {
    /** Font family name for new text boxes (Arial, the de-facto cross-platform standard). */
    var family by mutableStateOf("Arial")
    /** Whether new text boxes are bold. */
    var bold by mutableStateOf(false)
    /** Whether new text boxes are italic. */
    var italic by mutableStateOf(false)
    /** Font size in points for new text boxes. */
    var size by mutableStateOf(TEXT_SIZE_PT)
    /** Font colour (opaque ARGB) for new text boxes. */
    var color by mutableStateOf(PEN_COLORS.first())
}

/** Active on-canvas eyedropper capture request. */
data class EyedropperSession(
    val onPicked: (Int) -> Unit,
    val onCancelled: () -> Unit = {},
)

/**
 * Everything [EditorScreen] remembers that isn't a mirror of a canvas (that's [PaneState]) and isn't
 * persisted (that's [AppSettings]): the live pen, which dialogs are open, and the pending authoring
 * placement.
 *
 * It exists so the screen's regions can be separate composables — each takes this one holder rather
 * than a dozen values and setters — and so the read of a single flag only recomposes the region that
 * reads it.
 */
@Stable
class EditorUiState(
    tool: EditorTool,
    color: Int,
    width: Float,
    highlighterColorInit: Int,
    highlighterWidthInit: Float,
    eraserWidthInit: Float = com.mobixournal.design.PenPalette.DEFAULT_ERASER_WIDTH,
) {
    /** The live pen: the rail's selected tool and the colour/width/style pushed onto the surface. */
    var tool by mutableStateOf(tool)
    /** Current pen colour (opaque ARGB). */
    var color by mutableStateOf(color)
    /** Current pen width in points. */
    var width by mutableStateOf(width)
    /** Current line style (plain/dashed/dash-dot/dotted). */
    var lineStyle by mutableStateOf(LineStyle.PLAIN)
    /** Starts the Image source picked in a slot menu; the screen host owns the pickers. */
    var onStartImageInsert: (ImageInsertSource) -> Unit = {}
    /** Highlighter colour (opaque ARGB) — independent from pen colour. */
    var highlighterColor by mutableStateOf(highlighterColorInit)
    /** Highlighter width in points — independent from pen width. */
    var highlighterWidth by mutableStateOf(highlighterWidthInit)
    /** Eraser diameter in points — shared across both eraser modes and independent from pen width. */
    var eraserWidth by mutableStateOf(eraserWidthInit)

    // Dialog / overlay visibility.
    /** Whether the Settings screen is showing. */
    var showSettings by mutableStateOf(false)
    /** Existing spline currently open in the anchored spline inspector, or null. */
    var editingSpline by mutableStateOf<com.mobixournal.format.model.SplineElement?>(null)
    /** Bumped each time a spline inspector session opens. */
    var splineInspectorSession by mutableStateOf(0)
        private set
    /** Whether the Save As dialog is showing. */
    var showSaveAs by mutableStateOf(false)
    /** Whether the hamburger's **Export As** card is showing — one question, three answers. */
    var exportAsOpen by mutableStateOf(false)

    /**
     * Whether the **Export PDF** card is showing — which pages the file should hold, asked before the system
     * asks where it goes. Raised by the header's PDF glyph and by the menu's row, which are one command.
     */
    var exportPdfOpen by mutableStateOf(false)
    /** Whether the Scalene triangle angles customization dialog is showing. */
    var showScaleneAnglesDialog by mutableStateOf(false)
    /** Whether the Scalene trapezoid angles customization dialog is showing. */
    var showTrapezoidAnglesDialog by mutableStateOf(false)
    /** Whether the quick Pen Parameters floating dialog is showing. */
    var showPenParametersDialog by mutableStateOf(false)
    var showPageSetupDialog by mutableStateOf(false)
    /** Active on-canvas live eyedropper session, or null when idle. */
    var eyedropper by mutableStateOf<EyedropperSession?>(null)
    /**
     * The **Plot** slot's reserved box while the graph dialog asks its questions (see `FunctionPlot`), or null.
     *
     * The press that reserved it ([Placement.bounds]) is what the answer lands in — the hand's own box, not a
     * second one invented by the card.
     */
    var plotPlacement by mutableStateOf<Placement?>(null)
    /** The existing [PlotElement] being edited in the graph dialog, or null when creating a new one. */
    var editingPlot by mutableStateOf<com.mobixournal.format.model.PlotElement?>(null)
    /**
     * Which **open** of the plot inspector this is — bumped by [openPlotInspector], never by an edit.
     *
     * The inspector's editing state and its position are keyed to this, not to the element: an
     * **Apply** replaces [editingPlot] with the edited copy, and keying anything visual to the
     * element made the panel throw away what was typed and jump back to its anchor mid-edit.
     */
    var plotInspectorSession by mutableStateOf(0)
        private set
    /** The existing [TableElement] cell being edited in place, or null when none is. */
    var editingTableCell by mutableStateOf<EditingTableCell?>(null)
    /**
     * Which **open** of the table inspector this is — bumped by [openTableInspector], never by a live edit.
     */
    var tableInspectorSession by mutableStateOf(0)
        private set
    /** The existing [CircuitElement] being edited in place, or null when none is. */
    var editingCircuit by mutableStateOf<com.mobixournal.format.model.CircuitElement?>(null)
    /**
     * Which **open** of the circuit inspector this is — bumped by [openCircuitInspector], never by an edit.
     */
    var circuitInspectorSession by mutableStateOf(0)
        private set
    /**
     * The existing [ParametricShapeElement] whose **Edit shape** panel is open, or null when none is.
     *
     * Only the readout flags live in that panel — the geometry is edited on the canvas, by dragging
     * the corner handles the selection draws.
     */
    var editingShape by mutableStateOf<com.mobixournal.format.model.ParametricShapeElement?>(null)
    /**
     * Which **open** of the shape inspector this is — bumped by [openShapeInspector], never by an edit.
     */
    var shapeInspectorSession by mutableStateOf(0)
        private set
    /** The existing [MathBlockElement] whose anchored formula inspector is open, or null when none is. */
    var editingMathBlock by mutableStateOf<com.mobixournal.format.model.MathBlockElement?>(null)
    /** Legacy `.xopp` `<teximage>` being edited in place without silent conversion. */
    var editingTexImage by mutableStateOf<com.mobixournal.format.model.TexImageElement?>(null)
    /** Session counter bumped on every open of the anchored math inspector. */
    var mathInspectorSession by mutableStateOf(0)
        private set
    /** True when the Tier 3 Expanded Formula Studio is open for the live formula. */
    var expandedMathStudio by mutableStateOf(false)
    /** Which pane owns the currently open living-element editor (plot/table/circuit/shape/math). */
    var livingEditorPaneIndex by mutableStateOf(0)
    /**
     * The page whose **bookmark editor** is open (0-based), or null when none is. Opening it for a
     * page that has no bookmark adds one; opening it for a bookmarked page edits or deletes that one.
     */
    var bookmarkPage by mutableStateOf<Int?>(null)

    /**
     * The **Manage pages** card's typed answer, or null while it is closed. A range is a question about
     * the page list rather than about one page, so it sits with the chrome that asked it.
     */
    var pageRange by mutableStateOf<com.mobixournal.render.PageManageRequest?>(null)

    /** Whether the lateral **page list** is showing, down the same edge the rail is docked on. */
    var pageListOpen by mutableStateOf(false)

    /** The navigator's selected view survives closing the lane. */
    internal var navigationTab by mutableStateOf(NavigationTab.PAGES)

    /**
     * The pages picked in that list (0-based indices) — what its move and delete commands act on.
     * Emptied when the list closes, so a stale pick cannot act on pages the user has forgotten about.
     */
    var pageSelection by mutableStateOf<Set<Int>>(emptySet())

    /** Full-page (immersive) view: a Hand-tool centre double-tap hides the top bar and side toolbar. */
    var fullPage by mutableStateOf(false)

    /**
     * Whether the live **pen diagnostics** panel is showing over the canvas: the raw stylus stream
     * (tool type, buttons, key codes, input devices) as the app receives it, for working out what a
     * particular pen actually sends. A debugging aid, not a preference — so it is deliberately not
     * persisted and starts off on every launch.
     */
    var penDiagnostics by mutableStateOf(false)

    /** Where the split bar sits, as the left pane's share of the width. Dragged, not persisted. */
    var splitFraction by mutableStateOf(0.5f)

    // An authoring tap is waiting on its inline editor / dialog: where the text / LaTeX element goes.
    /** Active inline text editing session, or null when none. */
    var inlineTextSession by mutableStateOf<InlineTextSession?>(null)
    /** Live Compose state for [inlineTextSession], consumed by [TextFloatingBar]. */
    internal var activeInlineTextState by mutableStateOf<InlineTextBoxState?>(null)
    private var nextInlineTextSessionId = 0L

    /** Open the on-canvas inline text editor for a new or existing [TextElement]. */
    fun openInlineText(
        pageIndex: Int,
        xPt: Double,
        yPt: Double,
        existing: com.mobixournal.format.model.TextElement?,
        openedFromSelect: Boolean,
        paneIndex: Int = 0,
    ) {
        nextInlineTextSessionId += 1L
        inlineTextSession = InlineTextSession(
            id = nextInlineTextSessionId,
            pageIndex = pageIndex,
            existing = existing,
            openedFromSelect = openedFromSelect,
            initialXPt = xPt,
            initialYPt = yPt,
            paneIndex = paneIndex,
        )
    }

    /** Pending LaTeX image placement, or null if none. */
    var texPlacement by mutableStateOf<Placement?>(null)

    /** Defaults for new text boxes; updated when a new box is confirmed. */
    val textDefaults = TextDefaults()

    /** One mirror of canvas state per pane; the chrome reads whichever pane has focus. */
    val panes = List(PANE_COUNT) { PaneState() }

    /**
     * **The tool the eraser switch gives back** — the last tool that was not an eraser.
     *
     * Remembered as the tool is left ([switchToolTo]), so it is the tool the user was holding no
     * matter how the eraser was reached: the barrel button, a finger gesture, a key, or the rail's own
     * eraser slot. Hard-coding the pen here was the bug behind "the eraser button always gives me the
     * pen instead of the highlighter I was using".
     */
    var toolBeforeEraser by mutableStateOf<EditorTool?>(null)
        private set

    /**
     * Switch to [target], or back to the tool that was live before if [tool] is already in [family].
     * Used by keyboard toggles and quick actions so both directions work across tool families.
     */
    fun toggleTool(target: EditorTool) =
        toggleFamilyTool(target, if (target in ERASER_TOOLS) ERASER_TOOLS else setOf(target))

    fun toggleFamilyTool(target: EditorTool, family: Set<EditorTool>, exactVariant: Boolean = false) {
        if (exactVariant && tool in family && tool != target) {
            tool = target
            return
        }
        if (tool in family) {
            tool = toolBeforeToggle?.takeIf { it !in family }
                ?: if (target in ERASER_TOOLS) toolBeforeEraser ?: EditorTool.PEN else EditorTool.PEN
            toolBeforeToggle = null
        } else {
            toolBeforeToggle = tool
            tool = target
        }
    }

    /**
     * What the **eraser switch** does next: the configured toggle eraser from any other tool, and
     * the tool that was live before from either eraser.
     */
    fun eraserSwitchTarget(settings: AppSettings): EditorTool =
        if (tool in ERASER_TOOLS) {
            toolBeforeEraser ?: EditorTool.PEN
        } else {
            if (settings.toggleEraserMode == com.mobixournal.render.EraserMode.WHOLE_STROKE) {
                EditorTool.ERASER_WHOLE
            } else {
                EditorTool.ERASER
            }
        }

    private var toolBeforeToggle: EditorTool? = null

    /**
     * Make [target] the live tool, carrying each tool's own colour and width across: the single
     * rule every tool switch follows — rail slot, radial palette, keyboard shortcut, barrel button.
     *
     * The outgoing tool's style goes into its own slot first and [target]'s is restored from the
     * result, so both halves read the same settings object and no path can leave the pen holding
     * the highlighter's or a figure's width (the bug behind "switch to the pen and it's fat too").
     * [previous] defaults to the tool currently live; pass it when the caller has already moved
     * [tool], which is what the toggle paths do.
     *
     * @return the settings to persist — the outgoing tool's style written back into its slot.
     */
    fun switchToolTo(target: EditorTool, settings: AppSettings, previous: EditorTool = tool): AppSettings {
        val saved = when (previous) {
            EditorTool.HIGHLIGHTER -> {
                // The live fields and the persisted ones move together: a highlighter colour picked
                // from the radial palette only reaches one of them, and this keeps both honest.
                highlighterColor = color
                highlighterWidth = width
                settings.copy(highlighterColor = color, highlighterWidth = width)
            }
            EditorTool.PEN -> settings.copy(lastColor = color, lastWidth = width).withColorUsed(color)
            else -> when {
                previous in ERASER_TOOLS -> {
                    eraserWidth = width
                    settings.copy(eraserWidth = width)
                }
                previous in SHAPE_TOOLS -> settings.copy(shapeWidth = width)
                else -> settings
            }
        }
        if (previous !in ERASER_TOOLS && target != previous) toolBeforeEraser = previous
        tool = target
        when {
            target == EditorTool.HIGHLIGHTER -> {
                color = highlighterColor
                width = highlighterWidth
            }
            target == EditorTool.PEN -> {
                color = saved.lastColor
                width = saved.lastWidth
            }
            target in ERASER_TOOLS -> {
                if (previous == EditorTool.HIGHLIGHTER) color = saved.lastColor
                width = eraserWidth
            }
            // Between figures the width stays in sync with the unified figure slot; arriving
            // from a non-figure adopts the figure slot's width. Leaving the highlighter restores
            // the pen's colour so highlighter ink never leaks onto a shape.
            target in SHAPE_TOOLS -> {
                if (previous == EditorTool.HIGHLIGHTER) color = saved.lastColor
                width = saved.shapeWidth
            }
            // Hand/select/insert don't ink: they keep the live pen's colour and width, which
            // is what they hand back when the pen is picked again. Leaving the highlighter restores
            // the pen's pair so highlighter ink/width never leaks to LaTeX/Text.
            else -> if (previous == EditorTool.HIGHLIGHTER || previous in ERASER_TOOLS) {
                color = saved.lastColor
                width = saved.lastWidth
            }
        }
        return saved
    }

    /** Open the anchored plot inspector on [plot] as a **fresh** session (new state, anchored anew). */
    fun openPlotInspector(plot: com.mobixournal.format.model.PlotElement, paneIndex: Int = 0) {
        livingEditorPaneIndex = paneIndex
        editingPlot = plot
        plotInspectorSession++
    }

    /** Open the anchored circuit inspector on [circuit] as a **fresh** session (new state, anchored anew). */
    fun openCircuitInspector(circuit: com.mobixournal.format.model.CircuitElement, paneIndex: Int = 0) {
        livingEditorPaneIndex = paneIndex
        editingCircuit = circuit
        circuitInspectorSession++
    }

    /** Open the anchored shape inspector on [shape] as a **fresh** session (new state, anchored anew). */
    fun openShapeInspector(shape: com.mobixournal.format.model.ParametricShapeElement, paneIndex: Int = 0) {
        livingEditorPaneIndex = paneIndex
        editingShape = shape
        shapeInspectorSession++
    }

    /** Open the anchored table inspector on [table] focused on ([row], [col]) as a **fresh** session. */
    fun openTableInspector(
        table: com.mobixournal.format.model.TableElement,
        row: Int = 0,
        col: Int = 0,
        paneIndex: Int = 0,
    ) {
        livingEditorPaneIndex = paneIndex
        editingTableCell = EditingTableCell(table, row, col)
        tableInspectorSession++
    }

    /** Open the anchored formula inspector for [block] as a fresh session. */
    fun openMathBlockEditor(block: com.mobixournal.format.model.MathBlockElement, paneIndex: Int = 0) {
        livingEditorPaneIndex = paneIndex
        editingTexImage = null
        expandedMathStudio = false
        editingMathBlock = block
        mathInspectorSession++
    }

    /** Open the anchored formula inspector for a legacy `.xopp` `<teximage>` as a fresh session. */
    fun openTexImageEditor(tex: com.mobixournal.format.model.TexImageElement, paneIndex: Int = 0) {
        livingEditorPaneIndex = paneIndex
        editingMathBlock = null
        expandedMathStudio = false
        editingTexImage = tex
        mathInspectorSession++
    }

    /** Open the anchored spline inspector on [spline] as a fresh session. */
    fun openSplineInspector(spline: com.mobixournal.format.model.SplineElement, paneIndex: Int = 0) {
        livingEditorPaneIndex = paneIndex
        editingSpline = spline
        splineInspectorSession++
    }

    /** Dismiss open living-element editors (for all panes when [paneIndex] is null, else only that pane). */
    fun dismissLivingEditors(paneIndex: Int? = null) {
        if (paneIndex != null && livingEditorPaneIndex != paneIndex) return
        editingPlot = null
        editingTableCell = null
        editingCircuit = null
        editingShape = null
        editingMathBlock = null
        editingTexImage = null
        expandedMathStudio = false
        editingSpline = null
    }

    /** True while [paneIndex] hosts any open living-element editor or inline text session. */
    fun isEditingLivingInPane(paneIndex: Int): Boolean =
        ((editingTableCell != null || editingPlot != null || editingCircuit != null ||
            editingShape != null || editingMathBlock != null || editingTexImage != null ||
            editingSpline != null) && livingEditorPaneIndex == paneIndex) ||
            inlineTextSession?.paneIndex == paneIndex

    /** The pane the toolbar and overlays drive. */
    fun pane(active: Int): PaneState = panes[active.coerceIn(panes.indices)]
}

/** Build the editor's state holder once, seeded from the persisted [settings]. */
@Composable
fun rememberEditorUiState(settings: AppSettings): EditorUiState = remember {
    val starting = EditorTool.PEN
    EditorUiState(
        tool = starting,
        color = settings.lastColor,
        width = settings.lastWidth,
        highlighterColorInit = settings.highlighterColor,
        highlighterWidthInit = settings.highlighterWidth,
        eraserWidthInit = settings.eraserWidth,
    )
}

/**
 * A [TableElement] with its live anchored inspector open (`TableEditorHost`), naming the table and
 * the cell the session starts focused on.
 */
data class EditingTableCell(
    val table: com.mobixournal.format.model.TableElement,
    val row: Int,
    val col: Int,
)
