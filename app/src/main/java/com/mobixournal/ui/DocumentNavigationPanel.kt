package com.mobixournal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ContentsRowLayout
import com.mobixournal.design.DocumentNavigationLayout
import com.mobixournal.render.OutlineEdits
import com.mobixournal.render.PageManagePlans
import com.mobixournal.render.PdfOutlineSeeding
import com.mobixournal.ui.theme.PanelEdgeAir
import com.mobixournal.ui.theme.rememberChromeColor
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.smoothSectionTransform
import com.mobixournal.ui.theme.rememberGlassSurfaceColor

internal enum class NavigationTab(val label: String) { PAGES("Pages"), BOOKMARKS("Bookmarks") }

/** Selecting the other view opens it immediately; only selecting the already-open view closes it. */
internal fun EditorUiState.toggleNavigation(tab: NavigationTab) {
    pageListOpen = !pageListOpen || navigationTab != tab
    navigationTab = tab
    pageSelection = emptySet()
}

internal fun EditorUiState.closeNavigation() {
    pageListOpen = false
    pageSelection = emptySet()
}

/**
 * The navigation capsule's **bookmark half**: the ribbon in shared catalogue artwork, one named, selected
 * target beside the page list it shares the shell with ([NavigationCapsule]).
 *
 * Like its twin, **the ribbon wears the accent while the bookmark lane is up**, so the header and the lane
 * agree on which view is open, and it takes **no press indication**: the ripple only flashed beside the
 * accent that already marks the open state (the tool indicator's face sets the precedent).
 */
