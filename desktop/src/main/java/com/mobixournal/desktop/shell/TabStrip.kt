package com.mobixournal.desktop.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.zIndex
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.rememberDesktopReorderGlide
import com.mobixournal.desktop.tools.DESKTOP_POPUP_MARGIN
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.hoverFill
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Flush 28 dp editor document tab strip (Hierarchy B):
 * - Strip sits on [DesktopTheme.sidebarBand] with a `1 dp` bottom seam; the active tab fuses into
 *   [DesktopTheme.desk] with no bottom border and a `2 dp` top [DesktopTheme.accent] bar.
 * - Adaptive width (`96..196 dp`), file-type icon, shared dirty-dot / close-`×` right slot,
 *   middle-click close, horizontal mouse-wheel scrolling with overflow cue, focus-loss rename commit,
 *   and clamped context menu. Always visible even when one tab is open.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TabStrip(
    tabs: DesktopTabs,
    onActivate: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
    paneFocused: Boolean = true,
    splitActive: Boolean = false,
    mirrorColors: Map<String, Int> = emptyMap(),
    onCloseOthers: (Int) -> Unit = {},
    onSaveTab: (Int) -> Unit = {},
    onSaveAsTab: (Int) -> Unit = {},
    onExportPdfTab: (Int) -> Unit = {},
    onOpenInSplit: ((Int) -> Unit)? = null,
    onMoveToOtherPane: ((Int) -> Unit)? = null,
    onMirrorInSplit: ((Int) -> Unit)? = null,
) {
    val widths = remember { mutableMapOf<String, Float>() }
    var renamingKey by remember { mutableStateOf<String?>(null) }
    var contextMenuKey by remember { mutableStateOf<String?>(null) }
    var contextMenuOffset by remember { mutableStateOf(IntOffset.Zero) }
    var dragFrom by remember { mutableStateOf(-1) }
    var dragX by remember { mutableStateOf(0f) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun currentLanding(): Int {
        if (dragFrom < 0) return -1
        val sizes = tabs.all.map { (widths[it.key] ?: TAB_FALLBACK_PX).roundToInt() }
        return ReorderMath.dropTarget(dragFrom, dragX, sizes, TAB_FALLBACK_PX.roundToInt(), tabs.all.size)
    }
    val landing = currentLanding()
    val carriedWidth = if (dragFrom in tabs.all.indices) {
        widths[tabs.all[dragFrom].key] ?: TAB_FALLBACK_PX
    } else TAB_FALLBACK_PX

    Row(modifier.height(TAB_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    val delta = event.changes.firstOrNull()?.scrollDelta ?: return@onPointerEvent
                    val px = (if (delta.x != 0f) delta.x else delta.y) * 48f
                    if (scroll.maxValue > 0) {
                        scope.launch { scroll.scrollTo((scroll.value + px).roundToInt().coerceIn(0, scroll.maxValue)) }
                    }
                },
        ) {
            Row(
                Modifier.horizontalScroll(scroll, enabled = dragFrom < 0),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.all.forEachIndexed { index, tab ->
                    val carried = dragFrom == index
                    val shift = if (dragFrom >= 0) ReorderMath.neighborShift(index, dragFrom, landing, carriedWidth) else 0f
                    TabItem(
                        tab = tab, hasStartBorder = index > 0, active = index == tabs.activeIndex, paneFocused = paneFocused,
                        splitActive = splitActive, mirrorColorArgb = mirrorColors[tab.key], activeDrag = dragFrom >= 0, dragging = carried,
                        landing = dragFrom >= 0 && !carried && landing == index, landingAfter = landing > dragFrom,
                        dragOffset = if (carried) dragX else 0f, neighborShift = shift, renaming = renamingKey == tab.key,
                        onMeasure = { widths[tab.key] = it }, onActivate = { onActivate(index) },
                        onRename = { renamingKey = tab.key }, onRenameDone = { renamingKey = null }, onClose = { onClose(index) },
                        contextMenuOpen = contextMenuKey == tab.key, contextMenuOffset = contextMenuOffset,
                        onOpenContextMenu = { offset -> contextMenuKey = tab.key; contextMenuOffset = offset },
                        onDismissContextMenu = { contextMenuKey = null },
                        contextActions = TabContextActions(
                            onClose = { onClose(index) }, onCloseOthers = { onCloseOthers(index) },
                            onRename = { renamingKey = tab.key }, onSave = { onSaveTab(index) },
                            onSaveAs = { onSaveAsTab(index) }, onExportPdf = { onExportPdfTab(index) },
                            onCopyPath = { copyTabPath(tab) },
                            onOpenInSplit = onOpenInSplit?.let { cb -> { cb(index) } },
                            onMoveToOtherPane = onMoveToOtherPane?.let { cb -> { cb(index) } },
                            onMirrorInSplit = onMirrorInSplit?.let { cb -> { cb(index) } },
                        ),
                        tabCount = tabs.size,
                        onDragStart = { dragFrom = index; dragX = 0f }, onDrag = { dragX += it },
                        onDragEnd = {
                            val to = currentLanding()
                            if (dragFrom >= 0 && to != dragFrom) onMove(dragFrom, to)
                            dragFrom = -1; dragX = 0f
                        },
                        onDragCancel = { dragFrom = -1; dragX = 0f },
                    )
                }
            }
            TabStripOverflowThumb(scroll, Modifier.matchParentSize())
        }
        AddTabButton(onNew)
    }
}

