package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawSettingsGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill

/** Metrics for the classic 24 dp menu bar band above [Header]. */
internal object MenuBarMetrics {
    val height = 24.dp
    val itemHeight = 20.dp
    val itemPaddingH = 8.dp
    val edgePadding = 6.dp
    val actionButton = 20.dp
    val actionGlyph = 13.dp
}

/**
 * The classic desktop menu bar (`File / Edit / View / Page / Help`) sitting directly above the tab bar.
 *
 * Uses the outer frame tone with no wireframe divider (separating cleanly from the lifted tab bar by
 * tone alone), opens dropdowns on pointer **press**, syncs mouse hover with keyboard highlight, clamps
 * dropdowns inside the window, and hosts compact `Undo / Redo / Find` actions on the right.
 */
@Composable
internal fun DesktopMenuBar(
    menuState: DesktopMenuBarState,
    actions: DesktopMenuBarActions,
    modifier: Modifier = Modifier,
) {
    val guard = remember { DismissGuard() }
    val density = LocalDensity.current
    val dropPx = with(density) { (MenuBarMetrics.itemHeight + 2.dp).roundToPx() }
    val positionProvider = remember(dropPx) { ClampedDropdownProvider(dropPx) }
    SideEffect { WindowKeys.menuBarActive = menuState.isActive }
    DisposableEffect(Unit) { onDispose { WindowKeys.menuBarActive = false } }

    Row(
        modifier
            .fillMaxWidth()
            .height(MenuBarMetrics.height)
            .bandSurface(DesktopTheme.glass)
            .padding(horizontal = MenuBarMetrics.edgePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopMenuId.entries.forEachIndexed { index, id ->
            val isOpen = menuState.openMenu == id
            val isFocused = menuState.isActive && menuState.focusedIndex == index
            MenuBarTopItem(
                id = id,
                isOpen = isOpen,
                isFocused = isFocused,
                showMnemonic = menuState.isActive,
                onPress = {
                    if (isOpen || guard.mayOpen(id)) menuState.pressTopLevel(id)
                },
                onHover = { menuState.hoverTopLevel(id) },
            ) {
                if (isOpen) {
                    val items = buildMenuItems(id, actions, documentRed = DesktopTheme.documentRed)
                    GlassPopup(
                        popupPositionProvider = positionProvider,
                        onDismissRequest = {
                            guard.closed(id)
                            menuState.dismiss()
                        },
                        properties = MenuSurface,
                    ) {
                        MenuBarDropdownPanel(
                            items = items,
                            highlightedItem = menuState.highlightedItem,
                            onHighlightItem = { menuState.highlight(it) },
                            onPreviewKey = { event ->
                                menuState.handleKey(event) { target ->
                                    buildMenuItems(target, actions, documentRed = DesktopTheme.documentRed)
                                }
                            },
                            onActivate = { entry ->
                                menuState.dismiss()
                                entry.onClick()
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        MenuBarTrailingUtilities(actions)
    }
}

@Composable
private fun MenuBarTrailingUtilities(actions: DesktopMenuBarActions) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        DesktopIconButton(
            description = "Undo",
            onClick = actions.onUndo,
            size = MenuBarMetrics.actionButton,
            enabled = actions.canUndo,
            shortcut = "Ctrl+Z",
        ) {
            Canvas(Modifier.size(MenuBarMetrics.actionGlyph)) {
                drawChromeGlyph(ChromeGlyph.UNDO, if (actions.canUndo) DesktopTheme.chromeInk else DesktopTheme.inkMuted)
            }
        }
        DesktopIconButton(
            description = "Redo",
            onClick = actions.onRedo,
            size = MenuBarMetrics.actionButton,
            enabled = actions.canRedo,
            shortcut = "Ctrl+Shift+Z",
        ) {
            Canvas(Modifier.size(MenuBarMetrics.actionGlyph)) {
                drawChromeGlyph(ChromeGlyph.REDO, if (actions.canRedo) DesktopTheme.chromeInk else DesktopTheme.inkMuted)
            }
        }
        if (actions.hasTab) {
            Spacer(Modifier.width(4.dp))
            FindTriggerPill(onClick = actions.onSearch)
        }
    }
}

@Composable
private fun FindTriggerPill(onClick: () -> Unit) {
    val latestClick by rememberUpdatedState(onClick)
    Row(
        Modifier
            .height(MenuBarMetrics.itemHeight)
            .background(DesktopTheme.floating, DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    latestClick()
                }
            }
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = "Find in document" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawChromeGlyph(ChromeGlyph.SEARCH, DesktopTheme.inkMuted)
        }
        Text("Find", color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1)
        Text("Ctrl+F", color = DesktopTheme.inkMuted, style = DesktopTheme.eyebrow, maxLines = 1)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MenuBarTopItem(
    id: DesktopMenuId,
    isOpen: Boolean,
    isFocused: Boolean,
    showMnemonic: Boolean,
    onPress: () -> Unit,
    onHover: () -> Unit,
    popup: @Composable () -> Unit,
) {
    val active = isOpen || isFocused
    val latestPress by rememberUpdatedState(onPress)
    val label = remember(id, showMnemonic) { mnemonicLabel(id.label, id.mnemonic, showMnemonic) }
    Box {
        Box(
            Modifier
                .height(MenuBarMetrics.itemHeight)
                .then(
                    if (active) Modifier.background(DesktopTheme.floating, DesktopTheme.controlShape)
                    else Modifier,
                )
                .hoverFill(DesktopTheme.controlShape, active = active)
                .onPointerEvent(PointerEventType.Enter) { onHover() }
                .pointerInput(id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        latestPress()
                    }
                }
                .padding(horizontal = MenuBarMetrics.itemPaddingH)
                .semantics { contentDescription = "${id.label} menu" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (active) DesktopTheme.ink else DesktopTheme.chromeInk,
                style = DesktopTheme.label,
                maxLines = 1,
            )
        }
        popup()
    }
}

/** Shared flat dropdown surface used by both [DesktopMenuBar] and headless tests. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun MenuBarDropdownPanel(
    items: List<MenuBarEntry>,
    highlightedItem: Int = -1,
    onHighlightItem: ((Int) -> Unit)? = null,
    onPreviewKey: ((KeyEvent) -> Boolean)? = null,
    onActivate: (MenuBarEntry.Item) -> Unit,
) {
    Column(
        Modifier
            .glassSurface()
            .width(MenuMetrics.width)
            .then(
                if (onHighlightItem != null) Modifier.onPointerEvent(PointerEventType.Exit) { onHighlightItem(-1) }
                else Modifier,
            )
            .then(
                if (onPreviewKey != null) Modifier.onPreviewKeyEvent(onPreviewKey)
                else Modifier,
            ),
    ) {
        var actionIndex = 0
        items.forEach { entry ->
            when (entry) {
                MenuBarEntry.Divider -> MenuDivider()
                is MenuBarEntry.Item -> {
                    val idx = actionIndex++
                    val customIcon = entry.settingsGlyph?.let<com.mobixournal.design.SettingsGlyph, @Composable () -> Unit> { sg ->
                        {
                            Canvas(Modifier.size(MenuMetrics.glyph)) {
                                drawSettingsGlyph(sg, if (entry.enabled) DesktopTheme.ink else DesktopTheme.inkMuted)
                            }
                        }
                    }
                    MenuRow(
                        label = entry.label,
                        glyph = entry.glyph,
                        enabled = entry.enabled,
                        shortcut = entry.shortcut,
                        iconTone = entry.iconTone,
                        highlighted = idx == highlightedItem,
                        onHover = onHighlightItem?.let { cb -> { cb(idx) } },
                        onClick = { onActivate(entry) },
                        icon = customIcon,
                    )
                }
            }
        }
    }
}

private class ClampedDropdownProvider(private val verticalOffsetPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val belowY = anchorBounds.top + verticalOffsetPx
        val y = if (belowY + popupContentSize.height <= windowSize.height) {
            belowY
        } else {
            (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
        }
        return IntOffset(x, y)
    }
}

/** Underlines the first matching [mnemonic] character when [underline] is true. */
internal fun mnemonicLabel(label: String, mnemonic: Char, underline: Boolean): AnnotatedString =
    buildAnnotatedString {
        append(label)
        if (!underline) return@buildAnnotatedString
        val idx = label.indexOfFirst { it.equals(mnemonic, ignoreCase = true) }
        if (idx >= 0) {
            addStyle(SpanStyle(textDecoration = TextDecoration.Underline), idx, idx + 1)
        }
    }
