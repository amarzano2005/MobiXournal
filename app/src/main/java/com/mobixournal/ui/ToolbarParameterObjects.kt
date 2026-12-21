package com.mobixournal.ui

import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.GuideKind
import com.mobixournal.render.LayerInfo
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.PdfOutline
import com.mobixournal.render.Stationery

/**
 * Grouped layer-management callbacks for the toolbar. Replaces the 10 individual layer parameters
 * in [SideToolbar].
 */
data class ToolbarLayerCallbacks(
    val layers: List<LayerInfo>,
    val hasSelection: Boolean,
    val onAddLayer: () -> Unit,
    val onDeleteLayer: (Int) -> Unit,
    val onMergeLayerDown: (Int) -> Unit,
    val onRenameLayer: (Int, String) -> Unit,
    val onMoveLayer: (Int, Int) -> Unit,
    val onActivateLayer: (Int) -> Unit,
    val onToggleLayerHidden: (Int, Boolean) -> Unit,
    val onMoveSelectionToLayer: (Int) -> Unit,
)

/**
 * Grouped page-management callbacks for the toolbar. Replaces the individual page parameters in
 * [SideToolbar].
 */
data class ToolbarPagesCallbacks(
    val pageCount: Int,
    val currentPage: Int,
    val onAddPage: () -> Unit,
    val onRemovePage: () -> Unit,
    val onGoToPage: (Int) -> Unit,
    val pageSize: Pair<Double, Double>?,
    val onPageSize: (Double, Double) -> Unit,
    /**
     * How much the Pages menu's **quick size** buttons add to, or take from, the sheet, in points —
     * the pixel step from Settings ▸ Editor converted by [com.mobixournal.render.PageSizeStep]. Zero
     * keeps the section off the menu (no page to resize, or a step nobody set).
     */
    val sizeStepPt: Double = 0.0,
    /**
     * The unit the page format was set to ([com.mobixournal.render.PageSizeUnit]). The quick size prints
     * its step **and** the sheet's measure in it, so the menu speaks the unit the dialog was left on.
     */
    val sizeUnit: PageSizeUnit = PageSizeUnit.MM,
    /** The unit picked in the page-format dialog — a setting, so the quick size keeps it next time. */
    val onPageSizeUnit: (PageSizeUnit) -> Unit = {},
    /** The app's default page size (Settings ▸ Editor); backs the page-size dialog's **Default** tab. */
    val defaultPageSize: Pair<Double, Double>,
    val onSaveAsDefault: (Double, Double) -> Unit,
    /** The document's page bookmarks, in page order (see [PageBookmarks]). */
    val bookmarks: List<PageBookmark> = emptyList(),
    /** Open the bookmark editor for a page — adding one, or editing/deleting the one it has. */
    val onBookmarkPage: (Int) -> Unit = {},
    /**
     * The page in view's paper style (`plain`, `lined`, `graph`, …), or null on a PDF/pixmap page that
     * has no solid sheet to re-rule. Drives the Pages menu's **Sheet** section, which is where the rail's
     * retired Background slot went.
     */
    val backgroundStyle: String? = null,
    val onBackgroundStyle: (String) -> Unit = {},
    /** The page's ruling parameters (`<background config=…>`), i.e. the detail the style is ruled at. */
    val backgroundConfig: String? = null,
    val onBackgroundConfig: (String?) -> Unit = {},
    val backgroundColor: Int = DEFAULT_PAGE_COLOR,
    val onBackgroundColor: (Int) -> Unit = {},
    val defaultBackgroundStyle: String = DEFAULT_PAGE_STYLE,
    val defaultBackgroundRulingMm: Double = DEFAULT_PAGE_RULING_MM,
    val defaultBackgroundColor: Int = DEFAULT_PAGE_COLOR,
    val onSaveBackgroundAsDefault: (String, Double, Int) -> Unit = { _, _, _ -> },
    /** Lay a finished template (Cornell, music stave, …) over the page. */
    val onStationery: (Stationery) -> Unit = {},
    /** Open the Page setup dialog in the root overlay. */
    val onOpenPageSetup: () -> Unit = {},
)

/**
 * The rail's Favourites slot: the two ternas and the two things a tap or a long-press does. Grouped
 * like the other toolbar callbacks, so [SideToolbar] does not grow four more parameters.
 *
 * Only one terna is ever drawn — [favoriteToolFor] picks it from the tool in play — so both are
 * carried here while just one reaches the screen.
 */
data class ToolbarFavoritesCallbacks(
    /** The three pen colours behind the row, in slot order. */
    val penFavorites: List<Int>,
    /** The three highlighter colours behind the row, in slot order. */
    val highlighterFavorites: List<Int>,
    /** Tap a dot: switch to [colorOwner] in that colour. */
    val onPick: (colorOwner: EditorTool, color: Int) -> Unit,
    /** Long-press a dot and pick a colour: rewrite that slot of [colorOwner]'s terna. */
    val onAssign: (colorOwner: EditorTool, index: Int, color: Int) -> Unit,
)

/**
 * Grouped style callbacks for the toolbar. Replaces the 12 individual style parameters in
 * [SideToolbar].
 */
data class ToolbarStyleCallbacks(
    val color: Int,
    val onColor: (Int) -> Unit,
    val palette: ColorPaletteState,
    val onRedefineCustom: (Int) -> Unit,
    /** Append a colour to the pen palette from the pop-up's **add colour** swatch. */
    val onAddColor: (Int) -> Unit,
    /** Atomic add (when [saveToPalette]) and select in one settings write. */
    val onAddAndSelectColor: (color: Int, saveToPalette: Boolean) -> Unit = { color, save ->
        if (save) onAddColor(color)
        onColor(color)
    },
    /** Replace an existing palette swatch at index with a new colour. */
    val onEditSwatch: (index: Int, newColor: Int) -> Unit = { _, _ -> },
    /** Remove an existing palette swatch at index (refused when only one remains). */
    val onRemoveSwatch: (index: Int) -> Unit = {},
    val width: Float,
    val onWidth: (Float) -> Unit,
    val widthSlots: List<Float>,
    val onRedefineSlot: (Int, Float) -> Unit,
    val widthRange: ClosedFloatingPointRange<Float> = PEN_WIDTH_MIN..PEN_WIDTH_MAX,
    val lineStyle: LineStyle,
    val onLineStyle: (LineStyle) -> Unit,
)