@Composable
private fun TabStripOverflowThumb(scroll: ScrollState, modifier: Modifier) {
    if (scroll.maxValue !in 1 until Int.MAX_VALUE) return
    Canvas(modifier) {
        val total = scroll.maxValue + scroll.viewportSize
        if (total > 0) {
            val barH = 2.dp.toPx()
            val thumbW = size.width * scroll.viewportSize / total
            val thumbX = (size.width - thumbW) * (scroll.value.toFloat() / scroll.maxValue)
            drawRect(DesktopTheme.inkMuted.copy(alpha = 0.5f), Offset(thumbX, size.height - barH), Size(thumbW, barH))
        }
    }
}

@Composable
private fun TabItem(
    tab: DesktopTab,
    hasStartBorder: Boolean,
    active: Boolean,
    paneFocused: Boolean = true,
    splitActive: Boolean = false,
    mirrorColorArgb: Int? = null,
    activeDrag: Boolean,
    dragging: Boolean,
    landing: Boolean,
    landingAfter: Boolean,
    dragOffset: Float,
    neighborShift: Float,
    renaming: Boolean,
    onMeasure: (Float) -> Unit,
    onActivate: () -> Unit,
    onRename: () -> Unit,
    onRenameDone: () -> Unit,
    onClose: () -> Unit,
    contextMenuOpen: Boolean = false,
    contextMenuOffset: IntOffset = IntOffset.Zero,
    onOpenContextMenu: (IntOffset) -> Unit = {},
    onDismissContextMenu: () -> Unit = {},
    contextActions: TabContextActions = TabContextActions(),
    tabCount: Int = 1,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    val density = LocalDensity.current
    val isPdfBacked = tab.document.container == DesktopContainer.MOBIX && tab.file.extension.equals("pdf", ignoreCase = true)

    Box(
        Modifier.tabItemReorderModifier(
            tabKey = tab.key,
            hasStartBorder = hasStartBorder,
            active = active,
            paneFocused = paneFocused,
            activeDrag = activeDrag,
            dragging = dragging,
            landing = landing,
            landingAfter = landingAfter,
            dragOffset = dragOffset,
            neighborShift = neighborShift,
            pointer = pointer,
            onMeasure = onMeasure,
            onActivate = onActivate,
            onClose = onClose,
            onRename = onRename,
            onContextMenu = onOpenContextMenu,
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel,
        ),
    ) {
        if (contextMenuOpen) {
            val marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() }
            val provider = remember(contextMenuOffset, marginPx) {
                ClampedTabMenuProvider(contextMenuOffset, marginPx)
            }
            GlassPopup(
                popupPositionProvider = provider,
                onDismissRequest = onDismissContextMenu,
                properties = MenuSurface,
            ) {
                TabContextMenuPanel(
                    tab = tab,
                    tabCount = tabCount,
                    actions = contextActions,
                    onDismiss = onDismissContextMenu,
                    splitActive = splitActive,
                )
            }
        }
        TabItemContent(tab, active, paneFocused, isPdfBacked, mirrorColorArgb, renaming, hovered, onRenameDone, onClose)
    }
}

