package com.mobixournal.desktop.shell
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.glyph

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens
import com.mobixournal.desktop.settings.rememberDesktopReorderGlide
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import kotlin.math.roundToInt

/**
 * The open documents, as a strip inside the header band.
 *
 * The strip is the flat band's, not a row of glass chips (`docs/interface-contract.md` §1): a tab is 28 dp
 * tall on the 4 dp control corner, the document in front wears the panel tone with one hairline and a
 * **2 dp accent bar** under it, and a tab behind it is bare — it only answers the pointer with the band's
 * own hover step. A tab whose edits are not in the file yet carries a small accent dot beside its label,
 * and its close cross is always on screen; a resting tab reveals the cross under the pointer.
 *
 * **The tabs scroll, the `+` does not.** Long labels and many documents used to push the strip past the
 * band's edge, where the last tabs and the new-document button were clipped and unreachable: the list now
 * lives in a horizontal scroll that shares the band with the window, and the `+` stands outside it.
 *
 * A **double-click edits the label in place** through the window's own field, so the caret is the accent
 * one in both themes, and **dragging sideways reorders** — the dragged tab follows the pointer through a
 * live translation until it is dropped on its new place. Widths are measured per tab because that drag
 * needs to know how far one tab is.
 */
@Composable
fun TabStrip(
    tabs: DesktopTabs,
    onActivate: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
    onCloseOthers: (Int) -> Unit = {},
    onSaveTab: (Int) -> Unit = {},
    onSaveAsTab: (Int) -> Unit = {},
    onExportPdfTab: (Int) -> Unit = {},
) {
    val widths = remember { mutableMapOf<String, Float>() }
    var renamingKey by remember { mutableStateOf<String?>(null) }
    var contextMenuKey by remember { mutableStateOf<String?>(null) }
    var contextMenuOffset by remember { mutableStateOf(IntOffset.Zero) }
    var dragFrom by remember { mutableStateOf(-1) }
    var dragX by remember { mutableStateOf(0f) }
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
        // `fill = false`, so a strip of one tab keeps the `+` beside it instead of at the band's far end.
        Row(
            Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState(), enabled = dragFrom < 0),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.all.forEachIndexed { index, tab ->
                val carried = dragFrom == index
                val shift = if (dragFrom >= 0) {
                    ReorderMath.neighborShift(index, dragFrom, landing, carriedWidth)
                } else 0f
                TabItem(
                    tab = tab,
                    active = index == tabs.activeIndex,
                    activeDrag = dragFrom >= 0,
                    dragging = carried,
                    landing = dragFrom >= 0 && !carried && landing == index,
                    landingAfter = landing > dragFrom,
                    dragOffset = if (carried) dragX else 0f,
                    neighborShift = shift,
                    renaming = renamingKey == tab.key,
                    onMeasure = { widths[tab.key] = it },
                    onActivate = { onActivate(index) },
                    onRename = { renamingKey = tab.key },
                    onRenameDone = { renamingKey = null },
                    onClose = { onClose(index) },
                    contextMenuOpen = contextMenuKey == tab.key,
                    contextMenuOffset = contextMenuOffset,
                    onOpenContextMenu = { offset ->
                        contextMenuKey = tab.key
                        contextMenuOffset = offset
                    },
                    onDismissContextMenu = { contextMenuKey = null },
                    contextActions = TabContextActions(
                        onClose = { onClose(index) },
                        onCloseOthers = { onCloseOthers(index) },
                        onRename = { renamingKey = tab.key },
                        onSave = { onSaveTab(index) },
                        onSaveAs = { onSaveAsTab(index) },
                        onExportPdf = { onExportPdfTab(index) },
                        onCopyPath = { copyTabPath(tab) },
                    ),
                    tabCount = tabs.size,
                    onDragStart = { dragFrom = index; dragX = 0f },
                    onDrag = { dragX += it },
                    onDragEnd = {
                        val to = currentLanding()
                        if (dragFrom >= 0 && to != dragFrom) onMove(dragFrom, to)
                        dragFrom = -1
                        dragX = 0f
                    },
                    onDragCancel = { dragFrom = -1; dragX = 0f },
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        AddTabButton(onNew)
    }
}

/**
 * One tab: its label — or the field that renames it — the dirty dot and the close cross.
 *
 * The tab answers a **press** rather than a tap: it also offers a double-click (the rename), and
 * `detectTapGestures` would hold every single click for the double-tap timeout, which read as a ~300 ms
 * slow switch. The drag is a second pointer loop on the same box, so a sideways gesture reorders while a
 * click still opens the document.
 */
@Composable
private fun TabItem(
    tab: DesktopTab,
    active: Boolean,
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
    Box(
        Modifier
            .tabItemReorderModifier(
                tabKey = tab.key,
                active = active,
                activeDrag = activeDrag,
                dragging = dragging,
                landing = landing,
                landingAfter = landingAfter,
                dragOffset = dragOffset,
                neighborShift = neighborShift,
                pointer = pointer,
                onMeasure = onMeasure,
                onActivate = onActivate,
                onRename = onRename,
                onContextMenu = onOpenContextMenu,
                onDragStart = onDragStart,
                onDrag = onDrag,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel,
            ),
    ) {
        if (contextMenuOpen) {
            GlassPopup(
                offset = contextMenuOffset,
                onDismissRequest = onDismissContextMenu,
                properties = MenuSurface,
            ) {
                TabContextMenuPanel(
                    tab = tab,
                    tabCount = tabCount,
                    actions = contextActions,
                    onDismiss = onDismissContextMenu,
                )
            }
        }
        Row(
            Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (renaming) {
                TabRenameField(tab, onDone = onRenameDone)
            } else {
                Text(
                    text = tab.title,
                    color = if (active) DesktopTheme.ink else DesktopTheme.inkSecondary,
                    style = DesktopTheme.tab,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (tab.isDirty) {
                // An **unsaved edit**: one accent dot beside the label, absent when the file holds
                // everything on the page. It is not a control, so it carries no state of its own.
                Spacer(Modifier.width(6.dp))
                Box(Modifier.size(DIRTY_DOT_DP.dp).background(DesktopTheme.accent, CircleShape))
            }
            Spacer(Modifier.weight(1f))
            // Always there on the document in front and on a tab with unsaved work; a resting tab offers
            // it only while the pointer is on it, so a row of tabs is not a row of crosses.
            if (active || tab.isDirty || hovered) CloseTabButton(onClose)
        }
    }
}

/** The label, edited in place: Enter commits, Escape abandons, an empty label falls back to the file. */
@Composable
private fun Modifier.tabItemReorderModifier(
    tabKey: String,
    active: Boolean,
    activeDrag: Boolean,
    dragging: Boolean,
    landing: Boolean,
    landingAfter: Boolean,
    dragOffset: Float,
    neighborShift: Float,
    pointer: MutableInteractionSource,
    onMeasure: (Float) -> Unit,
    onActivate: () -> Unit,
    onRename: () -> Unit,
    onContextMenu: (IntOffset) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
): Modifier {
    val shape = DesktopTheme.controlShape
    val springSpec = spring<Float>(
        dampingRatio = ReorderTokens.SPRING_DAMPING_RATIO,
        stiffness = ReorderTokens.SPRING_STIFFNESS,
    )
    val glide = rememberDesktopReorderGlide(activeDrag, dragging, neighborShift)
    val animScale by animateFloatAsState(if (dragging) ReorderTokens.HORIZONTAL_LIFT_SCALE else 1f, springSpec, label = "desktopTabScale")
    val liftScale = if (activeDrag) animScale else 1f
    val latestActivate by rememberUpdatedState(onActivate)
    val latestRename by rememberUpdatedState(onRename)
    val latestContextMenu by rememberUpdatedState(onContextMenu)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDragEnd by rememberUpdatedState(onDragEnd)
    val latestDragCancel by rememberUpdatedState(onDragCancel)
    return this
        .zIndex(if (dragging) 1f else 0f)
        .graphicsLayer {
            translationX = if (dragging) dragOffset else glide
            scaleX = liftScale
            scaleY = liftScale
        }
        .onGloballyPositioned { onMeasure(it.size.width.toFloat()) }
        .padding(end = TAB_GAP)
        .height(TAB_HEIGHT)
        .widthIn(min = TAB_MIN_WIDTH, max = TAB_MAX_WIDTH)
        .clip(shape)
        .background(
            when {
                active || dragging -> DesktopTheme.tabActive
                else -> Color.Transparent
            },
            shape,
        )
        .then(
            if (dragging) Modifier.border(1.dp, DesktopTheme.accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA), shape)
            else Modifier,
        )
        .then(if (active || dragging) Modifier else Modifier.hoverFill(shape))
        .drawBehind {
            if (active && !dragging) {
                val barH = 2.dp.toPx()
                drawRect(DesktopTheme.accent, Offset(0f, size.height - barH), Size(size.width, barH))
            }
            if (!landing) return@drawBehind
            val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
            val x = if (landingAfter) size.width - linePx else 0f
            drawRect(DesktopTheme.accent, Offset(x, 0f), Size(linePx, size.height))
        }
        .hoverable(pointer)
        .pointerInput(tabKey) {
            awaitEachGesture {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val isFreshSecondaryPress =
                    event.type == androidx.compose.ui.input.pointer.PointerEventType.Press &&
                        event.buttons.isSecondaryPressed &&
                        event.changes.any { it.pressed && !it.previousPressed }
                if (isFreshSecondaryPress) {
                    val change = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                        ?: return@awaitEachGesture
                    change.consume()
                    latestContextMenu(IntOffset(change.position.x.roundToInt(), change.position.y.roundToInt()))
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

@Composable
private fun TabRenameField(tab: DesktopTab, onDone: () -> Unit) {
    var text by remember(tab) { mutableStateOf(tab.title) }
    val focus = remember { FocusRequester() }

    fun commit() {
        tab.title = text.trim().ifEmpty { tab.file.name }
        onDone()
    }

    DesktopTextField(
        value = text,
        onValueChange = { text = it },
        height = TAB_HEIGHT,
        modifier = Modifier
            .width(TAB_RENAME_WIDTH)
            // The field's own keys, ahead of the text box: Enter is the commit, never a newline.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> {
                        commit()
                        true
                    }
                    Key.Escape -> {
                        onDone()
                        true
                    }
                    else -> false
                }
            },
        focusRequester = focus,
        onSubmit = { commit() },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** The tab's close cross: the catalogue's mark with its own tooltip and accelerator. */
@Composable
private fun CloseTabButton(onClose: () -> Unit) {
    DesktopIconButton(
        description = "Close tab",
        onClick = onClose,
        size = CLOSE_BUTTON,
        shortcut = "Ctrl+W",
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawChromeGlyph(ChromeGlyph.CLOSE, DesktopTheme.inkSecondary)
        }
    }
}

/** The `+`: another document, the same command the header's menu and `Ctrl+N` invoke. */
@Composable
private fun AddTabButton(onNew: () -> Unit) {
    DesktopIconButton(
        description = "New notebook",
        onClick = onNew,
        size = 28.dp,
        shortcut = "Ctrl+N",
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawChromeGlyph(ChromeGlyph.ADD, DesktopTheme.chromeInk)
        }
    }
}

/** A tab's own height: the flat band's control, not the capsule chip it used to wear. */
private val TAB_HEIGHT = 28.dp

/** How much a tab may shrink to, and how much of the band one long label may take. */
private val TAB_MIN_WIDTH = 100.dp
private val TAB_MAX_WIDTH = 180.dp

/** The field a rename happens in: one tab's width, minus the air its own controls need. */
private val TAB_RENAME_WIDTH = 120.dp

/** The air after a tab, so two tabs read as two objects and not as one split label. */
private val TAB_GAP = 4.dp

/** The close cross's own box: one step inside the tab it closes. */
private val CLOSE_BUTTON = 20.dp

/** Fallback width of a tab before its first layout pass has been measured. */
private const val TAB_FALLBACK_PX = 140f

/** The dirty dot's diameter: the smallest mark the strip can show and still be seen at arm's length. */
private const val DIRTY_DOT_DP = 6
