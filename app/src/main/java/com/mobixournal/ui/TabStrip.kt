package com.mobixournal.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import com.mobixournal.ui.theme.microColorSpec
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.TabChipBorderLight
import com.mobixournal.ui.theme.TabChipFillDark
import com.mobixournal.ui.theme.TabChipFillLight
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberGlassSurfaceColor

/**
 * Everything the [TabStrip] needs, bundled so [EditorScreen]'s parameter list stays readable.
 *
 * The tabs themselves live in `com.mobixournal.tabs` and are driven by the host activity — this is
 * only the flattened view of them the chrome draws.
 */
@Stable
data class TabsUiState(
    /** Tab titles in strip order (the file name, or "Untitled"). */
    val titles: List<String> = emptyList(),
    /** Sticky save format per tab, matching [titles] order. */
    val formats: List<com.mobixournal.format.SaveFormat> = emptyList(),
    /**
     * Per-tab "the file does not hold the newest strokes" — the window's dirty readout, so the same accent
     * dot sits beside the label on both shells.
     */
    val unsaved: List<Boolean> = emptyList(),
    /**
     * Whether the **Save** control of this pane has anything to do: the file is behind the page, or the
     * document has no file yet (and saving it asks where). The window's `DesktopTab.canSave`, in the same words,
     * so a reader who learns one shell reads the other.
     */
    val canSave: Boolean = false,
    /**
     * Per-tab dot colour (packed ARGB), or null for no dot — set only on tabs that are one of
     * several views of the *same* document, so duplicates are told apart from same-named files.
     * Same colour = same document. See `com.mobixournal.tabs.DocColors`.
     */
    val dotColors: List<Int?> = emptyList(),
    val activeIndex: Int = 0,
    /** Stable id of the active tab in this pane, used to dismiss stale pane-scoped editors on switch. */
    val activeTabId: String? = null,
    /**
     * 0-based pane this session belongs to, and how many panes are on screen. In split view the
     * header draws one strip per pane and each one carries a badge with its number, so a chip is
     * never mistaken for the other half's document.
     */
    val paneIndex: Int = 0,
    val paneCount: Int = 1,
    /** Whether this pane is the one the top bar and the rail drive. */
    val focused: Boolean = true,
    /** Make this pane the focused one — a touch anywhere on its strip does it. */
    val onFocus: () -> Unit = {},
    val onSelect: (Int) -> Unit = {},
    val onClose: (Int) -> Unit = {},
    val onNew: () -> Unit = {},
    /** Long-press action: hand this tab to the other pane, opening split view if it is closed. */
    val onMove: (Int) -> Unit = {},
    /** Long-press action: open a second copy of this tab in the other pane, keeping this one. */
    val onMirror: (Int) -> Unit = {},
    /** Drag action: the tab at the first index now sits at the second one. */
    val onReorder: (Int, Int) -> Unit = { _, _ -> },
    /**
     * The tab overview is opening: the live canvas is copied back into the showing tab, so its
     * preview isn't a stale snapshot taken at the last tab switch.
     */
    val onOverview: () -> Unit = {},
    /**
     * Rasterise the page tab [Int] is showing, [Int] pixels wide, and hand the bitmap to the callback
     * on the main thread — null if it can't be drawn. Asynchronous because a tab restored from a cold
     * start still has to be parsed (gzip + XML), which is far too slow to do in a tap.
     */
    val preview: (Int, Int, (Bitmap?) -> Unit) -> Unit = { _, _, done -> done(null) },
)

/**
 * The row of open documents above the editor. Selecting a tab swaps the whole document on the
 * canvas; the trailing "+" opens a fresh blank one.
 *
 * Always shown once a document is open — including the single-document case — so "new tab", "close"
 * and "switch" sit in the same place no matter how many documents are loaded. In split view an **empty
 * lane** still draws itself: its badge and its "+" are how the half that was just emptied is given a
 * document back. Only a session with nothing open and nowhere else to put a document draws nothing.
 */
