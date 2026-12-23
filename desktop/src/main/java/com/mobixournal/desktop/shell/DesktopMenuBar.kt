package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.drawSettingsGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.BandEdge
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.bandDivider
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill

/** Metrics for the classic 24 dp menu bar band above [Header]. */
internal object MenuBarMetrics {
    val height = 24.dp
    val itemHeight = 20.dp
    val itemPaddingH = 8.dp
    val edgePadding = 4.dp
}

/**
 * The classic desktop menu bar (`File / Edit / View / Page / Help`) sitting directly above [Header].
 *
 * Uses the same opaque flat band tone and 1 dp hairline rule as the rest of the workstation chrome,
 * and opens each dropdown through [GlassPopup] with [MenuRow] / [MenuDivider] from `DesktopMenu.kt`.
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
    SideEffect { WindowKeys.menuBarActive = menuState.isActive }
    DisposableEffect(Unit) { onDispose { WindowKeys.menuBarActive = false } }

    Row(
        modifier
            .fillMaxWidth()
            .height(MenuBarMetrics.height)
            .bandSurface()
            .bandDivider(BandEdge.BOTTOM)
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
                onClick = {
                    if (isOpen) menuState.dismiss()
                    else if (guard.mayOpen(id)) menuState.open(id)
                },
                onHover = { menuState.hoverTopLevel(id) },
            ) {
                if (isOpen) {
                    val items = buildMenuItems(id, actions, documentRed = DesktopTheme.documentRed)
                    GlassPopup(
                        offset = IntOffset(0, dropPx),
                        onDismissRequest = {
                            guard.closed(id)
                            menuState.dismiss()
                        },
                        properties = MenuSurface,
                    ) {
                        MenuBarDropdownPanel(
                            items = items,
                            highlightedItem = menuState.highlightedItem,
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MenuBarTopItem(
    id: DesktopMenuId,
    isOpen: Boolean,
    isFocused: Boolean,
    showMnemonic: Boolean,
    onClick: () -> Unit,
    onHover: () -> Unit,
    popup: @Composable () -> Unit,
) {
    val active = isOpen || isFocused
    val label = remember(id, showMnemonic) { mnemonicLabel(id.label, id.mnemonic, showMnemonic) }
    Box {
        Box(
            Modifier
                .height(MenuBarMetrics.itemHeight)
                .then(
                    if (active) Modifier.background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                    else Modifier,
                )
                .hoverFill(DesktopTheme.controlShape, active = active)
                .onPointerEvent(PointerEventType.Enter) { onHover() }
                .pointerInput(id) { detectTapGestures { onClick() } }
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
@Composable
internal fun MenuBarDropdownPanel(
    items: List<MenuBarEntry>,
    highlightedItem: Int = -1,
    onPreviewKey: ((KeyEvent) -> Boolean)? = null,
    onActivate: (MenuBarEntry.Item) -> Unit,
) {
    Column(
        Modifier
            .glassSurface()
            .width(MenuMetrics.width)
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
                        onClick = { onActivate(entry) },
                        icon = customIcon,
                    )
                }
            }
        }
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