@Composable
private fun TabItemContent(
    tab: DesktopTab,
    active: Boolean,
    paneFocused: Boolean,
    isPdfBacked: Boolean,
    mirrorColorArgb: Int?,
    renaming: Boolean,
    hovered: Boolean,
    onRenameDone: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxHeight().padding(start = 10.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!renaming) {
            if (mirrorColorArgb != null) {
                Box(Modifier.size(DIRTY_DOT_DP.dp).background(Color(mirrorColorArgb), CircleShape))
                Spacer(Modifier.width(5.dp))
            }
            Canvas(Modifier.size(13.dp)) {
                drawDesktopChromeGlyph(
                    if (isPdfBacked) DesktopChromeGlyph.PDF else DesktopChromeGlyph.DESCRIPTION,
                    when {
                        isPdfBacked -> DesktopTheme.documentRed
                        active && paneFocused -> DesktopTheme.inkSecondary
                        else -> DesktopTheme.inkMuted
                    },
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        if (renaming) {
            TabRenameField(tab, onDone = onRenameDone)
        } else {
            Text(
                text = tab.title,
                color = when {
                    active && paneFocused -> DesktopTheme.ink
                    active -> DesktopTheme.inkSecondary
                    else -> DesktopTheme.inkMuted
                },
                style = DesktopTheme.tab,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.width(6.dp))
        TabRightSlot(dirty = tab.isDirty, active = active, hovered = hovered, onClose = onClose)
    }
}

@Composable
private fun TabRightSlot(dirty: Boolean, active: Boolean, hovered: Boolean, onClose: () -> Unit) {
    Box(Modifier.size(CLOSE_BUTTON), contentAlignment = Alignment.Center) {
        when {
            hovered || (active && !dirty) -> CloseTabButton(onClose)
            dirty -> Box(Modifier.size(DIRTY_DOT_DP.dp).background(DesktopTheme.accent, CircleShape))
        }
    }
}

@Composable
private fun Modifier.tabItemReorderModifier(
    tabKey: String,
    hasStartBorder: Boolean,
    active: Boolean,
    paneFocused: Boolean,
    activeDrag: Boolean,
    dragging: Boolean,
    landing: Boolean,
    landingAfter: Boolean,
    dragOffset: Float,
    neighborShift: Float,
    pointer: MutableInteractionSource,
    onMeasure: (Float) -> Unit,
    onActivate: () -> Unit,
    onClose: () -> Unit,
    onRename: () -> Unit,
    onContextMenu: (IntOffset) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
): Modifier {
    val springSpec = spring<Float>(
        dampingRatio = ReorderTokens.SPRING_DAMPING_RATIO,
        stiffness = ReorderTokens.SPRING_STIFFNESS,
    )
    val glide = rememberDesktopReorderGlide(activeDrag, dragging, neighborShift)
    val animScale by animateFloatAsState(if (dragging) ReorderTokens.HORIZONTAL_LIFT_SCALE else 1f, springSpec, label = "desktopTabScale")
    val liftScale = if (activeDrag) animScale else 1f
    val latestActivate by rememberUpdatedState(onActivate)
    val latestClose by rememberUpdatedState(onClose)
    val latestRename by rememberUpdatedState(onRename)
    val latestContextMenu by rememberUpdatedState(onContextMenu)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDragEnd by rememberUpdatedState(onDragEnd)
    val latestDragCancel by rememberUpdatedState(onDragCancel)
    val accentColor = DesktopTheme.accent
    val unfocusedTopColor = DesktopTheme.borderSubtle
    val borderColor = DesktopTheme.seam
    val hairlineColor = DesktopTheme.toolbarSep

    return this
        .zIndex(if (dragging) 1f else 0f)
        .graphicsLayer {
            translationX = if (dragging) dragOffset else glide
            scaleX = liftScale
            scaleY = liftScale
        }
        .onGloballyPositioned { onMeasure(it.size.width.toFloat()) }
        .height(TAB_HEIGHT)
        .widthIn(min = TAB_MIN_WIDTH, max = TAB_MAX_WIDTH)
        .clip(RectangleShape)
        .background(if (active || dragging) DesktopTheme.desk else Color.Transparent, RectangleShape)
        .then(
            if (dragging) Modifier.border(1.dp, accentColor.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA), RectangleShape)
            else Modifier,
        )
        .then(if (active || dragging) Modifier else Modifier.hoverFill(RectangleShape))
        .drawBehind {
            drawTabFrame(active, paneFocused, dragging, hasStartBorder, landing, landingAfter, accentColor, unfocusedTopColor, borderColor, hairlineColor)
        }
        .hoverable(pointer)
        .pointerInput(tabKey) {
            awaitEachGesture {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) return@awaitEachGesture
                val change = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                    ?: return@awaitEachGesture
                when {
                    event.buttons.isTertiaryPressed -> {
                        change.consume()
                        latestClose()
                    }
                    event.buttons.isSecondaryPressed -> {
                        change.consume()
                        latestContextMenu(IntOffset(change.position.x.roundToInt(), change.position.y.roundToInt()))
                    }
                }
            }
        }
        .pointerInput(tabKey) { detectTapGestures(onPress = { latestActivate() }, onDoubleTap = { latestRename() }) }
        .pointerInput(tabKey) {
            detectDragGestures(
                onDragStart = { latestDragStart() },
                onDragEnd = { latestDragEnd() },
                onDragCancel = { latestDragCancel() },
            ) { _, drag -> latestDrag(drag.x) }
        }
}

private fun DrawScope.drawTabFrame(
    active: Boolean,
    paneFocused: Boolean,
    dragging: Boolean,
    hasStartBorder: Boolean,
    landing: Boolean,
    landingAfter: Boolean,
    accentColor: Color,
    unfocusedTopColor: Color,
    borderColor: Color,
    hairlineColor: Color,
) {
    val stroke = 1.dp.toPx()
    if (active && !dragging) {
        if (paneFocused) {
            drawRect(accentColor, Offset(0f, 0f), Size(size.width, 2.dp.toPx()))
        } else {
            drawRect(unfocusedTopColor, Offset(0f, 0f), Size(size.width, stroke))
        }
        drawRect(borderColor, Offset(size.width - stroke, 0f), Size(stroke, size.height))
        if (hasStartBorder) {
            drawRect(borderColor, Offset(0f, 0f), Size(stroke, size.height))
        }
    } else if (!dragging) {
        drawRect(hairlineColor, Offset(size.width - stroke, 0f), Size(stroke, size.height))
    }
    if (landing) {
        val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
        val x = if (landingAfter) size.width - linePx else 0f
        drawRect(accentColor, Offset(x, 0f), Size(linePx, size.height))
    }
}

@Composable
private fun TabRenameField(tab: DesktopTab, onDone: () -> Unit) {
    var text by remember(tab) { mutableStateOf(tab.title) }
    var hadFocus by remember(tab) { mutableStateOf(false) }
    var committed by remember(tab) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun commit() {
        if (committed) return
        committed = true
        tab.title = text.trim().ifEmpty { tab.file.name }
        onDone()
    }

    DesktopTextField(
        value = text,
        onValueChange = { text = it },
        height = TAB_HEIGHT - 2.dp,
        modifier = Modifier
            .width(TAB_RENAME_WIDTH)
            .onFocusChanged {
                if (it.isFocused) hadFocus = true
                else if (hadFocus) commit()
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> { commit(); true }
                    Key.Escape -> { committed = true; onDone(); true }
                    else -> false
                }
            },
        focusRequester = focus,
        onSubmit = { commit() },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

internal class ClampedTabMenuProvider(
    private val localOffset: IntOffset,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val rawX = anchorBounds.left + localOffset.x
        val rawY = anchorBounds.top + localOffset.y
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
        return IntOffset(rawX.coerceIn(marginPx, maxX), rawY.coerceIn(marginPx, maxY))
    }
}

@Composable
private fun CloseTabButton(onClose: () -> Unit) {
    DesktopIconButton(
        description = "Close tab",
        onClick = onClose,
        size = CLOSE_BUTTON,
        shortcut = "Ctrl+W",
    ) {
        Canvas(Modifier.size(10.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.inkSecondary)
        }
    }
}

@Composable
private fun AddTabButton(onNew: () -> Unit) {
    DesktopIconButton(
        description = "New notebook",
        onClick = onNew,
        size = TAB_HEIGHT,
        shortcut = "Ctrl+N",
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.ADD, DesktopTheme.inkSecondary)
        }
    }
}

private val TAB_HEIGHT = 28.dp
private val TAB_MIN_WIDTH = 96.dp
private val TAB_MAX_WIDTH = 196.dp
private val TAB_RENAME_WIDTH = 128.dp
private val CLOSE_BUTTON = 18.dp
private const val TAB_FALLBACK_PX = 140f
private const val DIRTY_DOT_DP = 6