@Composable
fun TabStrip(state: TabsUiState, modifier: Modifier = Modifier) {
    if (state.titles.isEmpty() && state.paneCount <= 1) return
    val scroll = rememberScrollState()
    // Where the selected chip sits inside the (scrollable) content, so a tab selected from elsewhere
    // is scrolled back into view instead of stranded.
    var activeBounds by remember { mutableStateOf(0f to 0f) }
    var viewportWidth by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(activeBounds, viewportWidth, scroll.maxValue) {
        val (left, width) = activeBounds
        if (viewportWidth <= 0f || width <= 0f) return@LaunchedEffect
        val target = when {
            left < scroll.value -> left
            left + width > scroll.value + viewportWidth -> left + width - viewportWidth
            else -> return@LaunchedEffect
        }
        scroll.animateScrollTo(target.toInt().coerceIn(0, scroll.maxValue))
    }
    val isDark = chromeIsDark()
    val isFocused = state.paneCount <= 1 || state.focused
    val compactWidth = state.paneCount > 1
    // Keep "+" immediately after the last chip when the lane has room (weight fill = false), while
    // pinning it at the lane's right edge once tabs overflow horizontally.
    val transferLabels = tabTransferLabels(state.paneIndex, state.paneCount)
    val paneA11y = if (state.paneCount > 1) {
        Modifier.semantics {
            contentDescription = if (state.focused) {
                "Pane ${state.paneIndex + 1}, focused"
            } else {
                "Pane ${state.paneIndex + 1}, tap to focus"
            }
        }
    } else Modifier
    Row(
        modifier = modifier
            .height(TAB_STRIP_HEIGHT)
            .background(Color.Transparent)
            .then(paneA11y)
            // Focus the pane on the initial pass, before a chip or the "+" handles the tap,
            // so the action that follows (select, new, close) already belongs to this pane.
            .pointerInput(state.paneIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    state.onFocus()
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val reorder = remember { ReorderListState() }
        LaunchedEffect(state.titles.size) { reorder.cancel() }
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxHeight()
                .onSizeChanged { viewportWidth = it.width.toFloat() }
                .horizontalScroll(scroll, enabled = reorder.from < 0),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.titles.forEachIndexed { index, title ->
                TabStripEntry(
                    state = state,
                    reorder = reorder,
                    index = index,
                    title = title,
                    focused = isFocused,
                    compactWidth = compactWidth,
                    transferLabels = transferLabels,
                    onActiveBounds = { left, width -> activeBounds = left to width },
                )
            }
        }
        AddTabButton(isDark = isDark, focused = isFocused, onNew = state.onNew)
    }
}

@Composable
private fun TabStripEntry(
    state: TabsUiState,
    reorder: ReorderListState,
    index: Int,
    title: String,
    focused: Boolean,
    compactWidth: Boolean,
    transferLabels: TabTransferLabels,
    onActiveBounds: (left: Float, width: Float) -> Unit,
) {
    ReorderableItemContainer(
        state = reorder,
        index = index,
        count = state.titles.size,
        axis = ReorderAxis.Horizontal,
        shape = RoundedCornerShape(TAB_CHIP_CORNER),
        liftedColor = Color.Transparent,
        restingColor = Color.Transparent,
        showLiftRim = false,
        showLiftShadow = false,
    ) {
        TabChip(
            title = title, dirty = state.unsaved.getOrElse(index) { false },
            dotColor = state.dotColors.getOrNull(index), selected = index == state.activeIndex,
            focused = focused, compactWidth = compactWidth, canReorder = state.titles.size > 1,
            paneIndex = state.paneIndex,
            onSelect = { state.onSelect(index) }, onClose = { state.onClose(index) },
            onMove = { state.onMove(index) }, onMirror = { state.onMirror(index) },
            onDragStart = { reorder.start(index) }, onDrag = { reorder.by(it) },
            onDragEnd = { reorder.drop(state.titles.size)?.let { to -> state.onReorder(index, to) } },
            onDragCancel = { reorder.cancel() }, transferLabels = transferLabels,
            onBounds = onActiveBounds,
        )
    }
}

@Composable
private fun Modifier.tabChipReorderOrMenu(
    canReorder: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onOpenMenu: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val latestCanReorder by rememberUpdatedState(canReorder)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDragEnd by rememberUpdatedState(onDragEnd)
    val latestDragCancel by rememberUpdatedState(onDragCancel)
    val latestOpenMenu by rememberUpdatedState(onOpenMenu)
    return pointerInput(Unit) {
        var moved = false
        var accumX = 0f
        detectDragGesturesAfterLongPress(
            onDragStart = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                moved = false; accumX = 0f
                if (latestCanReorder) latestDragStart() else latestOpenMenu()
            },
            onDrag = { change, amount ->
                if (!latestCanReorder) return@detectDragGesturesAfterLongPress
                change.consume()
                accumX += amount.x
                if (kotlin.math.abs(accumX) > viewConfiguration.touchSlop) moved = true
                latestDrag(amount.x)
            },
            onDragEnd = {
                if (!latestCanReorder) return@detectDragGesturesAfterLongPress
                if (moved) latestDragEnd() else { latestDragCancel(); latestOpenMenu() }
            },
            onDragCancel = { if (latestCanReorder) latestDragCancel() },
        )
    }
}