@Composable
internal fun BookmarkSegment(ui: EditorUiState) {
    val selected = ui.pageListOpen && ui.navigationTab == NavigationTab.BOOKMARKS
    val interaction = remember { MutableInteractionSource() }
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Box(
        modifier = Modifier
            .size(36.dp)
            .semantics {
                contentDescription = "Bookmarks"
                role = Role.Button
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(container)
                .clickable(interactionSource = interaction, indication = null) {
                    ui.toggleNavigation(NavigationTab.BOOKMARKS)
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                ChromeGlyph.BOOKMARK.imageVector(), null,
                tint = if (selected) MaterialTheme.colorScheme.primary else rememberChromeInk(),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The canvas stays composed at fixed Surface size while sliding chrome pushes animated insets. */
@Composable
internal fun DocumentNavigationWorkspace(
    ui: EditorUiState,
    pane: PaneState,
    railOnLeft: Boolean,
    toolbar: @Composable () -> Unit,
    canvas: @Composable (Modifier) -> Unit,
    modifier: Modifier,
    paneTabs: List<TabsUiState> = emptyList(),
    splitProgressProvider: () -> Float = { 0f },
) {
    BoxWithConstraints(modifier) {
        val compact = DocumentNavigationLayout.compact(maxWidth.value)
        val width = DocumentNavigationLayout.width(
            maxWidth.value, SideToolbarModernTotalWidth.value, ui.navigationTab == NavigationTab.BOOKMARKS,
        ).dp
        // Outside visibility: closing the navigator or changing its tab must not reset the document's list.
        val session = pane.navigationSessions.getOrPut(pane.navigationDocumentKey) { ContentsSession() }
        val laneOpen = ui.pageListOpen && !ui.fullPage
        val railOpen = !ui.fullPage
        val latestLaneOpen by rememberUpdatedState(laneOpen)
        val latestRailOpen by rememberUpdatedState(railOpen)
        val railProgress = animateFloatAsState(
            targetValue = if (railOpen) 1f else 0f,
            animationSpec = chromeSlideSpring(),
            label = "RailLaneChrome",
        )
        val laneProgress = animateFloatAsState(
            targetValue = if (laneOpen) 1f else 0f,
            animationSpec = chromeSlideSpring(),
            label = "SidebarLaneChrome",
        )
        val density = LocalDensity.current
        val railFullPx = with(density) { SideToolbarModernTotalWidth.toPx() }
        val laneFullPx = with(density) { width.toPx() }
        val docRowPx = with(density) { HEADER_DOC_ROW_HEIGHT.toPx() }
        val toolsRowPx = with(density) { HEADER_TOOLS_ROW_HEIGHT.toPx() }
        val splitTabFullPx = with(density) { SPLIT_TAB_BAR_HEIGHT.toPx() }
        val splitView = LocalSplitView.current
        val controller = LocalChromeInsetController.current
        SyncNavigationInsets(
            controller = controller, railOnLeft = railOnLeft, compact = compact,
            railFullPx = railFullPx, laneFullPx = laneFullPx, splitTabFullPx = splitTabFullPx,
            railOpen = railOpen, laneOpen = laneOpen, fullPage = ui.fullPage,
            splitView = splitView,
            railProgressProvider = { railProgress.value },
            laneProgressProvider = { laneProgress.value },
        )
        val showLane by remember { derivedStateOf { laneProgress.value > 0.001f || latestLaneOpen } }
        val showRail by remember { derivedStateOf { railProgress.value > 0.001f || latestRailOpen } }
        val latestSplitView by rememberUpdatedState(splitView)
        val latestSplitProgress by rememberUpdatedState(splitProgressProvider)
        val showSplitTabs by remember {
            derivedStateOf {
                !ui.fullPage && paneTabs.size >= 2 && (latestSplitProgress() > 0.005f || latestSplitView)
            }
        }
        val leftDp = with(density) { controller.settledLeftPx.toDp() }
        val rightDp = with(density) { controller.settledRightPx.toDp() }

        Box(Modifier.fillMaxSize().background(rememberChromeColor())) {
            canvas(Modifier.fillMaxSize())
            ShapeCandidatesBarHost(
                surface = pane.surface,
                ui = ui,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 16.dp),
            )
            DocumentNavigationOverlayChrome(
                ui = ui, pane = pane, session = session, compact = compact, railOnLeft = railOnLeft,
                laneOpen = laneOpen, railOpen = railOpen, showSplitTabs = showSplitTabs,
                showLane = showLane, showRail = showRail, paneTabs = paneTabs,
                leftDp = leftDp, rightDp = rightDp, docRowPx = docRowPx, toolsRowPx = toolsRowPx,
                laneFullPx = laneFullPx, railFullPx = railFullPx, width = width,
                controller = controller, splitProgressProvider = splitProgressProvider,
                latestSplitProgress = { latestSplitProgress() },
                laneProgressProvider = { laneProgress.value },
                railProgressProvider = { railProgress.value },
                toolbar = toolbar,
            )
        }
    }
}

@Composable
private fun DocumentNavigationOverlayChrome(
    ui: EditorUiState,
    pane: PaneState,
    session: ContentsSession,
    compact: Boolean,
    railOnLeft: Boolean,
    laneOpen: Boolean,
    railOpen: Boolean,
    showSplitTabs: Boolean,
    showLane: Boolean,
    showRail: Boolean,
    paneTabs: List<TabsUiState>,
    leftDp: Dp,
    rightDp: Dp,
    docRowPx: Float,
    toolsRowPx: Float,
    laneFullPx: Float,
    railFullPx: Float,
    width: Dp,
    controller: ChromeInsetController,
    splitProgressProvider: () -> Float,
    latestSplitProgress: () -> Float,
    laneProgressProvider: () -> Float,
    railProgressProvider: () -> Float,
    toolbar: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .topInsetLayout {
                controller.liveHeaderBottomPx(latestSplitProgress(), docRowPx, toolsRowPx).roundToInt()
            },
    ) {
        if (showSplitTabs) {
            SplitTabRow(
                tabs = paneTabs,
                fraction = ui.splitFraction,
                splitProgressProvider = splitProgressProvider,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(start = leftDp, end = rightDp)
                    .graphicsLayer { alpha = controller.topReveal },
            )
        }
        if (showLane) {
            OverlayNavigationSidebar(
                ui = ui, pane = pane, session = session, compact = compact, railOnLeft = railOnLeft,
                laneOpen = laneOpen, laneProgressProvider = laneProgressProvider,
                railProgressProvider = railProgressProvider, laneFullPx = laneFullPx,
                railFullPx = railFullPx, width = width,
            )
        }
        if (showRail) {
            OverlayRailLane(
                railOnLeft = railOnLeft, railOpen = railOpen,
                railProgressProvider = railProgressProvider, railFullPx = railFullPx, toolbar = toolbar,
            )
        }
    }
}

@Composable
private fun SyncNavigationInsets(
    controller: ChromeInsetController,
    railOnLeft: Boolean,
    compact: Boolean,
    railFullPx: Float,
    laneFullPx: Float,
    splitTabFullPx: Float,
    railOpen: Boolean,
    laneOpen: Boolean,
    fullPage: Boolean,
    splitView: Boolean,
    railProgressProvider: () -> Float,
    laneProgressProvider: () -> Float,
) {
    val latestRail by rememberUpdatedState(railProgressProvider)
    val latestLane by rememberUpdatedState(laneProgressProvider)
    val latestSplitView by rememberUpdatedState(splitView)
    LaunchedEffect(controller, railOnLeft, compact, railFullPx, laneFullPx, railOpen, laneOpen) {
        snapshotFlow { latestRail() to latestLane() }.collectLatest { (rp, lp) ->
            val railPx = railFullPx * rp
            val sidebarPx = if (compact) 0f else laneFullPx * lp
            controller.leftInsetPx = if (railOnLeft) railPx + sidebarPx else 0f
            controller.rightInsetPx = if (!railOnLeft) railPx + sidebarPx else 0f
            controller.sideAnimating = rp in 0.001f..0.999f || lp in 0.001f..0.999f
            val settledTotal = (if (railOpen) railFullPx else 0f) + (if (!compact && laneOpen) laneFullPx else 0f)
            controller.settledLeftPx = if (railOnLeft) settledTotal else 0f
            controller.settledRightPx = if (!railOnLeft) settledTotal else 0f
        }
    }
    LaunchedEffect(controller, splitTabFullPx, fullPage) {
        snapshotFlow {
            Triple(controller.topReveal, latestSplitView, controller.splitTransitioning)
        }.collectLatest { (topReveal, split, transitioning) ->
            if (transitioning) return@collectLatest
            val liveTabH = if (fullPage || !split) 0f else splitTabFullPx * topReveal
            val settledTabH = if (!fullPage && split) splitTabFullPx else 0f
            controller.updateSplitProgress(
                progress = if (split) 1f else 0f,
                tabBarHeightPx = liveTabH,
                settledTabBarHeightPx = settledTabH,
            )
        }
    }
}

@Composable
private fun BoxScope.OverlayNavigationSidebar(
    ui: EditorUiState,
    pane: PaneState,
    session: ContentsSession,
    compact: Boolean,
    railOnLeft: Boolean,
    laneOpen: Boolean,
    laneProgressProvider: () -> Float,
    railProgressProvider: () -> Float,
    laneFullPx: Float,
    railFullPx: Float,
    width: Dp,
) {
    if (compact) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = laneProgressProvider().coerceIn(0f, 1f) }
                .then(if (laneOpen) Modifier.blockCanvasPointers() else Modifier),
        ) {
            DocumentNavigationLane(ui, pane, session, compact = true, width = width, backEnabled = laneOpen)
        }
        return
    }
    val edgeAlign = if (railOnLeft) Alignment.CenterStart else Alignment.CenterEnd
    Box(
        Modifier
            .align(edgeAlign)
            .offset {
                val railPx = (railFullPx * railProgressProvider()).roundToInt()
                IntOffset(if (railOnLeft) railPx else -railPx, 0)
            }
            .width(width)
            .fillMaxHeight()
            .clipToBounds(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = laneProgressProvider()
                    translationX = if (railOnLeft) -(1f - p) * laneFullPx else (1f - p) * laneFullPx
                }
                .then(if (laneOpen) Modifier.blockCanvasPointers() else Modifier),
        ) {
            DocumentNavigationLane(ui, pane, session, compact = false, width = width, backEnabled = laneOpen)
        }
    }
}

