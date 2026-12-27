package com.mobixournal.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.navigation.PageDragHandle
import com.mobixournal.desktop.navigation.PageDragMetrics
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.PageBackdrop
import com.mobixournal.desktop.sheet.PageSelection
import com.mobixournal.desktop.sheet.PageSelectionBar
import com.mobixournal.desktop.sheet.drawPageContent
import com.mobixournal.desktop.shell.search.SearchResultsSection
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.render.OutlineEdits
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.Surface
import kotlin.math.roundToInt

/** The three Contents edits the sidebar runs, kept together so the sidebar's own signature stays about pages. */
class ContentsEdits(
    val add: (String, Int?) -> OutlineEdits.Result = { _, _ ->
        OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
    },
    val rename: (String, String) -> OutlineEdits.Result = { _, _ -> OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND) },
    val move: (String, Int) -> OutlineEdits.Result = { _, _ -> OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND) },
    val remove: (String) -> OutlineEdits.Result = { OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND) },
)

@Composable
private fun PageListGestures(listState: LazyListState, drag: PageDragHandle) {
    val density = LocalDensity.current
    PageListScrolling(
        listState,
        drag,
        with(density) { PageDragMetrics.EDGE.toPx() },
        with(density) { PageDragMetrics.MAX_STEP.toPx() },
    )
}

/**
 * Calm gridless left navigation sidebar (`Pages` and `Bookmarks` ONLY; `Layers` lives in the
 * bottom status bar popover). Uses the approved **Option B** `28 dp` borderless header aligned with
 * the center `TabStrip` and right Inspector header, and removes the permanent bottom footer rail.
 */
@Composable
fun PageSidebar(
    tab: DesktopTab,
    cache: MutableMap<Int, ImageBitmap>,
    onSelectPage: (Int) -> Unit,
    revision: Int,
    onRemovePage: (Int) -> Unit = {},
    onMovePage: (Int, Int) -> Unit = { _, _ -> },
    onMovePages: (Set<Int>, Int) -> Unit = { _, _ -> },
    onRemovePages: (Set<Int>) -> Unit = {},
    onInsertPage: (Int) -> Unit = {},
    onInsertPageBefore: (Int) -> Unit = {},
    onCopyPages: () -> Unit = {},
    onCutPages: () -> Unit = {},
    onPastePages: () -> Unit = {},
    canPastePages: Boolean = false,
    onSearchHit: (Int) -> Unit = {},
    onManagePages: () -> Unit = {},
    onOpenPageSetup: () -> Unit = {},
    contentsEdits: ContentsEdits = ContentsEdits(),
    sizing: SidebarSizing? = null,
    @Suppress("UNUSED_PARAMETER") layers: LayerMenuActions = LayerMenuActions(),
    onDuplicatePage: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = remember(tab) {
        LazyListState(firstVisibleItemIndex = tab.page.coerceIn(0, (tab.pageCount - 1).coerceAtLeast(0)))
    }
    val current = tab.page
    val drag = remember(listState) { PageDragHandle(listState) }
    val selection = tab.pickedPages.sanitized(tab.pageCount)
    var pageGridView by remember { mutableStateOf(true) }
    var bookmarkAddSignal by remember { mutableIntStateOf(0) }
    PageListGestures(listState, drag)

    val body: @Composable (Modifier) -> Unit = { colModifier ->
        SidebarBody(
            tab = tab,
            listState = listState,
            current = current,
            selection = selection,
            revision = revision,
            cache = cache,
            drag = drag,
            pageGridView = pageGridView,
            onTogglePageLayout = { pageGridView = !pageGridView },
            bookmarkAddSignal = bookmarkAddSignal,
            onAddBookmark = { bookmarkAddSignal++ },
            contentsEdits = contentsEdits,
            canPastePages = canPastePages,
            onSelectPage = onSelectPage,
            onRemovePage = onRemovePage,
            onMovePage = onMovePage,
            onMovePages = onMovePages,
            onRemovePages = onRemovePages,
            onInsertPage = onInsertPage,
            onInsertPageBefore = onInsertPageBefore,
            onDuplicatePage = onDuplicatePage,
            onCopyPages = onCopyPages,
            onCutPages = onCutPages,
            onPastePages = onPastePages,
            onSearchHit = onSearchHit,
            onManagePages = onManagePages,
            onOpenPageSetup = onOpenPageSetup,
            modifier = colModifier,
        )
    }
    if (sizing != null) {
        BoxWithConstraints(modifier.fillMaxHeight()) {
            val effectiveWidth = sizing.effective(maxWidth)
            Row(Modifier.width(effectiveWidth).fillMaxHeight()) {
                body(Modifier.weight(1f).fillMaxHeight().background(DesktopTheme.sidebarBand))
                SidebarResizeHandle(sizing)
            }
        }
    } else {
        body(modifier.width(SIDEBAR_DEFAULT_WIDTH).fillMaxHeight().bandSurface(DesktopTheme.sidebarBand))
    }
}