/** The strip's trailing "+", pinned outside the scrolling chips so it is always one tap away. */
@Composable
private fun AddTabButton(isDark: Boolean, focused: Boolean = true, onNew: () -> Unit) {
    val tint by animateColorAsState(
        targetValue = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = microColorSpec(DesignTokens.FADE_TRANSITION_MS),
        label = "AddTabTint",
    )
    Surface(
        shape = CircleShape,
        color = if (isDark) TabChipFillDark else TabChipFillLight,
        border = BorderStroke(1.dp, if (isDark) ModernTheme.hairlineBorder else TabChipBorderLight),
        modifier = Modifier.padding(start = 4.dp, end = 8.dp),
    ) {
        IconButton(onClick = onNew, modifier = Modifier.size(30.dp)) {
            Icon(
                ChromeGlyph.ADD.imageVector(),
                contentDescription = "New document",
                modifier = Modifier.size(TAB_NEW_ICON),
                tint = tint,
            )
        }
    }
}

/**
 * One tab: its (elided) title, and a close button offered on every tab, selected or not.
 *
 * A long press opens the pane menu — move this document to the other half of a split, or mirror a
 * second view of it there — so both live where the tab does rather than in the app bar. Horizontal
 * swipes pass through to the strip's scroll container so off-screen tabs remain reachable on narrow
 * screens. A [dotColor] marks a tab that is one of several views of one document.
 */
@Composable
private fun TabChip(
    title: String,
    dotColor: Int?,
    dirty: Boolean,
    selected: Boolean,
    focused: Boolean,
    compactWidth: Boolean,
    canReorder: Boolean,
    paneIndex: Int,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onMove: () -> Unit,
    onMirror: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    transferLabels: TabTransferLabels,
    onBounds: (left: Float, width: Float) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val activeAndFocused = selected && focused
    val textColor by animateColorAsState(
        targetValue = if (activeAndFocused) colors.onSurface else colors.onSurfaceVariant,
        animationSpec = microColorSpec(DesignTokens.FADE_TRANSITION_MS),
        label = "TabTextTint",
    )
    val dirtyTint by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f),
        animationSpec = microColorSpec(DesignTokens.FADE_TRANSITION_MS),
        label = "TabDirtyTint",
    )
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = TAB_CHIP_VERTICAL_PADDING)
            .onGloballyPositioned {
                if (selected) onBounds(it.positionInParent().x, it.size.width.toFloat())
            },
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = TAB_TOUCH_TARGET)
                .tabChipInteractions(selected = selected, focused = focused, onSelect = onSelect)
                .tabChipReorderOrMenu(canReorder, onDragStart, onDrag, onDragEnd, onDragCancel) { menuOpen = true }
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(TAB_DOT_SIZE)
                        .clip(CircleShape)
                        .background(Color(dotColor)),
                )
            }
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (activeAndFocused) FontWeight.Medium else FontWeight.Normal,
                color = textColor,
                modifier = Modifier.widthIn(min = if (compactWidth) 48.dp else 64.dp, max = if (compactWidth) 152.dp else 180.dp),
            )
            if (dirty) {
                // An **unsaved edit**, the same one readout the window wears on its strip: a single dot beside
                // the label, gone the moment the file holds everything on the page. Not a control (`docs/interface-contract.md` §6).
                Box(Modifier.padding(start = 6.dp).size(TAB_DIRTY_DOT).clip(CircleShape).background(dirtyTint))
            }
            TabCloseButton(title = title, selected = activeAndFocused, onClose = onClose)
        }
        // Anchored to the pill's outer Box rather than inside the padded Row so the menu aligns with
        // the chip's left edge instead of shifting right by the label inset.
        TabChipMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            labels = transferLabels,
            flipMoveArrow = paneIndex > 0,
            onMove = onMove,
            onMirror = onMirror,
        )
    }
}

