package com.mobixournal.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.mobixournal.ui.theme.rememberChromeColor
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberGlassSurfaceColor

/**
 * Everything the [TabStrip] needs, bundled so [EditorScreen]'s parameter list stays readable.
 *
 * The tabs themselves live in `com.mobixournal.tabs` and are driven by the host activity — this is
 * only the flattened view of them the chrome draws.
 */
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
fun TabStrip(state: TabsUiState, modifier: Modifier = Modifier, borderless: Boolean = false) {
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
    // Keep "+" immediately after the last chip when the lane has room (weight fill = false), while
    // pinning it at the lane's right edge once tabs overflow horizontally.
    val transferLabels = tabTransferLabels(state.paneIndex, state.paneCount)
    val paneA11y = if (borderless && state.paneCount > 1) {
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
            .height(if (borderless) SPLIT_TAB_BAR_HEIGHT else TAB_STRIP_HEIGHT)
            .background(Color.Transparent)
            .then(paneA11y)
            // Focus the pane on the initial pass, before a chip, the "+" or the badge handles the
            // tap, so the action that follows (select, new, close) already belongs to this pane.
            .pointerInput(state.paneIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    state.onFocus()
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.paneCount > 1 && !borderless) {
            PaneBadge(number = state.paneIndex + 1, focused = state.focused, onClick = state.onFocus)
        }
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
                    borderless = borderless,
                    transferLabels = transferLabels,
                    onActiveBounds = { left, width -> activeBounds = left to width },
                )
            }
        }
        if (borderless) {
            BorderlessAddTabButton(focused = state.focused, onNew = state.onNew)
        } else {
            AddTabButton(isDark = isDark, onNew = state.onNew)
        }
    }
}

@Composable
private fun TabStripEntry(
    state: TabsUiState,
    reorder: ReorderListState,
    index: Int,
    title: String,
    borderless: Boolean,
    transferLabels: TabTransferLabels,
    onActiveBounds: (left: Float, width: Float) -> Unit,
) {
    ReorderableItemContainer(
        state = reorder,
        index = index,
        count = state.titles.size,
        axis = ReorderAxis.Horizontal,
        shape = if (borderless) CircleShape else RoundedCornerShape(TAB_CHIP_CORNER),
        liftedColor = Color.Transparent,
        restingColor = Color.Transparent,
        showLiftRim = false,
        showLiftShadow = false,
    ) {
        if (borderless) {
            BorderlessTabChip(
                title = title, dirty = state.unsaved.getOrElse(index) { false },
                dotColor = state.dotColors.getOrNull(index), selected = index == state.activeIndex,
                focused = state.focused, canReorder = state.titles.size > 1,
                onSelect = { state.onSelect(index) }, onClose = { state.onClose(index) },
                onMove = { state.onMove(index) }, onMirror = { state.onMirror(index) },
                onDragStart = { reorder.start(index) }, onDrag = { reorder.by(it) },
                onDragEnd = { reorder.drop(state.titles.size)?.let { to -> state.onReorder(index, to) } },
                onDragCancel = { reorder.cancel() }, transferLabels = transferLabels,
                onBounds = onActiveBounds,
            )
        } else {
            TabChip(
                title = title, dirty = state.unsaved.getOrElse(index) { false },
                dotColor = state.dotColors.getOrNull(index), selected = index == state.activeIndex,
                canReorder = state.titles.size > 1,
                onSelect = { state.onSelect(index) }, onClose = { state.onClose(index) },
                onMove = { state.onMove(index) }, onMirror = { state.onMirror(index) },
                onDragStart = { reorder.start(index) }, onDrag = { reorder.by(it) },
                onDragEnd = { reorder.drop(state.titles.size)?.let { to -> state.onReorder(index, to) } },
                onDragCancel = { reorder.cancel() }, transferLabels = transferLabels,
                onBounds = onActiveBounds,
            )
        }
    }
}

@Composable
private fun BorderlessAddTabButton(focused: Boolean, onNew: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.onSurfaceVariant,
        animationSpec = tween(DesignTokens.FADE_TRANSITION_MS),
        label = "SplitAddTint",
    )
    Box(
        modifier = Modifier
            .padding(start = 2.dp, end = 6.dp)
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onNew),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            ChromeGlyph.ADD.imageVector(),
            contentDescription = "New document",
            modifier = Modifier.size(16.dp),
            tint = tint,
        )
    }
}