@Composable
private fun SidebarBody(
    tab: DesktopTab,
    listState: LazyListState,
    current: Int,
    selection: PageSelection,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    drag: PageDragHandle,
    pageGridView: Boolean,
    onTogglePageLayout: () -> Unit,
    bookmarkAddSignal: Int,
    onAddBookmark: () -> Unit,
    contentsEdits: ContentsEdits,
    canPastePages: Boolean,
    onSelectPage: (Int) -> Unit,
    onRemovePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onMovePages: (Set<Int>, Int) -> Unit,
    onRemovePages: (Set<Int>) -> Unit,
    onInsertPage: (Int) -> Unit,
    onInsertPageBefore: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onCopyPages: () -> Unit,
    onCutPages: () -> Unit,
    onPastePages: () -> Unit,
    onSearchHit: (Int) -> Unit,
    onManagePages: () -> Unit,
    onOpenPageSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SidebarViewSwitch(
            view = tab.contentsView,
            pageGridView = pageGridView,
            onTogglePageLayout = onTogglePageLayout,
            onAdd = {
                if (tab.contentsView == DesktopSidebarView.PAGES) {
                    onInsertPage((tab.pageCount - 1).coerceAtLeast(0))
                } else {
                    onAddBookmark()
                }
            },
            onView = { tab.contentsView = it },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab.contentsView) {
                DesktopSidebarView.CONTENTS -> ContentsPanel(
                    tab = tab,
                    onSelectPage = onSelectPage,
                    contentsEdits = contentsEdits,
                    addSignal = bookmarkAddSignal,
                    showInlineAddButton = false,
                    modifier = Modifier.fillMaxSize(),
                )
                DesktopSidebarView.PAGES -> SidebarPagesPane(
                    tab = tab,
                    listState = listState,
                    current = current,
                    selection = selection,
                    revision = revision,
                    cache = cache,
                    drag = drag,
                    pageGridView = pageGridView,
                    canPastePages = canPastePages,
                    onSelectPage = onSelectPage,
                    onRemovePage = onRemovePage,
                    onMovePage = onMovePage,
                    onMovePages = onMovePages,
                    onRemovePages = onRemovePages,
                    onInsertPage = onInsertPage,
                    onInsertPageBefore = onInsertPageBefore,
                    onDuplicatePage = onDuplicatePage,
                    onCopyPages = onCopyPages,
                    onCutPages = onCutPages,
                    onPastePages = onPastePages,
                    onManagePages = onManagePages,
                    onOpenPageSetup = onOpenPageSetup,
                )
            }
        }
        if (tab.search.isActive) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.seam))
            SearchResultsSection(tab, onSearchHit)
        }
    }
}

@Composable
private fun SidebarPagesPane(
    tab: DesktopTab,
    listState: LazyListState,
    current: Int,
    selection: PageSelection,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    drag: PageDragHandle,
    pageGridView: Boolean,
    canPastePages: Boolean,
    onSelectPage: (Int) -> Unit,
    onRemovePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onMovePages: (Set<Int>, Int) -> Unit,
    onRemovePages: (Set<Int>) -> Unit,
    onInsertPage: (Int) -> Unit,
    onInsertPageBefore: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onCopyPages: () -> Unit,
    onCutPages: () -> Unit,
    onPastePages: () -> Unit,
    onManagePages: () -> Unit,
    onOpenPageSetup: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PageThumbnailList(
            tab = tab,
            listState = listState,
            current = current,
            selection = selection,
            revision = revision,
            cache = cache,
            drag = drag,
            gridView = pageGridView,
            canPastePages = canPastePages,
            onSelectPage = onSelectPage,
            onRemovePage = onRemovePage,
            onMovePage = onMovePage,
            onMovePages = onMovePages,
            onInsertPage = onInsertPage,
            onInsertPageBefore = onInsertPageBefore,
            onDuplicatePage = onDuplicatePage,
            onCopyPages = onCopyPages,
            onCutPages = onCutPages,
            onPastePages = onPastePages,
            onManagePages = onManagePages,
            onOpenPageSetup = onOpenPageSetup,
        )
        // Contextual footer appears ONLY when 2+ pages are selected — zero double bottom rail at rest!
        if (selection.pages.size > 1) {
            PageSelectionBar(
                count = selection.pages.size,
                onDelete = {
                    onRemovePages(selection.pages)
                    tab.pickedPages = PageSelection()
                },
                onClear = { tab.pickedPages = PageSelection(setOf(current), current) },
                onCopy = onCopyPages,
                onCut = onCutPages,
                onPaste = onPastePages,
                canPaste = canPastePages,
            )
        }
    }
}