@Composable
private fun Modifier.tabChipInteractions(
    selected: Boolean,
    focused: Boolean,
    onSelect: () -> Unit,
): Modifier {
    val isDark = chromeIsDark()
    val shape = RoundedCornerShape(TAB_CHIP_CORNER)
    val glassColor = rememberGlassSurfaceColor()
    val hairlineColor = com.mobixournal.ui.theme.ModernTheme.hairlineBorder(isDark)
    val bgTarget = when {
        selected && focused -> glassColor
        selected -> glassColor.copy(alpha = if (isDark) 0.72f else 0.85f)
        else -> glassColor.copy(alpha = if (isDark) 0.45f else 0.6f)
    }
    val borderTarget = if (selected && focused) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    } else {
        hairlineColor
    }
    val background by animateColorAsState(bgTarget, microColorSpec(DesignTokens.FADE_TRANSITION_MS), label = "TabBg")
    val borderColor by animateColorAsState(borderTarget, microColorSpec(DesignTokens.FADE_TRANSITION_MS), label = "TabBorder")
    return this
        .border(BorderStroke(1.dp, borderColor), shape)
        .clip(shape)
        .background(background)
        .clickable(onClick = onSelect)
}

@Composable
private fun TabChipMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    labels: TabTransferLabels,
    flipMoveArrow: Boolean,
    onMove: () -> Unit,
    onMirror: () -> Unit,
) {
    ToolbarMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        fill = ModernTheme.glassSurface(chromeIsDark()).copy(alpha = 1f),
        cornerRadius = TAB_MENU_CORNER,
        verticalGap = TAB_MENU_VERTICAL_GAP,
        tight = true,
    ) {
        TabChipMenuItem(
            glyph = ChromeGlyph.MOVE_TO_PANE,
            label = labels.move,
            flipHorizontal = flipMoveArrow,
            onClick = { onDismiss(); onMove() },
        )
        TabChipMenuItem(
            glyph = ChromeGlyph.MIRROR_PANE,
            label = labels.mirror,
            onClick = { onDismiss(); onMirror() },
        )
    }
}

@Composable
private fun TabChipMenuItem(
    glyph: ChromeGlyph,
    label: String,
    flipHorizontal: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 1.dp)
            .height(TAB_MENU_ROW_HEIGHT)
            .clip(RoundedCornerShape(TAB_MENU_ROW_CORNER))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = glyph.imageVector(),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier
                .size(TAB_MENU_ICON_SIZE)
                .then(if (flipHorizontal) Modifier.graphicsLayer { scaleX = -1f } else Modifier),
        )
        Text(
            text = label,
            maxLines = 1,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Normal,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun TabCloseButton(
    title: String,
    selected: Boolean,
    onClose: () -> Unit,
    targetSize: androidx.compose.ui.unit.Dp = TAB_TOUCH_TARGET,
    iconSize: androidx.compose.ui.unit.Dp = TAB_CLOSE_ICON,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        // Clip before the click: the close mark is a glyph in clear space, so its feedback is a circle of
        // the touch target rather than the square the target happens to be.
        modifier = Modifier.size(targetSize).clip(CircleShape).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            ChromeGlyph.CLOSE.imageVector(),
            contentDescription = "Close $title",
            modifier = Modifier.size(iconSize),
            tint = if (selected) colors.onSurface else colors.onSurfaceVariant,
        )
    }
}

/** The mirrored-document dot: big enough to read as a colour, small enough not to crowd the title. */
private val TAB_DOT_SIZE = 6.dp

/** The unsaved-edit dot: the window's `DIRTY_DOT_DP`, so the same mark sits beside the label on either shell. */
private val TAB_DIRTY_DOT = 6.dp

/**
 * The strip's tap-target size. Below Material's 48dp minimum on purpose: the strip is deliberately
 * compact so it steals as little canvas as it can, and every target here is a wide chip or an icon
 * with clear space around it rather than a dense cluster.
 */
private val TAB_TOUCH_TARGET = 36.dp

/** The close/new icon glyphs, scaled to sit inside the compact [TAB_TOUCH_TARGET]. */
private val TAB_CLOSE_ICON = 16.dp

/** Compact row metrics for the tab context menu. */
private val TAB_MENU_CORNER = 10.dp
private val TAB_MENU_VERTICAL_GAP = 6.dp
private val TAB_MENU_ROW_HEIGHT = 30.dp
private val TAB_MENU_ROW_CORNER = 7.dp
private val TAB_MENU_ICON_SIZE = 16.dp
private val TAB_NEW_ICON = 18.dp

/** Vertical breathing room above and below each chip. */
private val TAB_CHIP_VERTICAL_PADDING = 3.dp

/** The strip's height: a touch target's worth of tab, trimmed by two dp so the band stays slim. */
internal val TAB_STRIP_HEIGHT = TAB_TOUCH_TARGET + TAB_CHIP_VERTICAL_PADDING * 2 - 4.dp

/** Corner of a tab chip — rounded enough to read as a pill, square enough to pack several. */
private val TAB_CHIP_CORNER = 14.dp