@Composable
private fun BoxScope.OverlayRailLane(
    railOnLeft: Boolean,
    railOpen: Boolean,
    railProgressProvider: () -> Float,
    railFullPx: Float,
    toolbar: @Composable () -> Unit,
) {
    val railAlign = if (railOnLeft) Alignment.CenterStart else Alignment.CenterEnd
    val controller = LocalChromeInsetController.current
    val revealSlidePx = with(LocalDensity.current) { 16.dp.toPx() }
    Box(
        Modifier
            .align(railAlign)
            .fillMaxHeight()
            .graphicsLayer {
                val p = railProgressProvider()
                val reveal = controller.entryReveal.coerceIn(0f, 1f)
                val offset = (1f - p) * railFullPx + (1f - reveal) * revealSlidePx
                translationX = if (railOnLeft) -offset else offset
                alpha = reveal
            }
            .then(if (railOpen) Modifier.blockCanvasPointers() else Modifier),
    ) {
        RailLane(toolbar, canvasOnRight = railOnLeft)
    }
}

@Composable
private fun DocumentNavigationLane(
    ui: EditorUiState,
    pane: PaneState,
    session: ContentsSession,
    compact: Boolean,
    width: Dp,
    backEnabled: Boolean,
) {
    val close = { ui.closeNavigation() }
    val dismiss = session.editing.dismissOrCancel(close)
    BackHandler(enabled = backEnabled) {
        if (ui.navigationTab == NavigationTab.BOOKMARKS) dismiss() else close()
    }
    Surface(
        color = rememberGlassSurfaceColor().compositeOver(rememberChromeColor()),
        modifier = (if (compact) Modifier.fillMaxSize() else Modifier.width(width).fillMaxHeight()).imePadding(),
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            NavigationTabs(ui, pane, onClose = if (ui.navigationTab == NavigationTab.BOOKMARKS) dismiss else close)
            val goToPage: (Int) -> Unit = {
                pane.surface?.goToPage(it)
                if (compact) close()
            }
            AnimatedContent(
                targetState = ui.navigationTab,
                transitionSpec = { smoothSectionTransform(animateSize = false) },
                modifier = Modifier.weight(1f),
                label = "NavigationTab",
            ) { tab ->
                if (tab == NavigationTab.BOOKMARKS) {
                    BookmarkNavigationBody(pane, session, goToPage, Modifier.fillMaxSize())
                } else {
                    NavigationPages(ui, pane, goToPage, Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** The mark each lane wears — the same two the header's capsule carries ([NavigationCapsule]). */
private fun NavigationTab.glyph(): ImageVector = when (this) {
    NavigationTab.PAGES -> Icons.Outlined.ViewList
    NavigationTab.BOOKMARKS -> ChromeGlyph.BOOKMARK.imageVector()
}

@Composable
private fun NavigationTabs(ui: EditorUiState, pane: PaneState, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            NavigationTab.entries.forEach { tab ->
                TextButton(
                    onClick = { ui.navigationTab = tab; ui.pageSelection = emptySet() },
                    modifier = Modifier.semantics { role = Role.Tab; selected = ui.navigationTab == tab },
                ) {
                    // **The tab in front wears the accent**, the same ink the header's half for that view
                    // carries, so the lane and the pill name the open view the same way. No indication on
                    // the press: the accent is the state, not a flash.
                    val tint = if (ui.navigationTab == tab) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    // The tab wears the mark its half of the header capsule wears, so the lane and the
                    // pill name the two views with one picture each.
                    Icon(tab.glyph(), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tab.label, color = tint)
                }
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.size(ContentsRowLayout.ACTION_DP.dp)) {
            Icon(ChromeGlyph.CLOSE.imageVector(), "Close navigation")
        }
    }
}

@Composable
private fun BookmarkNavigationBody(
    pane: PaneState, session: ContentsSession, onGoToPage: (Int) -> Unit, modifier: Modifier,
) {
    BookmarkRowsHost(pane, session, modifier) { rows ->
        val commands = pane.surface?.pageCommands
        // Do not mint a second tree while merely opening the index; fallback seeding is needed only on Add.
        fun missing() = OutlineEdits.Result.Refused(OutlineEdits.Refusal.NOT_FOUND)
        PdfContentsPanel(
            rows, pane.currentPage, session, onGoToPage,
            onAdd = { title, page -> commands?.addBookmark(title,
                pane.outline?.let { PdfOutlineSeeding.tree(it) }, page) ?: missing() },
            onRename = { id, title -> commands?.renameBookmark(id, title) ?: missing() },
            onDelete = { id -> commands?.deleteBookmark(id) ?: missing() },
            onMove = { id, delta -> commands?.moveBookmark(id, delta) ?: missing() },
            modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(PanelEdgeAir),
        )
    }
}

@Composable
private fun NavigationPages(ui: EditorUiState, pane: PaneState, onGoToPage: (Int) -> Unit, modifier: Modifier) {
    // The page in view anchors the selection. Turning the canvas to another page — a jump, the counter, a
    // scroll, an undo — leaves a pick about the page you left behind, which is the state that read as a
    // dot stuck on the wrong row; the lane follows the page instead. A run that already owns the page the
    // lane is showing survives, so an arrow move or a drop keeps every page it carried.
    LaunchedEffect(pane.currentPage) {
        if (pane.currentPage !in ui.pageSelection) ui.pageSelection = setOf(pane.currentPage)
    }
    val pages = remember(pane.surface, pane.documentVersion) { pane.surface?.pageCommands?.pages().orEmpty() }
    PageListPanel(
        pageCount = pane.pageCount, currentPage = pane.currentPage, selection = ui.pageSelection,
        pages = pages, surface = pane.surface,
        onSelection = { ui.pageSelection = it },
        onGoToPage = { target ->
            pane.currentPage = target
            onGoToPage(target)
        },
        onMove = { picked, delta ->
            pickedMoveTarget(picked, delta, pane.pageCount)?.let {
                pane.surface?.pageCommands?.movePages(picked, it)
                pane.documentVersion++
            }
        },
        onMoveTo = { picked, target ->
            pane.surface?.pageCommands?.movePages(picked, target)
            pane.documentVersion++
        },
        onReorder = { from, to ->
            pane.surface?.pageCommands?.movePages(setOf(from), to)
            pane.documentVersion++
        },
        onDelete = { picked ->
            pane.surface?.pageCommands?.removePages(picked)
            ui.pageSelection = emptySet()
            pane.documentVersion++
        },
        onClose = { ui.closeNavigation() },
        onManagePages = { ui.pageRange = PageManagePlans.opening(pane.pageCount, pane.currentPage) },
        showHeader = false, modifier = modifier.fillMaxWidth(),
    )
}