@Composable
private fun BorderlessTabChip(
    title: String,
    dotColor: Int?,
    dirty: Boolean,
    selected: Boolean,
    focused: Boolean,
    canReorder: Boolean,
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
    val isDark = chromeIsDark()
    val chromeInk = rememberChromeInk()
    var menuOpen by remember { mutableStateOf(false) }
    val fillTarget = when {
        selected && focused -> chromeInk.copy(alpha = if (isDark) 0.09f else 0.065f)
        selected -> chromeInk.copy(alpha = if (isDark) 0.045f else 0.03f)
        else -> Color.Transparent
    }
    val textTarget = when {
        selected && focused -> colors.onSurface
        selected -> colors.onSurfaceVariant
        else -> colors.onSurfaceVariant.copy(alpha = 0.72f)
    }
    val fill by animateColorAsState(fillTarget, tween(DesignTokens.FADE_TRANSITION_MS), label = "SplitTabFill")
    val ink by animateColorAsState(textTarget, tween(DesignTokens.FADE_TRANSITION_MS), label = "SplitTabInk")
    val indicatorAlpha by animateFloatAsState(
        if (selected && focused) 1f else 0f,
        tween(DesignTokens.FADE_TRANSITION_MS),
        label = "SplitTabIndicator",
    )
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .height(26.dp)
            .onGloballyPositioned { if (selected) onBounds(it.positionInParent().x, it.size.width.toFloat()) }
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onSelect)
            .tabChipReorderOrMenu(canReorder, onDragStart, onDrag, onDragEnd, onDragCancel) { menuOpen = true },
        contentAlignment = Alignment.Center,
    ) {
        TabChipMenu(menuOpen, { menuOpen = false }, transferLabels, onMove, onMirror)
        Row(modifier = Modifier.padding(start = 10.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dotColor != null) {
                Box(Modifier.padding(end = 6.dp).size(TAB_DOT_SIZE).clip(CircleShape).background(Color(dotColor)))
            }
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected && focused) FontWeight.Medium else FontWeight.Normal,
                color = ink,
                modifier = Modifier.widthIn(max = 132.dp),
            )
            if (dirty) {
                val dotTint = if (focused) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.55f)
                Box(Modifier.padding(start = 5.dp).size(TAB_DIRTY_DOT).clip(CircleShape).background(dotTint))
            }
            TabCloseButton(title = title, selected = selected && focused, onClose = onClose, targetSize = 24.dp, iconSize = 13.dp)
        }
        if (indicatorAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
                    .size(width = 18.dp, height = 2.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = indicatorAlpha)),
            )
        }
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
private fun AddTabButton(isDark: Boolean, onNew: () -> Unit) {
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
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * The pane's number, at the head of its strip, in split view: filled with the accent when this is
 * the pane the tools drive and hairline-outlined when it is the other one. It is the strip's answer
 * to "which half am I editing?" — the top bar and the rail are shared, so without it the only cue
 * was a tab row that silently swapped documents when the other canvas was touched.
 *
 * Tapping it focuses the pane, which is the same thing touching its canvas does.
 */
@Composable
private fun PaneBadge(number: Int, focused: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = if (focused) colors.onPrimary else colors.onSurfaceVariant
    Box(
        modifier = Modifier
            .padding(start = 8.dp, end = 2.dp)
            .size(TAB_PANE_BADGE)
            .clip(CircleShape)
            .background(if (focused) colors.primary else Color.Transparent)
            .then(
                if (focused) Modifier
                else Modifier.border(1.dp, colors.outlineVariant, CircleShape),
            )
            .clickable(onClick = onClick)
            .semantics {
                contentDescription =
                    if (focused) "Pane $number, focused" else "Pane $number, tap to focus"
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$number",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = ink,
        )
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
    canReorder: Boolean,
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
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = TAB_CHIP_VERTICAL_PADDING)
            .heightIn(min = TAB_TOUCH_TARGET)
            .onGloballyPositioned {
                if (selected) onBounds(it.positionInParent().x, it.size.width.toFloat())
            }
            .tabChipInteractions(selected, onSelect)
            .tabChipReorderOrMenu(canReorder, onDragStart, onDrag, onDragEnd, onDragCancel) { menuOpen = true }
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabChipMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            labels = transferLabels,
            onMove = onMove,
            onMirror = onMirror,
        )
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
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 64.dp, max = 180.dp),
        )
        if (dirty) {
            // An **unsaved edit**, the same one readout the window wears on its strip: a single accent dot
            // beside the label, gone the moment the file holds everything on the page. Not a control — the
            // clickable thing beside it is the close glyph — so it has no hover, focus or disabled state
            // (`docs/interface-contract.md` §6).
            Box(Modifier.padding(start = 6.dp).size(TAB_DIRTY_DOT).clip(CircleShape).background(colors.primary))
        }
        TabCloseButton(title = title, selected = selected, onClose = onClose)
    }
}

@Composable
private fun Modifier.tabChipInteractions(
    selected: Boolean,
    onSelect: () -> Unit,
): Modifier {
    val isDark = chromeIsDark()
    val shape = RoundedCornerShape(TAB_CHIP_CORNER)
    val glassColor = rememberGlassSurfaceColor()
    val hairlineColor = com.mobixournal.ui.theme.ModernTheme.hairlineBorder(isDark)
    val background = if (selected) {
        glassColor
    } else {
        glassColor.copy(alpha = if (isDark) 0.45f else 0.6f)
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    } else {
        hairlineColor
    }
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
    onMove: () -> Unit,
    onMirror: () -> Unit,
) {
    ToolbarMenu(expanded = expanded, onDismissRequest = onDismiss, fill = com.mobixournal.ui.theme.rememberPopupPanelColor()) {
        DropdownMenuItem(
            text = { Text(labels.move) },
            onClick = { onDismiss(); onMove() },
        )
        DropdownMenuItem(
            text = { Text(labels.mirror) },
            onClick = { onDismiss(); onMirror() },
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

/** The pane badge at the head of a split strip: a number that still fits the 38dp row. */
private val TAB_PANE_BADGE = 20.dp

/**
 * The strip's tap-target size. Below Material's 48dp minimum on purpose: the strip is deliberately
 * compact so it steals as little canvas as it can, and every target here is a wide chip or an icon
 * with clear space around it rather than a dense cluster.
 */
private val TAB_TOUCH_TARGET = 36.dp

/** The close/new icon glyphs, scaled to sit inside the compact [TAB_TOUCH_TARGET]. */
private val TAB_CLOSE_ICON = 16.dp
private val TAB_NEW_ICON = 18.dp

/** Vertical breathing room above and below each chip. */
private val TAB_CHIP_VERTICAL_PADDING = 3.dp

/** The strip's height: a touch target's worth of tab, trimmed by two dp so the band stays slim. */
private val TAB_STRIP_HEIGHT = TAB_TOUCH_TARGET + TAB_CHIP_VERTICAL_PADDING * 2 - 4.dp

/** Corner of a tab chip — rounded enough to read as a pill, square enough to pack several. */
private val TAB_CHIP_CORNER = 14.dp
