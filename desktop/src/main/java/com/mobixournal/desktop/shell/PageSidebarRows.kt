package com.mobixournal.desktop.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ReorderTokens
import com.mobixournal.desktop.navigation.PageDragHandle
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.PageSelection
import com.mobixournal.desktop.sheet.PageSelectionRules
import com.mobixournal.desktop.sheet.rememberSelectionTap
import com.mobixournal.desktop.tools.DESKTOP_POPUP_MARGIN
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Clean Acrobat/Preview-style page thumbnail grid (`2-col` default) or `1-col` list:
 * zero overlays on paper, aspect-capped HiDPI previews with subtle dashed cut for tall sheets,
 * tight `2 dp` accent outline + compact page number pill, auto-scroll to active page, drag-to-reorder,
 * and A1 right-click context menu.
 */
@Composable
internal fun ColumnScope.PageThumbnailList(
    tab: DesktopTab,
    listState: LazyListState,
    current: Int,
    selection: PageSelection,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    drag: PageDragHandle,
    gridView: Boolean,
    canPastePages: Boolean,
    onSelectPage: (Int) -> Unit,
    onRemovePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onMovePages: (Set<Int>, Int) -> Unit,
    onInsertPage: (Int) -> Unit,
    onInsertPageBefore: (Int) -> Unit,
    onDuplicatePage: (Int) -> Unit,
    onCopyPages: () -> Unit,
    onCutPages: () -> Unit,
    onPastePages: () -> Unit,
    onManagePages: () -> Unit,
    onOpenPageSetup: () -> Unit,
) {
    val latestCount by rememberUpdatedState(tab.pageCount)
    val latestSelection by rememberUpdatedState(selection)
    val latestMovePage by rememberUpdatedState(onMovePage)
    val latestMovePages by rememberUpdatedState(onMovePages)
    val carriedSet = if (drag.active) PageSelectionRules.dragging(selection, drag.from) else emptySet()
    var menuPage by remember { mutableStateOf<Int?>(null) }
    var menuOffset by remember { mutableStateOf(IntOffset.Zero) }

    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        val useGrid = gridView && maxWidth >= 196.dp
        val columns = if (useGrid) 2 else 1
        LaunchedEffect(current, useGrid) {
            val rowIdx = current / columns
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == rowIdx }
            if (!visible && tab.pageCount > 0) listState.scrollToItem(rowIdx)
        }
        PageThumbnailLazyList(
            tab = tab,
            listState = listState,
            current = current,
            selection = selection,
            carriedSet = carriedSet,
            drag = drag,
            useGrid = useGrid,
            columns = columns,
            revision = revision,
            cache = cache,
            onSelectPage = onSelectPage,
            onDrop = { from, to ->
                val carried = PageSelectionRules.dragging(latestSelection, from)
                if (carried.size <= 1) latestMovePage(from, to) else latestMovePages(carried, to)
            },
            pageCount = { latestCount },
            onContextMenu = { page, offset -> menuPage = page; menuOffset = offset },
        )
        DesktopVerticalScrollbar(
            listState = listState,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
        if (drag.active) {
            DesktopPageDragGhost(tab, drag, revision, cache, carriedSet.size)
        }
        menuPage?.let { targetPage ->
            PageContextMenuPopup(
                targetPage = targetPage,
                pageCount = tab.pageCount,
                canPaste = canPastePages,
                offset = menuOffset,
                onDismiss = { menuPage = null },
                onInsertBefore = { onInsertPageBefore(targetPage) },
                onInsertAfter = { onInsertPage(targetPage) },
                onDuplicate = { onDuplicatePage(targetPage) },
                onOpenPageSetup = { onSelectPage(targetPage); onOpenPageSetup() },
                onManagePages = onManagePages,
                onMoveUp = { onMovePage(targetPage, targetPage - 1) },
                onMoveDown = { onMovePage(targetPage, targetPage + 1) },
                onCopy = { tab.pickedPages = PageSelection(setOf(targetPage), targetPage); onCopyPages() },
                onCut = { tab.pickedPages = PageSelection(setOf(targetPage), targetPage); onCutPages() },
                onPaste = onPastePages,
                onDelete = { onRemovePage(targetPage) },
            )
        }
    }
}

