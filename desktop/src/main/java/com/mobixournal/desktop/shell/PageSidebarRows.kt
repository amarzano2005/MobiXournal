package com.mobixournal.desktop.shell

import com.mobixournal.desktop.navigation.PageDragHandle
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.sheet.PageSelection
import com.mobixournal.desktop.sheet.PageSelectionRules
import com.mobixournal.desktop.sheet.rememberSelectionTap
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.GroupHeading
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.ink.of

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderTokens
import com.mobixournal.format.model.Layer
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The **rows of the page sidebar** — the page thumbnails, the row that adds one, and the current page's
 * layers — split out of `PageSidebar.kt` so that file stays the lane's arrangement rather than its row
 * internals (`SourceStructureTest` keeps both under the ceiling).
 *
 * Every row here is a **control** in the window's grammar: the 4 dp [DesktopTheme.controlShape] corner and
 * [com.mobixournal.desktop.tools.hoverFill]'s single hover background, so a page, the `+` under it and a
 * layer answer the pointer in one language. A row that lights nothing is a row the reader has to guess is
 * clickable; a row that lights a capsule is a second material beside the flat band it stands on.
 */

/**
 * The page thumbnails and the row that adds one: the Pages view's own list, pulled out so [PageSidebar] reads
 * as the view it chooses and the sections under it, not as eight parameters of a row.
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
    onSelectPage: (Int) -> Unit,
    onRemovePage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onMovePages: (Set<Int>, Int) -> Unit,
    onInsertPage: (Int) -> Unit,
) {
    val latestCount by rememberUpdatedState(tab.pageCount)
    val latestSelection by rememberUpdatedState(selection)
    val latestMovePage by rememberUpdatedState(onMovePage)
    val latestMovePages by rememberUpdatedState(onMovePages)
    val carriedSet = if (drag.active) PageSelectionRules.dragging(selection, drag.from) else emptySet()

    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        LazyColumn(
            state = listState,
            userScrollEnabled = !drag.active,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(listState, drag) {
                    desktopPageListGesture(
                        listState = listState,
                        drag = drag,
                        pageCount = { latestCount },
                        onDrop = { from, to ->
                            val carried = PageSelectionRules.dragging(latestSelection, from)
                            if (carried.size <= 1) latestMovePage(from, to) else latestMovePages(carried, to)
                        },
                    )
                }
                .drawWithContent {
                    drawContent()
                    if (!drag.active || drag.target == drag.from) return@drawWithContent
                    val targetInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == drag.target }
                        ?: return@drawWithContent
                    val pad = listState.layoutInfo.beforeContentPadding
                    val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
                    val rawY = if (drag.target > drag.from) {
                        (pad + targetInfo.offset + targetInfo.size).toFloat()
                    } else {
                        (pad + targetInfo.offset).toFloat()
                    }
                    val maxY = (size.height - linePx / 2f).coerceAtLeast(linePx / 2f)
                    val y = rawY.coerceIn(linePx / 2f, maxY)
                    drawLine(DesktopTheme.accent, Offset(12.dp.toPx(), y), Offset(size.width - 12.dp.toPx(), y), linePx)
                },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(count = tab.pageCount) { index ->
                PageRow(
                    tab = tab,
                    index = index,
                    current = current,
                    picked = index in selection.pages,
                    dimmed = index in carriedSet,
                    revision = revision,
                    cache = cache,
                    onPick = { ctrl, shift ->
                        tab.pickedPages = PageSelectionRules.click(selection, index, ctrl, shift, tab.pageCount)
                        onSelectPage(index)
                    },
                    onRemovePage = onRemovePage,
                )
            }
            // The list's own `+`: a blank sheet where the pages end (`docs/desktop-workstation.md`).
            item { AddPageRow(onAdd = { onInsertPage(tab.pageCount) }) }
        }
        if (drag.active) {
            DesktopPageDragGhost(
                tab = tab,
                drag = drag,
                revision = revision,
                cache = cache,
                carriedCount = carriedSet.size,
            )
        }
    }
}

private suspend fun PointerInputScope.desktopPageListGesture(
    listState: LazyListState,
    drag: PageDragHandle,
    pageCount: () -> Int,
    onDrop: (Int, Int) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val pad = listState.layoutInfo.beforeContentPadding
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull {
            down.position.y >= pad + it.offset && down.position.y < pad + it.offset + it.size
        } ?: return@awaitEachGesture
        val index = item.index
        if (index !in 0 until pageCount()) return@awaitEachGesture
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
                if (!drag.active && kotlin.math.abs(change.position.y - down.position.y) > viewConfiguration.touchSlop) {
                    drag.start(index, down.position.y - (pad + item.offset))
                    drag.moveBy(change.position.y - down.position.y)
                } else if (drag.active) {
                    drag.moveBy(change.positionChange().y)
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
                val aspect = preview.height.toFloat() / preview.width.toFloat()
                Image(
                    bitmap = preview,
                    contentDescription = null,
                    modifier = Modifier.width(THUMB_WIDTH).height((THUMB_WIDTH.value * aspect).dp),
                )
            }
        }
    }
}

/**
 * One row of the page list: its number, the page itself, and its own delete.
 */
