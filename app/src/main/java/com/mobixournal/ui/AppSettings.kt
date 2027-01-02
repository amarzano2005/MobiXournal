package com.mobixournal.ui

import android.content.Context
import android.content.SharedPreferences
import com.mobixournal.design.PenPalette
import com.mobixournal.settings.SharedSettings
import com.mobixournal.design.ShortcutKeys
import com.mobixournal.render.BarrelAction
import com.mobixournal.render.EraserMode; import com.mobixournal.render.QuickAction
import com.mobixournal.render.GuideKind
import com.mobixournal.render.guideKind
import com.mobixournal.render.Momentum
import com.mobixournal.render.MomentumCurve
import com.mobixournal.render.PageStacker
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.PanSensitivity
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.StrokePrecision
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind

/**
 * Which **vertical** edge of the editor the tool rail is docked to — a handedness choice, not a
 * placement menu.
 *
 * [LEFT] is where a right hand writes with the tools under the free left hand; [RIGHT] is the mirror.
 * The rail docks to a vertical edge only (see `docs/chrome.md`): a toolbar along the bottom is what the
 * Compact **layout** means, and the header owns the top band, so there is nothing else to choose. The
 * `TOP` / `BOTTOM` centre dockings that used to live here were retired on 2026-10-13; a saved pref or a
 * backup carrying one of those names degrades to [LEFT] in the readers (`AppSettings.load` through
 * [enumOr], `AppSettingsBackup.fromNode` explicitly) rather than leaving a rail the app cannot place.
 */
enum class ToolbarPosition(val label: String) {
    /** Rail down the **left** edge, buttons in a vertical column: the edge a **right** hand writes from. */
    LEFT("Left"),
    /** Rail down the **right** edge, buttons in a vertical column: the edge a **left** hand writes from. */
    RIGHT("Right"),
}

/**
 * Which Material 3 colour scheme the app's chrome uses.
 *
 * SYSTEM defers to the device's light/dark setting; LIGHT and DARK force a specific scheme. The theme
 * is applied to the whole app via [XoppTheme][com.mobixournal.ui.theme.XoppTheme].
 */
/** The three theme answers — `mobix-core`'s enum, so both shells pick from the same list. */
typealias ThemeMode = com.mobixournal.design.ThemeMode

/**
 * The app's user-adjustable preferences (the Settings screen edits these; [SettingsStore] persists
 * them). Kept small and serialisable to `SharedPreferences` — these are input-layer behaviours only
 * and never touch the `.xopp` format.
 *
 * @property fingerDraws When false, fingers only pan/zoom — never draw (palm-safe for stylus users).
 *   Off by default, so a first launch never lets a resting hand ink the page.
 * @property barrelAction What the stylus primary barrel-button does while held.
 * @property barrelDoubleAction What a rapid double-click of that button does (recognised only with the tip off the glass).
 * @property showHover Show a preview ring where a hovering stylus will land.
 * @property pressureEnabled Whether the pen's width follows pressure at all — desktop Xournal++'s "Pressure sensitivity". Off draws every stroke at the size setting, so a pen stroke and a shape match.
 * @property pressureMultiplier Scales the raw pressure before the minimum floor — desktop Xournal++'s "pressure multiplier".
 * @property minimumPressure The floor under the filtered pressure — desktop Xournal++'s "minimum pressure".
 * @property strokePrecision How much digitiser detail a freehand stroke keeps (fidelity vs. file size).
 * @property recognizeShapes Snap a finished freehand stroke to the primitive it resembles — line, triangle, rectangle or circle, classified by desktop Xournal++'s own recognizer. On by default.
 * @property snapToGrid Pull shape-tool endpoints onto the page background's ruling (grid/lined sheets only).
 * @property snapRotation Pull a selection's rotate handle onto 15-degree increments.
 * @property guideKind Which on-canvas drawing guide (setsquare/compass) is laid on the page, restored on launch.
 * @property penWidths The three user-configurable pen-tip widths (pt) behind the S/M/L size slots, in slot order.
 * @property customColor The user-defined colour (opaque ARGB) behind the palette's editable custom slot,
 *   or null while it is empty — the factory state; an empty slot is an outlined placeholder, its editor
 *   opens on [DEFAULT_CUSTOM_COLOR], and a confirmed colour makes the slot one-tap pickable again.
 * @property defaultTool Which tool is active when a document first opens.
 * @property momentum How far a released pan keeps gliding — the momentum-strength factor (0 = off, 1 = normal).
 * @property momentumCurve The velocity→coast response shape for momentum (linear … exponential).
 * @property panSensitivity How far the document moves per unit of pan travel (0 = frozen, 1 = one-to-one, >1 = faster).
 * @property twoFingerTapAction What a still two-finger tap on the canvas runs — undo by default.
 * @property threeFingerTapAction What a still three-finger tap runs — redo by default.
 * @property toolbarPosition Which vertical edge of the editor the tool rail is docked to.
 * @property penColors The pen palette every colour picker draws from, in display order — seeded with
 *   [PEN_COLORS] (desktop Xournal++) and editable under **Settings → Colors**.
 * @property highlighterColors The highlighter palette, seeded with [HIGHLIGHTER_COLORS] and editable
 *   under **Settings → Colors**.
 * @property penFavorites The three pen colours behind the three dots of the rail's **Colour & size**
 *   slot, in slot order, editable under **Settings → Colors**. Always exactly [FAVORITE_COUNT] opaque,
 *   distinct colours: a short or corrupt pref is padded from [DEFAULT_PEN_FAVORITES] rather than
 *   leaving the slot half-empty.
 * @property highlighterFavorites The three highlighter colours behind the same three dots. Only one
 *   set is ever on screen — the dots show whichever belongs to the tool in play (see
 *   [favoriteToolFor]), so the rail never stacks two ternas.
 * @property lastColor The pen colour in use when the app last ran, restored on the next launch.
 *   The palette itself is [penColors]; the factory default is [PEN_COLORS], desktop Xournal++'s black.
 * @property lastWidth The pen width (pt) in use when the app last ran, restored on the next launch.
 * @property shapeWidth The width (pt) the line/shape tools draw at, restored on the next launch and kept separate from the pen's own width.
 * @property defaultShapeSlot Which pen-width slot the figure tools start at — the "default figure size". Figures draw at the set width with no pressure, so with pen pressure on a figure reads thicker than a light pen stroke; a smaller slot here closes that gap.
 * @property shapeOrder The Shapes submenu's members in display order, by [EditorTool.name]. Empty means the factory order.
 * @property shapeHidden The [EditorTool.name]s hidden from the Shapes submenu. Empty means all are shown.
 * @property toolGroupSelections Which tool each grouped rail slot currently stands for, keyed by [ToolGroup.id]. Missing entries fall back to the group's first tool.
 * @property railOrder The rail's button positions in display order, by [RailItem.id]. Empty means the factory order.
 * @property railHidden The [RailItem.id]s the user has hidden from the rail. Empty means everything is shown.
 * @property audioFolderUri The persisted `OpenDocumentTree` URI of the folder audio sidecars are kept in (empty = none nominated).
 * @property themeMode Light, dark, or follow the system — applied to the whole app's Material 3 scheme.
 * @property dynamicColor Whether to use Android 12+ dynamic colours from the wallpaper (Material You); it keeps its default, as Appearance asks for the mode only.
 * @property toolShortcutKeys Per-tool keyboard shortcut, keyed by [EditorTool]; empty/absent means disabled.
 * @property colorShortcutKeys Per-colour keyboard shortcut, keyed by the ARGB value of the swatch; empty/absent means disabled.
 * @property presets The user's saved tool snapshots, in display order.
 * @property textImportLimitMb Largest plain-text file (MiB) that may be typeset into a background PDF.
 * @property pdfCacheLimitMb How much (MiB) the generated/background PDF cache may keep.
 */