@Composable
private fun PageThumbnailLazyList(
    tab: DesktopTab,
    listState: LazyListState,
    current: Int,
    selection: PageSelection,
    carriedSet: Set<Int>,
    drag: PageDragHandle,
    useGrid: Boolean,
    columns: Int,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    onSelectPage: (Int) -> Unit,
    onDrop: (Int, Int) -> Unit,
    pageCount: () -> Int,
    onContextMenu: (Int, IntOffset) -> Unit,
) {
    LazyColumn(
        state = listState,
        userScrollEnabled = !drag.active,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(listState, drag, columns) {
                desktopPageListGesture(
                    listState = listState,
                    drag = drag,
                    columns = columns,
                    pageCount = pageCount,
                    onDrop = onDrop,
                )
            }
            .drawWithContent {
                drawContent()
                drawPageDropIndicator(listState, drag, useGrid)
            },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (useGrid) {
            val rowCount = (tab.pageCount + 1) / 2
            items(count = rowCount, key = { "grid_row_$it" }) { rowIdx ->
                PageGridRow(
                    tab = tab,
                    first = rowIdx * 2,
                    current = current,
                    selection = selection,
                    carriedSet = carriedSet,
                    revision = revision,
                    cache = cache,
                    onSelectPage = onSelectPage,
                    onContextMenu = onContextMenu,
                )
            }
        } else {
            items(count = tab.pageCount, key = { "page_$it" }) { index ->
                PageTile(
                    tab = tab,
                    index = index,
                    current = current,
                    picked = index in selection.pages,
                    multiSelected = selection.pages.size > 1,
                    dimmed = index in carriedSet,
                    gridMode = false,
                    revision = revision,
                    cache = cache,
                    onPick = { ctrl, shift ->
                        tab.pickedPages = PageSelectionRules.click(selection, index, ctrl, shift, tab.pageCount)
                        onSelectPage(index)
                    },
                    onContextMenu = { offset -> onContextMenu(index, offset) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawPageDropIndicator(
    listState: LazyListState,
    drag: PageDragHandle,
    useGrid: Boolean,
) {
    if (!drag.active || drag.target == drag.from) return
    val targetRow = if (useGrid) drag.target / 2 else drag.target
    val targetInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetRow } ?: return
    val pad = listState.layoutInfo.beforeContentPadding
    val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
    if (useGrid) {
        val isRight = (drag.target % 2) == 1
        val colW = (size.width - 20.dp.toPx() - 8.dp.toPx()) / 2f
        val x = if (isRight) {
            10.dp.toPx() + colW + 8.dp.toPx() - 4.dp.toPx()
        } else {
            10.dp.toPx() + colW + 4.dp.toPx()
        }
        val topY = (pad + targetInfo.offset).toFloat().coerceIn(0f, size.height)
        val botY = (pad + targetInfo.offset + targetInfo.size).toFloat().coerceIn(0f, size.height)
        drawLine(DesktopTheme.accent, Offset(x, topY), Offset(x, botY), linePx)
    } else {
        val rawY = if (drag.target > drag.from) {
            (pad + targetInfo.offset + targetInfo.size).toFloat()
        } else {
            (pad + targetInfo.offset).toFloat()
        }
        val maxY = (size.height - linePx / 2f).coerceAtLeast(linePx / 2f)
        val y = rawY.coerceIn(linePx / 2f, maxY)
        drawLine(DesktopTheme.accent, Offset(12.dp.toPx(), y), Offset(size.width - 12.dp.toPx(), y), linePx)
    }
}

@Composable
private fun PageGridRow(
    tab: DesktopTab,
    first: Int,
    current: Int,
    selection: PageSelection,
    carriedSet: Set<Int>,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    onSelectPage: (Int) -> Unit,
    onContextMenu: (Int, IntOffset) -> Unit,
) {
    val second = first + 1
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        PageTile(
            tab = tab,
            index = first,
            current = current,
            picked = first in selection.pages,
            multiSelected = selection.pages.size > 1,
            dimmed = first in carriedSet,
            gridMode = true,
            revision = revision,
            cache = cache,
            onPick = { ctrl, shift ->
                tab.pickedPages = PageSelectionRules.click(selection, first, ctrl, shift, tab.pageCount)
                onSelectPage(first)
            },
            onContextMenu = { offset -> onContextMenu(first, offset) },
            modifier = Modifier.weight(1f),
        )
        if (second < tab.pageCount) {
            PageTile(
                tab = tab,
                index = second,
                current = current,
                picked = second in selection.pages,
                multiSelected = selection.pages.size > 1,
                dimmed = second in carriedSet,
                gridMode = true,
                revision = revision,
                cache = cache,
                onPick = { ctrl, shift ->
                    tab.pickedPages = PageSelectionRules.click(selection, second, ctrl, shift, tab.pageCount)
                    onSelectPage(second)
                },
                onContextMenu = { offset -> onContextMenu(second, offset) },
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun PageContextMenuPopup(
    targetPage: Int,
    pageCount: Int,
    canPaste: Boolean,
    offset: IntOffset,
    onDismiss: () -> Unit,
    onInsertBefore: () -> Unit,
    onInsertAfter: () -> Unit,
    onDuplicate: () -> Unit,
    onOpenPageSetup: () -> Unit,
    onManagePages: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
) {
    val marginPx = with(LocalDensity.current) { DESKTOP_POPUP_MARGIN.roundToPx() }
    val provider = remember(offset, marginPx) { ClampedTabMenuProvider(offset, marginPx) }
    GlassPopup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = MenuSurface,
    ) {
        Column(
            Modifier
                .width(196.dp)
                .background(DesktopTheme.popupSurface, DesktopTheme.surfaceShape)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(DesktopTheme.popupInset),
        ) {
            MenuRow("Insert page before", onClick = { onDismiss(); onInsertBefore() })
            MenuRow("Insert page after", onClick = { onDismiss(); onInsertAfter() })
            MenuRow("Duplicate page", shortcut = "Ctrl+D", onClick = { onDismiss(); onDuplicate() })
            MenuDivider()
            MenuRow("Page setup…", onClick = { onDismiss(); onOpenPageSetup() })
            if (pageCount > 1) {
                MenuRow("Manage range…", onClick = { onDismiss(); onManagePages() })
            }
            MenuDivider()
            MenuRow("Move up", enabled = targetPage > 0, onClick = { onDismiss(); onMoveUp() })
            MenuRow("Move down", enabled = targetPage < pageCount - 1, onClick = { onDismiss(); onMoveDown() })
            MenuRow("Copy", shortcut = "Ctrl+C", onClick = { onDismiss(); onCopy() })
            MenuRow("Cut", shortcut = "Ctrl+X", enabled = pageCount > 1, onClick = { onDismiss(); onCut() })
            MenuRow("Paste", shortcut = "Ctrl+V", enabled = canPaste, onClick = { onDismiss(); onPaste() })
            MenuDivider()
            MenuRow("Delete page", shortcut = "Del", enabled = pageCount > 1, onClick = { onDismiss(); onDelete() })
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PageTile(
    tab: DesktopTab,
    index: Int,
    current: Int,
    picked: Boolean,
    multiSelected: Boolean,
    dimmed: Boolean,
    gridMode: Boolean,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    onPick: (Boolean, Boolean) -> Unit,
    onContextMenu: (IntOffset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = rememberThumbnail(tab, index, tab.hiddenOn(index), revision, cache)
    val page = remember(tab, index, revision) { runCatching { tab.document.page(index) }.getOrNull() }
    val rawAspect = if (page != null && page.width > 0.0) (page.height / page.width).toFloat() else 1.414f
    val isTallCropped = rawAspect > THUMB_MAX_ASPECT
    val cappedAspect = rawAspect.coerceIn(THUMB_MIN_ASPECT, THUMB_MAX_ASPECT)
    val ratio = 1f / cappedAspect
    val active = if (multiSelected) picked else (picked || index == current)
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    val latestContextMenu by rememberUpdatedState(onContextMenu)
    val density = LocalDensity.current

    val tileWidth = if (gridMode) {
        if (rawAspect < 1f) 88.dp else 74.dp
    } else {
        if (rawAspect < 1f) 146.dp else 104.dp
    }

    Column(
        modifier
            .graphicsLayer { alpha = if (dimmed) 0.28f else 1f }
            .hoverable(pointer)
            .pointerInput(index) {
                awaitEachGesture {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                        val change = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                        if (change != null) {
                            change.consume()
                            val x = change.position.x.roundToInt() + with(density) { 4.dp.roundToPx() }
                            val y = change.position.y.roundToInt()
                            latestContextMenu(IntOffset(x, y))
                        }
                    }
                }
            }
            .then(rememberSelectionTap(onPick))
            .semantics { contentDescription = "Page ${index + 1}" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val paperBorder = when {
            active -> 2.dp to DesktopTheme.accent
            hovered -> 1.dp to DesktopTheme.inkMuted
            else -> 1.dp to DesktopTheme.borderStrong.copy(alpha = 0.45f)
        }
        Box(
            Modifier
                .width(tileWidth)
                .aspectRatio(ratio)
                .shadow(2.dp)
                .background(DesktopTheme.previewPaper)
                .border(paperBorder.first, paperBorder.second)
                .clipToBounds(),
        ) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (isTallCropped) {
                TallPageCutIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(12.dp))
            }
        }
        Box(
            Modifier
                .height(16.dp)
                .background(if (active) DesktopTheme.accent else Color.Transparent, DesktopTheme.controlShape)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${index + 1}",
                color = if (active) DesktopTheme.onAccent else DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TallPageCutIndicator(modifier: Modifier) {
    val dashColor = DesktopTheme.inkMuted.copy(alpha = 0.7f)
    val fadeEnd = DesktopTheme.previewPaper.copy(alpha = 0.90f)
    Canvas(modifier) {
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, fadeEnd)),
        )
        drawLine(
            color = dashColor,
            start = Offset(0f, size.height - 1.dp.toPx()),
            end = Offset(size.width, size.height - 1.dp.toPx()),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f),
        )
    }
}

private suspend fun PointerInputScope.desktopPageListGesture(
    listState: LazyListState,
    drag: PageDragHandle,
    columns: Int,
    pageCount: () -> Int,
    onDrop: (Int, Int) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val count = pageCount()
        val pad = listState.layoutInfo.beforeContentPadding
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull {
            down.position.y >= pad + it.offset && down.position.y < pad + it.offset + it.size
        } ?: return@awaitEachGesture
        val rowW = size.width.toFloat().coerceAtLeast(1f)
        val col = if (columns > 1) (down.position.x / (rowW / columns)).toInt().coerceIn(0, columns - 1) else 0
        val index = if (columns > 1) item.index * columns + col else item.index
        if (index !in 0 until count) return@awaitEachGesture
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                    .firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (drag.active) {
                        val released = !change.isConsumed
                        change.consume()
                        if (released) drag.drop()?.let { (from, to) -> onDrop(from, to) }
                    }
                    break
                }
                val movedFar = kotlin.math.abs(change.position.y - down.position.y) > viewConfiguration.touchSlop ||
                    (columns > 1 && kotlin.math.abs(change.position.x - down.position.x) > viewConfiguration.touchSlop)
                if (!drag.active && movedFar) {
                    drag.start(
                        index = index,
                        offsetInRow = down.position.y - (pad + item.offset),
                        columns = columns,
                        pageCount = count,
                        startX = down.position.x,
                        rowWidth = rowW,
                    )
                    drag.moveBy(change.position.y - down.position.y, change.position.x - down.position.x)
                } else if (drag.active) {
                    val delta = change.positionChange()
                    drag.moveBy(delta.y, delta.x)
                }
                if (drag.active) change.consume()
            }
        } finally {
            drag.cancel()
        }
    }
}

@Composable
private fun DesktopPageDragGhost(
    tab: DesktopTab,
    drag: PageDragHandle,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    carriedCount: Int,
) {
    val from = drag.from
    if (from !in 0 until tab.pageCount) return
    val preview = rememberThumbnail(tab, from, tab.hiddenOn(from), revision, cache)
    val label = if (carriedCount > 1) "$carriedCount pages" else "${from + 1}"
    val maxGhostH = 148.dp
    Surface(
        shape = DesktopTheme.controlShape,
        color = DesktopTheme.popupSurface,
        shadowElevation = ReorderTokens.LIFT_ELEVATION_DP.dp,
        border = BorderStroke(1.dp, DesktopTheme.accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .offset { IntOffset(0, drag.carriedTop.roundToInt()) },
    ) {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = DesktopTheme.accent,
                style = DesktopTheme.numeric,
                modifier = Modifier.width(if (carriedCount > 1) 56.dp else 22.dp),
            )
            if (preview == null) {
                Box(Modifier.width(THUMB_WIDTH).height(72.dp).background(DesktopTheme.activeSlot))
            } else {
                val aspect = (preview.height.toFloat() / preview.width.toFloat()).coerceIn(THUMB_MIN_ASPECT, THUMB_MAX_ASPECT)
                Image(
                    bitmap = preview,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.width(THUMB_WIDTH).height((THUMB_WIDTH.value * aspect).dp.coerceAtMost(maxGhostH)),
                )
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
private fun rememberThumbnail(
    tab: DesktopTab,
    index: Int,
    hidden: Set<Int>,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
): ImageBitmap? {
    val cached = if (hidden.isEmpty()) cache[index] else null
    val slot = remember(tab, index) { mutableStateOf(cached) }
    LaunchedEffect(tab, index, hidden, revision) {
        val painted = withContext(THUMBNAIL_PAINT) { thumbnail(tab, index, THUMB_WIDTH.value, cache) }
        if (painted != null) slot.value = painted
    }
    return cached ?: slot.value
}