@Composable
private fun PageRow(
    tab: DesktopTab,
    index: Int,
    current: Int,
    picked: Boolean,
    dimmed: Boolean,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
    onPick: (Boolean, Boolean) -> Unit,
    onRemovePage: (Int) -> Unit,
) {
    val preview = rememberThumbnail(tab, index, tab.hiddenOn(index), revision, cache)
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    Row(
        Modifier
            .then(pageRowSurface(index, current, picked, dimmed))
            .hoverable(pointer)
            // The row is the target, padding included: a click on its air still picks the page, and the
            // keyboard decides whether it also extends the selection.
            .then(rememberSelectionTap(onPick))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PageThumbnail(preview = preview, index = index, current = current, picked = picked)
        Spacer(Modifier.weight(1f))
        // The row's own delete, shown on hover, selection, or the active page so long lists stay calm.
        if (hovered || picked || index == current) {
            PageRemoveGlyph(
                enabled = tab.pageCount > 1,
                label = "Remove page ${index + 1}",
                onRemove = { onRemovePage(index) },
            )
        } else {
            Spacer(Modifier.size(HEADER_CONTROL))
        }
    }
}

/**
 * The row's own surface: its fill for each state and the rim of a picked page — kept out of [PageRow]
 * so that function stays the row's content.
 */
@Composable
private fun pageRowSurface(
    index: Int,
    current: Int,
    picked: Boolean,
    dimmed: Boolean,
): Modifier {
    return Modifier
        .fillMaxWidth()
        .graphicsLayer { alpha = if (dimmed) 0.28f else 1f }
        .background(
            when {
                picked -> DesktopTheme.accent.copy(alpha = 0.18f)
                index == current -> DesktopTheme.accent.copy(alpha = 0.10f)
                else -> Color.Transparent
            },
            DesktopTheme.controlShape,
        )
        .hoverFill(DesktopTheme.controlShape, active = index == current || picked)
        .border(
            1.dp,
            when {
                picked -> DesktopTheme.accent
                index == current -> DesktopTheme.accent.copy(alpha = 0.55f)
                else -> Color.Transparent
            },
            DesktopTheme.controlShape,
        )
}

/** The row's number and its page: the picture, or the tone standing in for it until the lane paints one. */
@Composable
private fun PageThumbnail(preview: ImageBitmap?, index: Int, current: Int, picked: Boolean) {
    Text(
        text = "${index + 1}",
        color = if (picked || index == current) DesktopTheme.accent else DesktopTheme.inkMuted,
        style = DesktopTheme.numeric,
        modifier = Modifier.width(22.dp),
    )
    if (preview == null) {
        Box(Modifier.width(THUMB_WIDTH).height(72.dp).background(DesktopTheme.activeSlot))
    } else {
        val aspect = preview.height.toFloat() / preview.width.toFloat()
        Image(
            bitmap = preview,
            contentDescription = "Page ${index + 1}",
            modifier = Modifier.width(THUMB_WIDTH).height((THUMB_WIDTH.value * aspect).dp),
        )
    }
}

/**
 * A row's delete: the chrome's monoline close, on the row rather than in a menu.
 *
 * Muted until the row is hovered and inert on a one-page document (`enabled = false`), which is the
 * **disabled** state of `docs/interface-contract.md` §6 rather than a second, dimmer close glyph: an
 * unavailable action stays where the eye expects it and says so in tone.
 *
 * It is a real control ([clickable], role Button), not a tap gesture: the glyph is reachable with Tab, wears
 * the accent ring while it has the keyboard, and lights its own 4 dp square under the pointer instead of a
 * capsule the rest of the band does not have. Its box and mark are the inspector's close — the band's 28 dp
 * header command with the 14 dp cross — so the two lanes' × commands are one control, not two sizes.
 */
