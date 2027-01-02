package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.desktopFocusRing
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.render.CircuitFamily

@Composable
internal fun ToolbarChromeButton(
    glyph: DesktopChromeGlyph,
    tooltip: String,
    shortcut: String = "",
    enabled: Boolean = true,
    picked: Boolean = false,
    onClick: () -> Unit,
) {
    DesktopIconButton(
        description = tooltip,
        onClick = onClick,
        size = TOOLBAR_BUTTON_SIZE,
        enabled = enabled,
        picked = picked,
        shortcut = shortcut.ifEmpty { null },
    ) {
        Canvas(Modifier.size(TOOLBAR_GLYPH_SIZE)) {
            val c = when {
                !enabled -> DesktopTheme.inkMuted
                picked -> DesktopTheme.accent
                else -> DesktopTheme.chromeInk
            }
            drawDesktopChromeGlyph(glyph, c)
        }
    }
}

@Composable
internal fun ToolbarToolButton(
    tool: DesktopTool,
    active: Boolean,
    hasMenu: Boolean,
    glyphOverride: com.mobixournal.design.ToolGlyph = tool.glyph,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val fill = when {
        active || pressed -> DesktopTheme.recessed
        hovered -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val borderColor = when {
        active || pressed -> DesktopTheme.border
        hovered -> DesktopTheme.borderSubtle
        else -> Color.Transparent
    }
    Box {
        Box(
            Modifier
                .height(TOOLBAR_BUTTON_SIZE)
                .width(if (hasMenu) 32.dp else TOOLBAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .then(
                    if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, DesktopTheme.controlShape)
                    else Modifier,
                )
                .desktopFocusRing(focused, DesktopTheme.controlShape)
                .onFocusChanged { WindowKeys.focusControl(owner, it.isFocused) }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = tool.label },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(TOOLBAR_GLYPH_SIZE)) {
                drawToolGlyph(glyphOverride, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
            }
            if (hasMenu) {
                ToolbarSlotChevron(active, Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 2.dp))
            }
        }
        DesktopTooltip(label = tool.tooltipLabel(), shortcut = tool.shortcut, visible = hovered)
    }
}