data class AppSettings(
    /** Default page width in points for new documents. */
    val defaultPageWidthPt: Double = DEFAULT_PAGE_WIDTH_PT,
    /** Default page height in points for new documents. */
    val defaultPageHeightPt: Double = DEFAULT_PAGE_HEIGHT_PT,
    /** The quick size step, in millimetres ([PageSizeStep]): 100 mm out of the box, settable 1–300 mm. */
    val pageSizeStepMm: Double = PageSizeStep.DEFAULT_MM,
    /** The unit the page format — and so the quick size — is read in ([PageFormatPrefs]). */
    val pageSizeUnit: PageSizeUnit = PageSizeUnit.MM, val defaultPageStyle: String = DEFAULT_PAGE_STYLE, val defaultPageRulingMm: Double = DEFAULT_PAGE_RULING_MM, val defaultPageColor: Int = DEFAULT_PAGE_COLOR,
    val newDocumentFormat: NewDocumentFormat = NewDocumentFormat.MOBIX,
    val embedPdfBackgrounds: Boolean = SharedSettings.bool("documents.embedPdf"),
    val autoSave: Boolean = SharedSettings.bool("documents.autoSave"),
    /** When false, fingers only pan/zoom — never draw (palm-safe for stylus users). */
    val fingerDraws: Boolean = false,
    /** Hide Android's system navigation bar (and tablet taskbar) while the editor is open. */
    val hideNavigationBar: Boolean = false,
    /** Keep the screen awake while the editor is open (`View.keepScreenOn`). */
    val keepScreenOn: Boolean = false,
    val barrelAction: BarrelAction = BarrelAction.ERASE,
    val barrelEraserMode: EraserMode = EraserMode.WHOLE_STROKE, val barrelDoubleAction: QuickAction = QuickAction.UNDO,
    /** Show a preview ring where a hovering stylus will land. */
    val showHover: Boolean = true,
    /**
     * Whether the pen's width follows pressure at all — desktop Xournal++'s "Pressure sensitivity".
     * Switched off, every stroke is drawn at the size setting, so a pen stroke and a shape come out
     * the same thickness; on restores the taper.
     */
    val pressureEnabled: Boolean = SharedSettings.bool("pressure.enabled"),
    /** Scales the raw pressure before the minimum floor — Xournal++'s "pressure multiplier": raise it if you
     * write lightly; 1 leaves it as the digitiser reports it, and above 1 a stroke can exceed its nominal width. */
    val pressureMultiplier: Float = SharedSettings.number("pressure.multiplier").toFloat(),
    /**
     * The floor under the filtered pressure — desktop Xournal++'s "minimum pressure". A zero-pressure
     * sample still leaves a light line at this fraction of the pen's width. Desktop's default is 0.05.
     */
    val minimumPressure: Float = SharedSettings.number("pressure.minimum").toFloat(),
    /** How much digitiser detail a freehand stroke keeps (fidelity vs. file size). */
    val strokePrecision: StrokePrecision = StrokePrecision.valueOf(SharedSettings.text("stroke.precision")),
    val recognizeShapes: Boolean = SharedSettings.bool("figure.recognizeShapes"),
    val recognizeOnHold: Boolean = SharedSettings.bool("figure.recognizeOnHold"),
    val shapeRecognitionSensitivity: Float = 1f,
    val shapeCalibration: String = "",
    /** Whether newly inserted figures start with proportion lock enabled (closed padlock). */
    val defaultFigureAspectLock: Boolean = SharedSettings.bool("figure.defaultAspectLock"),
    /** Pull shape-tool endpoints onto the page background's ruling (grid/lined sheets only). */
    val snapToGrid: Boolean = false,
    /** Pull a selection's rotate handle onto 15-degree increments. */
    val snapRotation: Boolean = false,
    /** Which on-canvas drawing guide (setsquare/compass) is laid on the page, restored on launch. */
    val guideKind: GuideKind = GuideKind.NONE,
    /**
     * The **pose** of a placed instrument (its anchor, aim and size), so a setsquare or compass comes
     * back where the user left it rather than freshly centred. Null for [GuideKind.NONE], for the
     * invisible rules (whose anchor is re-derived from the page), and until a pose has been set; it is
     * cleared whenever the guide kind changes, so a pose can never outlive the instrument it belongs to.
     */
    val guidePose: GuidePose? = null,
    /** The three user-configurable pen-tip widths (pt) behind the S/M/L size slots, in slot order. */
    val penWidths: List<Float> = DEFAULT_PEN_WIDTHS,
    /** The three user-configurable highlighter-tip widths (pt) behind S/M/L, in slot order. */
    val highlighterWidths: List<Float> = DEFAULT_HIGHLIGHTER_WIDTHS,
    /** The three user-configurable eraser diameters (pt) behind S/M/L, in slot order. */
    val eraserWidths: List<Float> = DEFAULT_ERASER_WIDTHS,
    /** The user-defined colour behind the palette's editable custom slot; null until the user sets one. */
    val customColor: Int? = null,
    /** The pen-tip ring's own faces, as one line (`RadialHud.encodeSlots`); null is the factory ring. */
    val ringSlots: String? = null,
    /** Which tool is active when a document first opens. */
    val defaultTool: EditorTool = EditorTool.PEN,
    val penEraserToggleKey: String = "B",
    val toggleEraserMode: EraserMode = EraserMode.STANDARD,
    val handToggleKey: String = "H",
    val selectToggleKey: String = "S",
    val toggleSelectionTool: EditorTool = EditorTool.SELECT,
    val fullPageToggleKey: String = "F",
    val ringShortcutKey: String = "",
    /** How far a released pan keeps gliding — the momentum-strength factor (0 = off, 1 = normal). */
    val momentum: Float = Momentum.NORMAL,
    /** The velocity→coast response shape for momentum (linear … exponential). */
    val momentumCurve: MomentumCurve = MomentumCurve.QUADRATIC,
    /** How far the document moves per unit of pan travel (0 = frozen, 1 = one-to-one, >1 = faster). */
    val panSensitivity: Float = PanSensitivity.NORMAL,
    /** Which vertical edge of the editor the Main Toolbar is docked to. */
    val toolbarPosition: ToolbarPosition = ToolbarPosition.LEFT,
    /** Horizontal offset (dp) of the STEM satellite from its default anchor in split layout mode. */
    val stemSatelliteOffsetX: Float = 0f,
    /** Vertical offset (dp) of the STEM satellite from its default anchor in split layout mode. */
    val stemSatelliteOffsetY: Float = 0f,
    /**
     * The pen palette every colour picker draws from, in display order. Seeded with [PEN_COLORS] and
     * edited under **Settings → Colors**; an empty or unparsable stored list falls back to the
     * factory palette rather than leaving the app with no swatches at all.
     */
    val penColors: List<Int> = PEN_COLORS,
    /** The highlighter palette, seeded with [HIGHLIGHTER_COLORS] and edited under **Settings → Colors**. */
    val highlighterColors: List<Int> = HIGHLIGHTER_COLORS,
    /** The three pen colours behind the colour slot's three dots, in slot order. */
    val penFavorites: List<Int> = DEFAULT_PEN_FAVORITES,
    /** The three highlighter colours behind the same rail slot, in slot order. */
    val highlighterFavorites: List<Int> = DEFAULT_HIGHLIGHTER_FAVORITES,
    /** The pen colour in use when the app last ran, restored on the next launch. */
    val lastColor: Int = DEFAULT_LAST_COLOR,
    /** The pen width (pt) in use when the app last ran, restored on the next launch. */
    val lastWidth: Float = DEFAULT_PEN_WIDTHS[1],
    /** The highlighter colour (opaque ARGB), restored on launch. */
    val highlighterColor: Int = DEFAULT_HIGHLIGHTER_COLOR,
    /** The highlighter width (pt), restored on launch. */
    val highlighterWidth: Float = DEFAULT_HIGHLIGHTER_WIDTH,
    /** The eraser diameter (pt), shared across partial and whole-stroke modes and restored on launch. */
    val eraserWidth: Float = DEFAULT_ERASER_WIDTH,
    /**
     * The width (pt) the line/shape tools draw at, restored on launch. Kept apart from the pen's own
     * [lastWidth] so switching to a shape doesn't inherit a hairline pen (or drag the pen thick) —
     * the factory default is the thickest pen-width slot.
     */
    val shapeWidth: Float = DEFAULT_SHAPE_WIDTH,
    /**
     * Which of the pen's width slots ([penWidths]) the figure tools start at — the "default figure
     * size". Figures draw at the set width with no pressure, so with pen pressure **on** a figure
     * can read thicker than a light pen stroke; picking a smaller slot here is the knob that closes
     * that gap. Applied to [shapeWidth] when chosen, and restored on launch.
     */
    val defaultShapeSlot: Int = DEFAULT_SHAPE_SLOT,
    /** Default number of rows for inserted tables. */
    val tableRows: Int = DEFAULT_TABLE_ROWS,
    /** Default number of columns for inserted tables. */
    val tableCols: Int = DEFAULT_TABLE_COLS,
    /** When true, inserted/drawn tables include a double horizontal line under row 1 for relational headers. */
    val tableHeader: Boolean = DEFAULT_TABLE_HEADER,
    /** Which variant of triangle the triangle tool draws: equilateral, right, isosceles, scalene. */
    val triangleKind: TriangleKind = TriangleKind.EQUILATERAL,
    /** Customizable interior angle A in degrees for [TriangleKind.SCALENE]. */
    val scaleneAngleA: Float = 40f,
    /** Customizable interior angle B in degrees for [TriangleKind.SCALENE]. */
    val scaleneAngleB: Float = 60f,
    /** Customizable interior angle C in degrees for [TriangleKind.SCALENE]. */
    val scaleneAngleC: Float = 80f,
    /** Which variant of trapezoid the trapezoid tool draws: isosceles, right-angled or scalene. */
    val trapezoidKind: TrapezoidKind = TrapezoidKind.ISOSCELES,
    /** Customizable left base angle in degrees for [TrapezoidKind.SCALENE]. */
    val trapezoidAngleA: Float = 75f,
    /** Customizable right base angle in degrees for [TrapezoidKind.SCALENE]. */
    val trapezoidAngleB: Float = 60f,
    /** Sides the generic polygon tool draws (3..12; see [ShapeBuilder]); the presets keep their own. */
    val polygonSides: Int = ShapeBuilder.DEFAULT_POLYGON_SIDES,
    /**
     * The Shapes submenu's members in display order, by [EditorTool.name]. Empty means the factory
     * order; names the list omits are appended (see [orderedShapeTools]).
     */
    val shapeOrder: List<String> = emptyList(),
    /** The [EditorTool.name]s hidden from the Shapes submenu. Empty means all are shown. */
    val shapeHidden: Set<String> = emptySet(),
    /**
     * Which tool each grouped rail slot currently stands for, keyed by [ToolGroup.id]. Missing
     * entries fall back to the group's first tool (see [selected]).
     */
    val toolGroupSelections: Map<String, EditorTool> = emptyMap(),
    /**
     * The rail's button positions in display order, by [RailItem.id]. Empty means the factory order;
     * ids the list omits are appended in factory order (see [orderedRailItems]).
     */
    val railOrder: List<String> = emptyList(),
    /**
     * The [RailItem.id]s the user has hidden from the Main Toolbar. Nothing is hidden out of the
     * box: the rail offers writing tools only, so there is no duplicated STEM slot left to hide.
     */
    val railHidden: Set<String> = emptySet(),
    /** The Secondary Toolbar's button positions in display order. Empty falls back to factory default. */
    val topBarOrder: List<String> = FACTORY_TOP_BAR_ORDER_WITH_DIVIDERS,
    /** The button ids the user has hidden from the Secondary Toolbar. */
    val topBarHidden: Set<String> = emptySet(),
    /**
     * The persisted `OpenDocumentTree` URI of the folder audio sidecars are kept in (empty = none
     * nominated). A `.xopp` references its recordings by bare file name, so they have to live in a
     * folder we can both read and write — see [com.mobixournal.audio.AudioStore].
     */
    val audioFolderUri: String = "",
    /** Save standalone audio recording file to device storage alongside embedding in document. */
    val saveStandaloneAudio: Boolean = false,
    /** Light, dark, or follow the system — applied to the whole app's Material 3 scheme. */
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Whether to use Android 12+ dynamic colours from the wallpaper (Material You). */
    val dynamicColor: Boolean = false,
    /**
     * Per-tool keyboard shortcut, keyed by [EditorTool]. Absent or empty means that tool has no
     * shortcut. Every tool is covered, so the Settings screen can offer a key field for each.
     */
    val toolShortcutKeys: Map<EditorTool, String> = emptyMap(),
    /**
     * Per-colour keyboard shortcut, keyed by the swatch's ARGB value (see [PEN_COLORS]). Absent or
     * empty means that colour has no shortcut. Pressing it selects the pen in that colour.
     */
    val colorShortcutKeys: Map<Int, String> = emptyMap(),
    /** The user's saved tool snapshots, in display order (see [ToolPreset]). */
    val presets: List<ToolPreset> = emptyList(),
    /** The user's saved pen sensitivity and pressure multiplier presets (see [PenPreset]). */
    val penPresets: List<PenPreset> = PenPreset.DEFAULT_PRESETS,
    /** Which pen parameter preset is currently active (defaults to 'default'). */
    val selectedPenPresetId: String = "default",
    /**
     * Largest plain-text file (MiB) that may be typeset into a background PDF. Typesetting now reads
     * and lays out the file a line at a time, so the cap bounds *time* and output size rather than
     * memory — but an unbounded import of a several-hundred-megabyte log would still take minutes
     * and fill the cache, so past this the open is refused with a message instead.
     */
    val textImportLimitMb: Int = DEFAULT_TEXT_IMPORT_LIMIT_MB,
    /**
     * How much (MiB) the generated/background PDF cache may keep. Pruning drops unreferenced files
     * oldest-first once the folder exceeds this; a dropped generated PDF simply regenerates.
     */
    val pdfCacheLimitMb: Int = DEFAULT_PDF_CACHE_LIMIT_MB,
    /** What a still **two-finger tap** on the canvas runs; [QuickAction.NONE] turns it off. */
    val twoFingerTapAction: QuickAction = QuickAction.UNDO,
    /** What a still **three-finger tap** on the canvas runs; [QuickAction.NONE] turns it off. */
    val threeFingerTapAction: QuickAction = QuickAction.REDO,
    /** Whether a finger double-tap on empty canvas switches pages (edge thirds) or toggles Focus mode (centre). */
    val touchDoubleTapEnabled: Boolean = true,
    val gestureVariants: Map<GestureTrigger, GestureVariants> = emptyMap(),
    /** Whether the user has seen or dismissed the first-launch onboarding popup. */
    val hasSeenOnboarding: Boolean = false,
    /** Focus mode floating bar slot IDs ([FocusBarSlotKind.id]); empty means factory defaults. */
    val focusBarSlots: List<String> = emptyList(),
    /** Persisted Focus mode floating bar dock and normalized position ([encodeFocusBarAnchor]). */
    val focusBarAnchor: String = "",
) {
    /** [textImportLimitMb] in bytes — what [com.mobixournal.io.DocumentIo] actually enforces. */
    val textImportLimitBytes: Long get() = textImportLimitMb.toLong() * BYTES_PER_MB

    /** [pdfCacheLimitMb] in bytes — what [com.mobixournal.io.PdfStore] prunes against. */
    val pdfCacheLimitBytes: Long get() = pdfCacheLimitMb.toLong() * BYTES_PER_MB

    /**
     * This settings object with every numeric field forced back into the range the UI assumes —
     * what [SettingsStore.load] applies to whatever the pref file happens to hold.
     *
     * A stored value out of range isn't cosmetic: it is a control the user cannot reach a valid
     * setting from.
     */
    fun sanitized(): AppSettings {
        val cleanPresets = penPresets.ifEmpty { PenPreset.DEFAULT_PRESETS }.map { preset ->
            preset.copy(
                name = preset.name.ifBlank { preset.id },
                minimumPressure = preset.minimumPressure.coerceIn(PressureCurve.MINIMUM_PRESSURE_MIN, PressureCurve.MINIMUM_PRESSURE_MAX),
                pressureMultiplier = preset.pressureMultiplier.coerceIn(PRESSURE_MULTIPLIER_MIN, PRESSURE_MULTIPLIER_MAX),
            )
        }
        val cleanSelectedId = if (cleanPresets.any { it.id == selectedPenPresetId }) selectedPenPresetId else cleanPresets.first().id
        return copy(
            // Every entry survives, custom hexes included: pruning to the named desktop colours is what
            // used to delete a user's own swatches on the next launch, and out of their JSON backups
            // with them. Opaque ARGB stays the palette's invariant, so a colour is normalised, not judged.
            penColors = PenPalette.sanitised(penColors),
            highlighterColors = PenPalette.sanitised(highlighterColors, HIGHLIGHTER_COLORS),
            penFavorites = sanitizeFavorites(penFavorites, DEFAULT_PEN_FAVORITES),
            highlighterFavorites = sanitizeFavorites(highlighterFavorites, DEFAULT_HIGHLIGHTER_FAVORITES),
            penWidths = penWidths.map(PenPalette::clampWidth),
            highlighterWidths = highlighterWidths.map(PenPalette::clampHighlighterWidth),
            eraserWidths = eraserWidths.map(PenPalette::clampEraserWidth).let { list ->
                if (list.size == DEFAULT_ERASER_WIDTHS.size) list else DEFAULT_ERASER_WIDTHS
            },
            lastWidth = PenPalette.clampWidth(lastWidth),
            highlighterWidth = PenPalette.clampHighlighterWidth(highlighterWidth),
            eraserWidth = PenPalette.clampEraserWidth(eraserWidth),
            shapeWidth = PenPalette.clampWidth(shapeWidth),
            defaultShapeSlot = defaultShapeSlot.coerceIn(0, penWidths.lastIndex.coerceAtLeast(0)),
            scaleneAngleA = scaleneAngleA.coerceIn(1f, 178f),
            scaleneAngleB = scaleneAngleB.coerceIn(1f, 178f),
            scaleneAngleC = scaleneAngleC.coerceIn(1f, 178f),
            // A trapezoid's base angles are bounded away from 0/180: at either extreme a leg would be
            // parallel to a base and the figure would no longer be a trapezoid (see ShapeBuilder).
            trapezoidAngleA = trapezoidAngleA.coerceIn(
                ShapeBuilder.MIN_TRAPEZOID_ANGLE_DEG.toFloat(),
                ShapeBuilder.MAX_TRAPEZOID_ANGLE_DEG.toFloat(),
            ),
            trapezoidAngleB = trapezoidAngleB.coerceIn(
                ShapeBuilder.MIN_TRAPEZOID_ANGLE_DEG.toFloat(),
                ShapeBuilder.MAX_TRAPEZOID_ANGLE_DEG.toFloat(),
            ),
            polygonSides = polygonSides.coerceIn(ShapeBuilder.MIN_POLYGON_SIDES, ShapeBuilder.MAX_POLYGON_SIDES),
            tableRows = tableRows.coerceIn(TABLE_DIMENSION_MIN, TABLE_DIMENSION_MAX),
            tableCols = tableCols.coerceIn(TABLE_DIMENSION_MIN, TABLE_DIMENSION_MAX),
            pressureMultiplier = pressureMultiplier.coerceIn(PRESSURE_MULTIPLIER_MIN, PRESSURE_MULTIPLIER_MAX),
            minimumPressure = minimumPressure.coerceIn(PressureCurve.MINIMUM_PRESSURE_MIN, PressureCurve.MINIMUM_PRESSURE_MAX),
            penPresets = cleanPresets,
            selectedPenPresetId = cleanSelectedId,
            // A pose belongs to the instrument it was taken from: one left over from another guide kind
            // (a hand-edited preference, an older backup) would place the wrong instrument's geometry.
            guidePose = guidePose?.takeIf { it.guide.guideKind == guideKind },
        )
    }

    /**
     * This settings object with [color] written back as the pen colour restored on the next launch.
     *
     * There is no recently-used list any more — the palette itself is the list — so this is all a
     * colour pick has to persist beyond the canvas.
     */
    fun withColorUsed(color: Int): AppSettings = copy(lastColor = color)

    /**
     * This settings object with a width change made while [tool] is live written into **that**
     * tool's own slot: the pen keeps [lastWidth], the highlighter [highlighterWidth], the figures
     * [shapeWidth]. A tool that doesn't ink shows the pen's width, so it writes the pen's slot.
     *
     * Every width change funnels through this — the toolbar slider and the tool presets — because a
     * width that lands in the wrong slot is a pen that comes back thick: set the highlighter fat
     * here, and the next switch to the pen would restore exactly that fatness.
     */
    fun withWidthFor(tool: EditorTool, width: Float): AppSettings = when {
        tool == EditorTool.HIGHLIGHTER -> copy(highlighterWidth = width)
        tool in ERASER_TOOLS -> copy(eraserWidth = PenPalette.clampEraserWidth(width))
        tool in SHAPE_TOOLS -> {
            val slot = penWidths.indexOf(width)
            if (slot >= 0) copy(shapeWidth = width, defaultShapeSlot = slot)
            else copy(shapeWidth = width)
        }
        else -> copy(lastWidth = width)
    }

    companion object {
        /** Default A4 width in points. */
        const val DEFAULT_PAGE_WIDTH_PT = 595.276
        /** Default A4 height in points. */
        const val DEFAULT_PAGE_HEIGHT_PT = 841.89

        const val KEY_DEFAULT_PAGE_WIDTH = "default_page_width_pt"
        const val KEY_DEFAULT_PAGE_HEIGHT = "default_page_height_pt"
        /** The Pages menu's quick size step, in millimetres ([pageSizeStepMm]). */
        const val KEY_PAGE_SIZE_STEP = "page_size_step_mm"
        /** The unit the page format and the quick size are read in ([pageSizeUnit]). */
        /** Factory defaults for the three width slots — [PenPalette]'s, shared with the desktop. */
        val DEFAULT_PEN_WIDTHS: List<Float> get() = PenPalette.DEFAULT_WIDTHS
        /** Factory defaults for the three highlighter-tip slots (~1 / 3 / 7 mm). */
        val DEFAULT_HIGHLIGHTER_WIDTHS: List<Float> get() = PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS
        /** Factory defaults for the three eraser diameter slots (8 / 16 / 32 pt). */
        val DEFAULT_ERASER_WIDTHS: List<Float> get() = PenPalette.DEFAULT_ERASER_WIDTHS

        /**
         * The colour the custom picker **opens with** while the slot is still empty — a violet that is
         * not in the fixed palette, so a fresh slot is obviously the user's own. The slot itself
         * starts empty ([customColor] null): a first launch must not claim a colour the user never
         * picked, and an empty slot is what makes the pencil read as "set one" rather than "edit".
         */
        val DEFAULT_CUSTOM_COLOR: Int = 0xFF9C27B0.toInt()

        /**
         * Factory default pen colour — the first entry of the fixed palette ([PEN_COLORS], the
         * desktop Xournal++ palette's black), so a fresh document opens on the same colour the
         * desktop app would.
         */
        val DEFAULT_LAST_COLOR: Int = XOPP_BLACK

        /** Factory default highlighter colour — the palette's yellow, as on desktop Xournal++. */
        val DEFAULT_HIGHLIGHTER_COLOR: Int = XOPP_YELLOW

        /** How many colours the rail's Colour & size slot holds as dots per tool. */
        const val FAVORITE_COUNT: Int = 3

        /** Factory highlighter palette — 8 marker-friendly swatches without black or white. */
        val HIGHLIGHTER_COLORS: List<Int> = PenPalette.HIGHLIGHTER_COLORS

        /** Factory pen favourites — black, red, green: the three colours handwriting actually uses. */
        val DEFAULT_PEN_FAVORITES: List<Int> = PenPalette.PEN_FAVOURITES

        /** Factory highlighter favourites — yellow first, then green and blue. */
        val DEFAULT_HIGHLIGHTER_FAVORITES: List<Int> = PenPalette.HIGHLIGHTER_FAVOURITES

        /** Factory default highlighter width — the middle (M) 3 mm tip (8.50 pt). */
        const val DEFAULT_HIGHLIGHTER_WIDTH: Float = PenPalette.DEFAULT_HIGHLIGHTER_WIDTH

        /** Factory default eraser diameter — the middle (M) slot (16 pt). */
        const val DEFAULT_ERASER_WIDTH: Float = PenPalette.DEFAULT_ERASER_WIDTH

        /** Factory default line/shape width — the middle pen-width slot. */
        val DEFAULT_SHAPE_WIDTH: Float = DEFAULT_PEN_WIDTHS[1]

        /** Factory default figure size slot — the middle, matching [DEFAULT_SHAPE_WIDTH]. */
        const val DEFAULT_SHAPE_SLOT: Int = 1

        /** Default number of rows and columns for inserted tables. */
        const val DEFAULT_TABLE_ROWS: Int = 3
        const val DEFAULT_TABLE_COLS: Int = 3
        const val DEFAULT_TABLE_HEADER: Boolean = false

        const val TABLE_DIMENSION_MIN: Int = 1
        const val TABLE_DIMENSION_MAX: Int = 50

        /**
         * The pressure-multiplier slider's range — desktop Xournal++'s "pressure multiplier" slider
         * bounds, taken from [PressureCurve] so the model and the control cannot drift apart. The top
         * of the range is what a light writer needs to thicken a stroke noticeably; a narrower ceiling
         * made the control feel inert.
         */
        const val PRESSURE_MULTIPLIER_MIN: Float = PressureCurve.MULTIPLIER_MIN
        const val PRESSURE_MULTIPLIER_MAX: Float = PressureCurve.MULTIPLIER_MAX

        /**
         * The most colours the pen palette may hold. A ceiling keeps the swatch grid a grid — past
         * this the picker wraps onto a third and fourth line and stops being glanceable — while still
         * leaving room for every desktop swatch plus a working set of one's own.
         */
        const val MAX_PEN_COLORS: Int = PenPalette.MAX_COLORS

        /** One mebibyte, the unit both storage caps are expressed in. */
        const val BYTES_PER_MB: Long = 1024L * 1024L

        /**
         * Default text-import cap. Measured on the streaming typesetting path: a 64 MiB source is
         * ~16k pages in about 11 s and stays well inside a 512 MiB app heap, where the old
         * whole-file path was already near the edge at 16 MiB. Comfortably larger than any
         * hand-written note, still far under a full log dump.
         */
        const val DEFAULT_TEXT_IMPORT_LIMIT_MB: Int = 64

        /** Default background-PDF cache budget. */
        const val DEFAULT_PDF_CACHE_LIMIT_MB: Int = 256

        /** The cap values the Storage section offers, in MiB. */
        val TEXT_IMPORT_LIMIT_CHOICES: List<Int> = listOf(1, 16, 64, 128, 256)

        /** The cache-budget values the Storage section offers, in MiB. */
        val PDF_CACHE_LIMIT_CHOICES: List<Int> = listOf(64, 128, 256, 512, 1024)
    }
}