@Composable
private fun PageRemoveGlyph(enabled: Boolean, label: String, onRemove: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val owner = remember { Any() }
    val answer = rememberUpdatedState(onRemove)
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box(
        Modifier
            .size(HEADER_CONTROL)
            .hoverFill(DesktopTheme.controlShape, focused = focused)
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusControl(owner, it.isFocused)
            }
            .clickable(enabled = enabled, role = Role.Button) { answer.value() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp)) {
            drawChromeGlyph(ChromeGlyph.CLOSE, if (enabled) DesktopTheme.inkSecondary else DesktopTheme.inkMuted)
        }
    }
}

/**
 * The page list's **`+`**: one more blank sheet, after the last page.
 *
 * A row rather than a floating button: the list is the page's own surface, and a control that adds a page
 * belongs at the place the pages end — the same reason the tablet's page strip grows its last slot into a
 * `+` (`docs/desktop-workstation.md`). The glyph is the catalogue's `ADD`, the ink the chrome's.
 */
@Composable
private fun AddPageRow(onAdd: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(32.dp)
            .hoverFill(DesktopTheme.controlShape)
            .clickable { onAdd() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(14.dp)) {
            drawChromeGlyph(ChromeGlyph.ADD, DesktopTheme.inkSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Text("Add a page", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
    }
}

/** The current page's layers, topmost first — the order the eye reads a stack of ink in. */
@Composable
internal fun LayersSection(tab: DesktopTab) {
    val page = remember(tab, tab.page, tab.document.edits) {
        runCatching { tab.document.page(tab.page) }.getOrNull()
    }
    val layers = page?.layers.orEmpty()
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        GroupHeading("Layers")
        Spacer(Modifier.height(4.dp))
        if (layers.isEmpty()) {
            Text("No layers", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
        }
        for (index in layers.indices.reversed()) {
            val hidden = tab.isLayerHidden(tab.page, index)
            Row(
                Modifier
                    .fillMaxWidth()
                    .hoverFill(DesktopTheme.controlShape)
                    .clickable { tab.toggleLayer(tab.page, index) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LayerEye(hidden = hidden)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = layers[index].label(index),
                    // A hidden layer stays listed, in the muted ink: it is switched off, not gone.
                    color = if (hidden) DesktopTheme.inkMuted else DesktopTheme.ink,
                    style = DesktopTheme.label,
                )
            }
        }
    }
}

/**
 * The eye beside a layer's name: open when the layer is painted, struck through when it is not.
 *
 * Monoline like every other glyph in the window, and drawn rather than shipped as an icon: the chrome
 * has one stroke weight and one ink, and an image would be a second material in a 16 dp square.
 */
@Composable
private fun LayerEye(hidden: Boolean) {
    val ink = if (hidden) DesktopTheme.inkMuted else DesktopTheme.ink
    Canvas(Modifier.size(16.dp)) {
        // The phone's own eye, from the catalogue: the window used to draw a lid, a pupil and a slash,
        // and the two shells' layers list wore two different eyes for one state.
        drawChromeGlyph(if (hidden) ChromeGlyph.VISIBILITY_OFF else ChromeGlyph.VISIBILITY, ink)
    }
}

/**
 * One row's thumbnail, painted **off the UI thread** and handed over when it is ready.
 *
 * A thumbnail is a full software paint of the page — 29–39 ms on a dense sheet, measured — and it used to
 * run inside composition, so every quiet moment in a burst of writing or erasing paid for one on the frame
 * the window was drawing. The render now runs on [THUMBNAIL_PAINT], one at a time, and only the finished
 * bitmap reaches the UI thread; the row keeps the picture it already had until then, so a refresh never
 * blanks the sidebar.
 *
 * The slot is keyed on the **page**, not on [revision]: that is what keeps the old picture up across a
 * refresh. The effect re-runs on every key change (the hidden layers, the shell's deferred revision) and
 * only publishes a bitmap it actually got.
 */
@Composable
private fun rememberThumbnail(
    tab: DesktopTab,
    index: Int,
    hidden: Set<Int>,
    revision: Int,
    cache: MutableMap<Int, ImageBitmap>,
): ImageBitmap? {
    // A page already painted is **drawn in this frame**: the row used to start empty and wait for the
    // paint lane to hand back a bitmap it already had, so switching to a document whose thumbnails were
    // warm showed an empty list until the lane had gone round every row.
    val cached = if (hidden.isEmpty()) cache[index] else null
    val slot = remember(tab, index) { mutableStateOf(cached) }
    LaunchedEffect(tab, index, hidden, revision) {
        val painted = withContext(THUMBNAIL_PAINT) { thumbnail(tab, index, THUMB_WIDTH.value, cache) }
        if (painted != null) slot.value = painted
    }
    return cached ?: slot.value
}