@Composable
internal fun ToolbarGroupSlot(
    tool: DesktopTool,
    active: Boolean,
    menuOpen: Boolean,
    onSelect: () -> Unit,
    onToggleMenu: () -> Unit,
    glyphOverride: com.mobixournal.design.ToolGlyph = tool.glyph,
    popup: @Composable () -> Unit,
) {
    Box {
        Row(
            Modifier
                .height(TOOLBAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .background(if (active || menuOpen) DesktopTheme.recessed else Color.Transparent, DesktopTheme.controlShape)
                .then(
                    if (active || menuOpen) Modifier.border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                    else Modifier,
                )
                .hoverFill(DesktopTheme.controlShape, active = active || menuOpen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mainInteractions = remember { MutableInteractionSource() }
            val mainFocused by mainInteractions.collectIsFocusedAsState()
            val menuInteractions = remember { MutableInteractionSource() }
            val menuFocused by menuInteractions.collectIsFocusedAsState()
            val mainOwner = remember { Any() }
            val menuOwner = remember { Any() }
            DisposableEffect(mainOwner) { onDispose { WindowKeys.focusControl(mainOwner, false) } }
            DisposableEffect(menuOwner) { onDispose { WindowKeys.focusControl(menuOwner, false) } }
            DesktopTooltipBox(tool.label, tool.shortcut) {
                Box(
                    Modifier
                        .size(width = 24.dp, height = TOOLBAR_BUTTON_SIZE)
                        .desktopFocusRing(mainFocused, DesktopTheme.controlShape)
                        .onFocusChanged { WindowKeys.focusControl(mainOwner, it.isFocused) }
                        .clickable(interactionSource = mainInteractions, indication = null, role = Role.Button) {
                            if (active) onToggleMenu() else onSelect()
                        }
                        .semantics { contentDescription = tool.label },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(TOOLBAR_GLYPH_SIZE)) {
                        drawToolGlyph(glyphOverride, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
                    }
                }
            }
            Box(
                Modifier
                    .size(width = 11.dp, height = TOOLBAR_BUTTON_SIZE)
                    .desktopFocusRing(menuFocused, DesktopTheme.controlShape)
                    .onFocusChanged { WindowKeys.focusControl(menuOwner, it.isFocused) }
                    .clickable(interactionSource = menuInteractions, indication = null, role = Role.Button, onClick = onToggleMenu)
                    .semantics { contentDescription = "${tool.label} options" },
                contentAlignment = Alignment.Center,
            ) {
                ToolbarSlotChevron(active || menuOpen)
            }
        }
        if (menuOpen) popup()
    }
}

@Composable
internal fun ToolbarCircuitSlot(
    state: DesktopShellState,
    active: Boolean,
    activeFamily: CircuitFamily,
    menuOpen: Boolean,
    onSelect: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismiss: () -> Unit,
) {
    val kind = state.circuitKinds[activeFamily] ?: activeFamily.face
    Box {
        Row(
            Modifier
                .height(TOOLBAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .background(if (active || menuOpen) DesktopTheme.recessed else Color.Transparent, DesktopTheme.controlShape)
                .then(
                    if (active || menuOpen) Modifier.border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                    else Modifier,
                )
                .hoverFill(DesktopTheme.controlShape, active = active || menuOpen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mainInteractions = remember { MutableInteractionSource() }
            val mainFocused by mainInteractions.collectIsFocusedAsState()
            val menuInteractions = remember { MutableInteractionSource() }
            val menuFocused by menuInteractions.collectIsFocusedAsState()
            val mainOwner = remember { Any() }
            val menuOwner = remember { Any() }
            DisposableEffect(mainOwner) { onDispose { WindowKeys.focusControl(mainOwner, false) } }
            DisposableEffect(menuOwner) { onDispose { WindowKeys.focusControl(menuOwner, false) } }
            DesktopTooltipBox("Circuits", "K") {
                Box(
                    Modifier
                        .size(width = 24.dp, height = TOOLBAR_BUTTON_SIZE)
                        .desktopFocusRing(mainFocused, DesktopTheme.controlShape)
                        .onFocusChanged { WindowKeys.focusControl(mainOwner, it.isFocused) }
                        .clickable(interactionSource = mainInteractions, indication = null, role = Role.Button) {
                            if (active) onToggleMenu() else onSelect()
                        }
                        .semantics { contentDescription = "Circuits" },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(TOOLBAR_GLYPH_SIZE)) {
                        drawCircuitSymbol(kind, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
                    }
                }
            }
            Box(
                Modifier
                    .size(width = 11.dp, height = TOOLBAR_BUTTON_SIZE)
                    .desktopFocusRing(menuFocused, DesktopTheme.controlShape)
                    .onFocusChanged { WindowKeys.focusControl(menuOwner, it.isFocused) }
                    .clickable(interactionSource = menuInteractions, indication = null, role = Role.Button, onClick = onToggleMenu)
                    .semantics { contentDescription = "Circuit options" },
                contentAlignment = Alignment.Center,
            ) {
                ToolbarSlotChevron(active || menuOpen)
            }
        }
        if (menuOpen) {
            CircuitToolbarPicker(
                initialFamily = activeFamily,
                circuitKinds = state.circuitKinds,
                onPickPart = { family, picked ->
                    val targetTool = when (family) {
                        CircuitFamily.PASSIVE -> DesktopTool.CIRCUIT
                        CircuitFamily.ACTIVE -> DesktopTool.CIRCUIT_ACTIVE
                        CircuitFamily.LOGIC -> DesktopTool.CIRCUIT_LOGIC
                    }
                    state.selectTool(targetTool)
                    state.pickCircuitKind(family, picked)
                },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
internal fun ToolbarSep() {
    Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(14.dp).background(DesktopTheme.toolbarSep))
}

@Composable
internal fun toolbarPopupOffset(): IntOffset =
    IntOffset(0, with(LocalDensity.current) { (TOOLBAR_BUTTON_SIZE + 4.dp).roundToPx() })