/**
 * Reads and writes [AppSettings] to a small `SharedPreferences` file named `xopp_settings`.
 *
 * Each preference key is a private constant; the store maps between the persisted form and the
 * in-memory [AppSettings] data class. Unknown enum names or out-of-range numeric values fall back
 * to defaults so a pref file written by a newer build degrades gracefully.
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("xopp_settings", Context.MODE_PRIVATE)

    /**
     * A stored dimension, vetted: a preference is typed but never validated, so a NaN or a negative left by
     * an older build (or a restored backup) would make a page of no width. The window guards the same two.
     */
    private fun dimension(key: String, fallback: Double): Double =
        prefs.getFloat(key, fallback.toFloat()).toDouble().takeIf { it.isFinite() && it > 0.0 } ?: fallback

    fun load(): AppSettings = readAppSettingsFromPrefs(prefs = prefs, dimension = ::dimension)

    fun save(s: AppSettings) = writeAppSettingsToPrefs(prefs, s)

    internal companion object {

        const val KEY_HAS_SEEN_ONBOARDING = "has_seen_onboarding"
        const val KEY_FOCUS_BAR_SLOTS = "focus_bar_slots_v2"
        const val KEY_FOCUS_BAR_ANCHOR = "focus_bar_anchor"

        /** Default A4 width in points. */
        const val DEFAULT_PAGE_WIDTH_PT = 595.276
        /** Default A4 height in points. */
        const val DEFAULT_PAGE_HEIGHT_PT = 841.89

        /** Factory shortcut keys for the three legacy pen colours and the highlighter. */
        const val DEFAULT_COLOR_KEY_1 = "1"
        const val DEFAULT_COLOR_KEY_2 = "2"
        const val DEFAULT_COLOR_KEY_3 = "3"
        const val DEFAULT_COLOR_KEY_4 = "4"

        // Legacy per-shortcut keys: read once to migrate into [KEY_TOOL_SHORTCUTS] / [KEY_COLOR_SHORTCUTS].
        const val KEY_BLACK_PEN = "black_pen_key"
        const val KEY_RED_PEN = "red_pen_key"
        const val KEY_GREEN_PEN = "green_pen_key"
        const val KEY_HIGHLIGHTER_SHORTCUT = "highlighter_key"
        const val KEY_DEFAULT_PAGE_WIDTH = "default_page_width_pt"
        const val KEY_DEFAULT_PAGE_HEIGHT = "default_page_height_pt"
        const val KEY_PAGE_SIZE_STEP = "page_size_step_px"
        const val KEY_FINGER_DRAWS = "finger_draws"
        const val KEY_HIDE_NAVIGATION_BAR = "hide_navigation_bar"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"

        /** Auto save: off unless asked, so an untouched install never writes a file by itself. */
        const val KEY_AUTO_SAVE = "auto_save"
        const val KEY_BARREL = "barrel_action"
        const val KEY_BARREL_DOUBLE = "barrel_double_action"
        const val KEY_HOVER = "show_hover"
        const val KEY_PRESSURE_ENABLED = "pressure_enabled"
        const val KEY_PRESSURE_MULTIPLIER = "pressure_multiplier"
        const val KEY_MINIMUM_PRESSURE = "minimum_pressure"
        const val KEY_STROKE_PRECISION = "stroke_precision"
        const val KEY_RECOGNIZE_SHAPES = "recognize_shapes"
        const val KEY_DEFAULT_FIGURE_ASPECT_LOCK = "default_figure_aspect_lock"
        const val KEY_RECOGNIZE_ON_HOLD = "recognize_on_hold"
        const val KEY_SHAPE_CALIBRATION = "shape_calibration"
        const val KEY_SNAP_GRID = "snap_to_grid"
        const val KEY_SNAP_ROTATION = "snap_rotation"
        const val KEY_GUIDE_KIND = "guide_kind"
        const val KEY_GUIDE_POSE = "guide_pose"
        const val KEY_CUSTOM_COLOR = "custom_color"

        /** The ring's own faces; absent means the factory ring (the same key the window writes). */
        const val KEY_RING_SLOTS = "ring.slots"
        const val KEY_DEFAULT_TOOL = "default_tool"
        // Float-typed since the parameterized control replaced the old discrete enum; a fresh key
        // avoids a ClassCastException on any pref still holding the old enum-name string.
        const val KEY_MOMENTUM = "momentum_factor"
        const val KEY_MOMENTUM_CURVE = "momentum_curve"
        const val KEY_PAN_SENSITIVITY = "pan_sensitivity"
        const val KEY_TOOLBAR_POSITION = "toolbar_position"
        /**
         * Retired: the Compact layout the app no longer offers. Named only so a save can drop a value
         * an older install still carries — the rail is always the vertical one now.
         */
        const val KEY_TOOLBAR_LAYOUT = "toolbar_layout"
        const val KEY_STEM_SATELLITE_OFFSET_X = "stem_satellite_offset_x"
        const val KEY_STEM_SATELLITE_OFFSET_Y = "stem_satellite_offset_y"
        const val KEY_NEW_DOCUMENT_FORMAT = "new_document_format"
        const val KEY_EMBED_PDF_BACKGROUNDS = "embed_pdf_backgrounds"
        const val KEY_NEW_DOCUMENT_CANVAS = "new_document_canvas"
        const val KEY_PEN_COLORS = "pen_colors"
        const val KEY_HIGHLIGHTER_COLORS = "highlighter_colors"
        const val KEY_PEN_FAVORITES = "pen_favorites"
        const val KEY_HIGHLIGHTER_FAVORITES = "highlighter_favorites"
        const val KEY_LAST_COLOR = "last_color"
        const val KEY_LAST_WIDTH = "last_width"
        const val KEY_HIGHLIGHTER_COLOR = "highlighter_color"
        const val KEY_HIGHLIGHTER_WIDTH = "highlighter_width"
        const val KEY_ERASER_WIDTH = "eraser_width"
        const val KEY_SHAPE_WIDTH = "shape_width"
        const val KEY_DEFAULT_SHAPE_SLOT = "default_shape_slot"
        const val KEY_TABLE_ROWS = "table_rows"
        const val KEY_TABLE_COLS = "table_cols"
        const val KEY_TABLE_HEADER = "table_header"
        const val KEY_TRIANGLE_KIND = "triangle_kind"
        const val KEY_SCALENE_ANGLE_A = "scalene_angle_a"
        const val KEY_SCALENE_ANGLE_B = "scalene_angle_b"
        const val KEY_SCALENE_ANGLE_C = "scalene_angle_c"
        const val KEY_TRAPEZOID_KIND = "trapezoid_kind"
        const val KEY_TRAPEZOID_ANGLE_A = "trapezoid_angle_a"
        const val KEY_TRAPEZOID_ANGLE_B = "trapezoid_angle_b"
        const val KEY_POLYGON_SIDES = "polygon_sides"
        const val KEY_SHAPE_ORDER = "shape_order"
        const val KEY_SHAPE_HIDDEN = "shape_hidden"
        const val KEY_TOOL_GROUPS = "tool_group_selections"
        const val KEY_RAIL_ORDER = "rail_order"
        const val KEY_RAIL_HIDDEN = "rail_hidden"
        const val KEY_RAIL_HIDDEN_MIGRATED = "rail_hidden_migrated_v1"

        /** Set once the stale copy of an old factory Secondary Toolbar order has been refreshed. */
        const val KEY_TOP_BAR_ORDER_MIGRATED = "top_bar_order_migrated_v2"
        const val KEY_TOP_BAR_DIVIDERS_SEEDED = "top_bar_dividers_seeded_v1"
        const val KEY_TOP_BAR_ORDER = "top_bar_order"
        const val KEY_TOP_BAR_HIDDEN = "top_bar_hidden"
        const val KEY_AUDIO_FOLDER = "audio_folder_uri"
        const val KEY_SAVE_STANDALONE_AUDIO = "save_standalone_audio"
        /** Retired — the badge's corner is derived from the rail's side, never stored; kept only so
         * a save clears the values an older install still carries. */
        const val KEY_PAGE_COUNTER_V = "page_counter_vertical"
        const val KEY_PAGE_COUNTER_H = "page_counter_horizontal"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_TOOL_SHORTCUTS = "tool_shortcuts"
        const val KEY_COLOR_SHORTCUTS = "color_shortcuts"
        const val KEY_PRESETS = "tool_presets"
        const val KEY_PEN_PRESETS = "pen_presets"
        const val KEY_SELECTED_PEN_PRESET = "selected_pen_preset_id"
        const val KEY_TEXT_IMPORT_LIMIT = "text_import_limit_mb"
        const val KEY_PDF_CACHE_LIMIT = "pdf_cache_limit_mb"
        /** Retired: the two taps carry their own actions now (see [KEY_TWO_FINGER_TAP]). */
        const val KEY_MULTI_FINGER_SHORTCUTS = "multi_finger_shortcuts"
        const val KEY_TWO_FINGER_TAP = "two_finger_tap_action"
        const val KEY_THREE_FINGER_TAP = "three_finger_tap_action"
        const val KEY_TOUCH_DOUBLE_TAP_ENABLED = "touch_double_tap_enabled"
        const val KEY_LIQUID_GLASS_ANIMATIONS = "liquid_glass_animations"
        const val KEY_LIQUID_GLASS_SHADERS = "liquid_glass_shaders"

        /** Per-slot SharedPreferences key for the [i]th configurable pen width. */
        fun keyPenWidth(i: Int): String = "pen_width_$i"
        fun keyHighlighterWidth(i: Int): String = "highlighter_width_$i"
        fun keyEraserWidth(i: Int): String = "eraser_width_$i"

        /** Parse an enum by name, falling back to [default] for missing/unknown values. */
        inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
            name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default
    }
}
