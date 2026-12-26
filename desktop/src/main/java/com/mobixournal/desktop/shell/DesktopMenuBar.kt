package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.appIcon
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawSettingsGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.BandEdge
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.bandDivider
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill

/** Metrics for the unified 32 dp VS Code-style title and menu bar. */
internal object MenuBarMetrics {
    val height = 32.dp
    val itemHeight = 22.dp
    val itemPaddingH = 7.dp
    val edgePadding = 8.dp
    val findPillHeight = 22.dp
    val iconSize = 16.dp
    val prefsButtonSize = 24.dp
    val prefsGlyphSize = 14.dp
}

/**
 * The unified 32 dp title + menu bar (`File / Edit / View / Page / Tools / Help`) at the top of the
 * window on [DesktopTheme.bandAlt].
 *
 * When a [customTitleBar] is active (Windows 11 on JBR), the left cluster carries the app icon and
 * menus, the center displays the document title and serves as a native draggable caption area, and
 * the right cluster carries the recessed Find pill, Preferences gear, separator, and reserved inset
 * for native caption buttons so Aero Snap and Snap Layouts continue to work.
 */
@Composable
internal fun DesktopMenuBar(
    menuState: DesktopMenuBarState,
    actions: DesktopMenuBarActions,
    modifier: Modifier = Modifier,
    title: String = "MobiXournal",
    searchOpen: Boolean = false,
    preferencesOpen: Boolean = false,
    fullScreen: Boolean = false,
    customTitleBar: CustomTitleBarHandle? = null,
    onToggleFind: () -> Unit = {},
    onOpenPreferences: () -> Unit = {},
) {
    val guard = remember { DismissGuard() }
    val density = LocalDensity.current
    val dropPx = with(density) { (MenuBarMetrics.itemHeight + 5.dp).roundToPx() }
    val positionProvider = remember(dropPx) { ClampedDropdownProvider(dropPx) }
    val hitRegion = remember { TitleBarHitRegion() }
    val activeMenuState by rememberUpdatedState(menuState.isActive)
    SideEffect { WindowKeys.menuBarActive = menuState.isActive }
    DisposableEffect(Unit) { onDispose { WindowKeys.menuBarActive = false } }

    Row(
        modifier
            .fillMaxWidth()
            .height(MenuBarMetrics.height)
            .bandSurface(DesktopTheme.bandAlt)
            .bandDivider(BandEdge.BOTTOM)
            .then(
                if (customTitleBar != null) {
                    Modifier.pointerInput(customTitleBar, hitRegion) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Exit -> customTitleBar.setClientHitTest(false)
                                    PointerEventType.Move,
                                    PointerEventType.Enter,
                                    PointerEventType.Press,
                                    PointerEventType.Release,
                                    -> {
                                        val pos = event.changes.firstOrNull()?.position ?: continue
                                        customTitleBar.setClientHitTest(
                                            hitRegion.isClient(pos.x, pos.y, forceClient = activeMenuState),
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                },
            )
            .padding(
                start = MenuBarMetrics.edgePadding,
                end = if (customTitleBar != null && !fullScreen) 0.dp else MenuBarMetrics.edgePadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TitleBarLeftMenus(
            menuState = menuState,
            actions = actions,
            guard = guard,
            positionProvider = positionProvider,
            customTitleBar = customTitleBar,
            modifier = Modifier.onGloballyPositioned { hitRegion.leftRect = it.boundsInParent() },
        )
        Box(
            Modifier.weight(1f).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (customTitleBar != null) {
                Text(
                    text = title,
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TitleBarRightActions(
            showFind = actions.hasTab,
            searchOpen = searchOpen,
            preferencesOpen = preferencesOpen,
            onToggleFind = onToggleFind,
            onOpenPreferences = onOpenPreferences,
            modifier = Modifier.onGloballyPositioned { hitRegion.rightRect = it.boundsInParent() },
        )
        if (customTitleBar != null && !fullScreen) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.width(1.dp).height(16.dp).background(DesktopTheme.borderSubtle))
            Spacer(Modifier.width(customTitleBar.rightInsetDp))
        }
    }
}

@Composable
private fun TitleBarLeftMenus(
    menuState: DesktopMenuBarState,
    actions: DesktopMenuBarActions,
    guard: DismissGuard,
    positionProvider: PopupPositionProvider,
    customTitleBar: CustomTitleBarHandle?,
    modifier: Modifier = Modifier,
) {
    val icon = remember(customTitleBar != null) { if (customTitleBar != null) appIcon() else null }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (customTitleBar != null) {
            if (customTitleBar.leftInsetDp > 0.dp) Spacer(Modifier.width(customTitleBar.leftInsetDp))
            if (icon != null) {
                Image(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(MenuBarMetrics.iconSize),
                )
                Spacer(Modifier.width(6.dp))
            }
        }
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
    }
}

@Composable
private fun TitleBarRightActions(
    showFind: Boolean,
    searchOpen: Boolean,
    preferencesOpen: Boolean,
    onToggleFind: () -> Unit,
    onOpenPreferences: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showFind) {
            TitleBarFindPill(active = searchOpen, onClick = onToggleFind)
        }
        DesktopIconButton(
            description = "Preferences",
            onClick = onOpenPreferences,
            size = MenuBarMetrics.prefsButtonSize,
            picked = preferencesOpen,
            shortcut = "Ctrl+,",
        ) {
            Canvas(Modifier.size(MenuBarMetrics.prefsGlyphSize)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.SETTINGS,
                    if (preferencesOpen) DesktopTheme.accent else DesktopTheme.chromeInk,
                )
            }
        }
    }
}

@Composable
private fun TitleBarFindPill(active: Boolean, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val fill = when {
        active -> DesktopTheme.activeSlot
        hovered -> DesktopTheme.controlHover
        else -> DesktopTheme.panelField
    }
    val borderColor = if (active) DesktopTheme.accent else DesktopTheme.border
    val contentTint = if (active) DesktopTheme.accent else DesktopTheme.inkMuted
    Box {
        Row(
            Modifier
                .height(MenuBarMetrics.findPillHeight)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .border(1.dp, borderColor, DesktopTheme.controlShape)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 8.dp)
                .semantics { contentDescription = "Find in document" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.SEARCH, contentTint)
            }
            Text("Find...", color = contentTint, style = DesktopTheme.label, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Text("Ctrl+F", color = DesktopTheme.inkMuted, style = DesktopTheme.handleLabel, maxLines = 1)
        }
        DesktopTooltip(label = "Find", shortcut = "Ctrl+F", visible = hovered)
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
                    if (active) Modifier.background(DesktopTheme.accent, DesktopTheme.controlShape)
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
                color = if (active) DesktopTheme.onAccent else DesktopTheme.chromeInk,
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