@Composable
private fun PageListScrolling(
    listState: LazyListState,
    drag: PageDragHandle,
    edgePx: Float,
    maxStepPx: Float,
) {
    LaunchedEffect(drag.active) {
        while (drag.active) {
            withFrameNanos { }
            val step = drag.autoScroll(edgePx, maxStepPx)
            if (step != 0f) {
                listState.scrollBy(step)
                drag.moveBy(0f)
            }
        }
    }
}

internal fun Layer.label(index: Int): String = name ?: "Layer ${index + 1}"

internal fun pageProgress(page: Int, count: Int): Float =
    if (count <= 1) 1f else (page + 1).toFloat() / count

/** Logical display base width used by thumbnail previews and drag ghost. */
internal val THUMB_WIDTH = 112.dp
internal const val THUMB_MAX_ASPECT = 1.45f
internal const val THUMB_MIN_ASPECT = 0.65f
internal const val THUMB_HIDPI_WIDTH_PX = 220f
internal const val THUMB_HIDPI_MAX_HEIGHT_PX = 320

@kotlinx.coroutines.ExperimentalCoroutinesApi
internal val THUMBNAIL_PAINT = Dispatchers.Default.limitedParallelism(1)

/** Aspect-capped thumbnail rasterizer (HiDPI 220 px wide, top-cropped at 320 px max for tall pages). */
internal fun thumbnail(
    tab: DesktopTab,
    index: Int,
    widthDp: Float,
    cache: MutableMap<Int, ImageBitmap>,
): ImageBitmap? {
    val hidden = tab.hiddenOn(index)
    if (hidden.isEmpty()) cache[index]?.let { return it }
    val page = runCatching { tab.document.page(index) }.getOrNull() ?: return null
    if (page.width <= 0.0 || page.height <= 0.0) return null
    val renderWidthPx = maxOf(widthDp, THUMB_HIDPI_WIDTH_PX)
    val scale = renderWidthPx / page.width.toFloat()
    val maxHeightPx = (renderWidthPx * THUMB_MAX_ASPECT).roundToInt().coerceAtMost(THUMB_HIDPI_MAX_HEIGHT_PX)
    val bitmap = runCatching {
        renderPageBitmap(
            page = page,
            scale = scale,
            hiddenLayers = hidden,
            backdrop = tab.document.backdrop,
            maxHeightPx = maxHeightPx,
        )
    }.getOrNull() ?: return null
    if (hidden.isEmpty()) cache[index] = bitmap
    return bitmap
}

private val THUMBNAIL_FONTS by lazy { createFontFamilyResolver() }

/**
 * Renders [page] at [scale] into a raster Skia bitmap, optionally top-cropping at [maxHeightPx]
 * so ultra-tall continuous pages stay crisp and compact.
 */
internal fun renderPageBitmap(
    page: Page,
    scale: Float,
    density: Density = Density(1f),
    hiddenLayers: Set<Int> = emptySet(),
    backdrop: PageBackdrop? = null,
    maxHeightPx: Int? = null,
): ImageBitmap {
    val w = (page.width * scale).roundToInt().coerceAtLeast(1)
    val fullH = (page.height * scale).roundToInt().coerceAtLeast(1)
    val h = maxHeightPx?.let { minOf(fullH, it.coerceAtLeast(1)) } ?: fullH
    val measurer = TextMeasurer(
        defaultFontFamilyResolver = THUMBNAIL_FONTS,
        defaultDensity = density,
        defaultLayoutDirection = LayoutDirection.Ltr,
    )
    val surface = Surface.makeRasterN32Premul(w, h)
    return try {
        CanvasDrawScope().draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = surface.canvas.asComposeCanvas(),
            size = Size(w.toFloat(), h.toFloat()),
        ) {
            drawPageContent(
                page,
                pxPerPt = scale * density.density,
                textMeasurer = measurer,
                backdrop = backdrop,
                hiddenLayers = hiddenLayers,
                cachePaths = false,
            )
        }
        surface.makeImageSnapshot().toComposeImageBitmap()
    } finally {
        surface.close()
    }
}
