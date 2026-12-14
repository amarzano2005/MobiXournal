package com.mobixournal.desktop.settings
import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.tools.BandEdge
import com.mobixournal.desktop.tools.LocalGlassClosing
import com.mobixournal.desktop.tools.PointerOwnership
import com.mobixournal.desktop.tools.bandDivider
import com.mobixournal.desktop.tools.glassSpring
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.tools.LaneClose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * **The Settings surface**: the window's own floating modal for every choice it keeps.
 *
 * Full-height left sidebar navigation (`224 dp`, `DesktopTheme.glass`) paired with an opaque content pane
 * (`DesktopTheme.settingsPanel`) featuring one unified header, a width-capped column (`600 dp`) of tonal
 * property groups, and a quiet sidebar footer hint. Both the sidebar top bar and the content header are
 * draggable so the user can move the modal to compare settings against the canvas behind it.
 */
@Composable
internal fun SettingsSurface(
    policy: DesktopSettingsState,
    palette: PaletteActions = PaletteActions(),
    highlighterPalette: PaletteActions = PaletteActions(palette = { com.mobixournal.design.PenPalette.HIGHLIGHTER_COLORS }),
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) {
        PointerOwnership.take()
        onDispose { PointerOwnership.release() }
    }
    val help = remember { mutableStateOf("") }
    BoxWithConstraints(modifier.fillMaxSize().pointerHoverIcon(PointerIcon.Default), contentAlignment = Alignment.Center) {
        val panelWidth = minOf(maxWidth * 0.9f, SettingsMetrics.PANEL_MAX_WIDTH)
        val panelHeight = minOf(maxHeight * 0.88f, SettingsMetrics.PANEL_MAX_HEIGHT)
        val density = LocalDensity.current
        val roomX = with(density) { ((maxWidth - panelWidth) / 2f).toPx() }
        val roomY = with(density) { ((maxHeight - panelHeight) / 2f).toPx() }
        val dx = policy.panelDx.coerceIn(-roomX, roomX)
        val dy = policy.panelDy.coerceIn(-roomY, roomY)
        val closing = LocalGlassClosing.current
        val scrimAlpha by animateFloatAsState(
            targetValue = if (closing) 0f else 1f,
            animationSpec = tween(
                if (closing) DesignTokens.GlassMotion.DIALOG_FADE_OUT_MS else DesignTokens.GlassMotion.DIALOG_FADE_IN_MS,
            ),
        )
        Box(Modifier.fillMaxSize().background(DesktopTheme.scrim.copy(alpha = DesktopTheme.scrim.alpha * scrimAlpha)))
        Row(
            Modifier
                .offset { IntOffset(dx.roundToInt(), dy.roundToInt()) }
                .width(panelWidth)
                .height(panelHeight)
                .glassSpring(role = DesignTokens.GlassMotion.SurfaceRole.DIALOG)
                .glassSurface(fill = DesktopTheme.settingsPanel)
                .pointerHoverIcon(PointerIcon.Default),
        ) {
            CompositionLocalProvider(
                LocalSettingsHelp provides help,
                LocalSettingsSearchQuery provides policy.query,
            ) {
                SettingsIndex(policy, help.value)
                Box(Modifier.width(1.dp).fillMaxHeight().background(DesktopTheme.hairline))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    SettingsPanelHeader(policy)
                    SettingsScrollPane(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        resetKey = policy.shownSection,
                        contentPadding = Modifier.padding(horizontal = DesktopSpacing.space6, vertical = DesktopSpacing.space4),
                    ) {
                        Column(Modifier.fillMaxWidth().widthIn(max = SettingsMetrics.PAGE_MAX_WIDTH)) {
                            AnimatedContent(
                                targetState = policy.shownSection,
                                transitionSpec = {
                                    (fadeIn(tween(120)) + slideInVertically(tween(120)) { 8 }) togetherWith
                                        fadeOut(tween(80)) using SizeTransform(clip = false)
                                },
                            ) { section ->
                                Column(Modifier.fillMaxWidth()) {
                                    DesktopSettingPage(policy, palette, highlighterPalette, section)
                                }
                            }
                        }
                    }
                }
            }
        }
        GlobalResetConfirmation(
            show = policy.confirmingSettingsReset,
            onCancel = { policy.confirmingSettingsReset = false },
            onReset = {
                if (policy.confirmingSettingsReset) {
                    policy.confirmingSettingsReset = false
                    policy.resetAllSettings()
                }
            },
        )
    }
}

/** Unified right-pane header: section title, one-line summary, drag-to-move handle, and close button. */
@Composable
private fun SettingsPanelHeader(policy: DesktopSettingsState) {
    val section = policy.shownSection
    Row(
        Modifier
            .fillMaxWidth()
            .bandDivider(BandEdge.BOTTOM)
            .padding(start = DesktopSpacing.space6, end = DesktopSpacing.space3, top = DesktopSpacing.space4, bottom = DesktopSpacing.space4),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            Modifier
                .weight(1f)
                .pointerInput(policy) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        policy.dragPanel(drag.x, drag.y)
                    }
                },
        ) {
            Text(
                text = section?.title ?: "No settings found",
                color = DesktopTheme.ink,
                style = DesktopTheme.title,
            )
            Spacer(Modifier.height(DesktopSpacing.space1))
            Text(
                text = section?.summary ?: "Try searching for theme, pressure, or scrolling.",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(DesktopSpacing.space2))
        LaneClose { policy.close() }
    }
}

/**
 * Full-height navigation sidebar: draggable Settings header, integrated search input, three area
 * groups without live previews, and a quiet footer hint.
 */
@Composable
private fun SettingsIndex(policy: DesktopSettingsState, helpSentence: String) {
    Column(Modifier.width(SettingsMetrics.INDEX_WIDTH).fillMaxHeight().background(DesktopTheme.glass)) {
        Column(
            Modifier
                .fillMaxWidth()
                .bandDivider(BandEdge.BOTTOM)
                .padding(DesktopSpacing.space3),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DesktopSpacing.space1)
                    .pointerInput(policy) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            policy.dragPanel(drag.x, drag.y)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Settings", color = DesktopTheme.ink, style = DesktopTheme.heading, modifier = Modifier.weight(1f))
                Text("Ctrl+,", color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
            }
            Spacer(Modifier.height(DesktopSpacing.space2))
            SettingsSearchField(
                query = policy.query,
                onQuery = policy::search,
                onFocus = { focused ->
                    policy.typing = focused
                    if (focused) policy.cancelArmed()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SettingsScrollPane(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            resetKey = "index",
            contentPadding = Modifier.padding(horizontal = DesktopSpacing.space2, vertical = DesktopSpacing.space2),
        ) {
            var firstArea = true
            for (area in DesktopSettingArea.entries) {
                val rows = policy.sections.filter { it.area == area }
                if (rows.isEmpty()) continue
                Text(
                    area.title,
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.eyebrow,
                    modifier = Modifier.padding(
                        start = DesktopSpacing.space3,
                        top = if (firstArea) DesktopSpacing.space1 else DesktopSpacing.space4,
                        bottom = DesktopSpacing.space1,
                    ),
                )
                firstArea = false
                for (section in rows) {
                    SettingsSectionRow(
                        section = section,
                        selected = section == policy.shownSection,
                        onClick = { policy.show(section) },
                    )
                }
            }
        }
        SettingsHelpLine(helpSentence.ifEmpty { "Changes apply immediately." })
    }
}

/** Quiet contextual help in the sidebar footer, or the resting immediate-apply hint. */
@Composable
private fun SettingsHelpLine(sentence: String) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
    Row(
        Modifier
            .fillMaxWidth()
            .height(HELP_HEIGHT)
            .padding(horizontal = DesktopSpacing.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            sentence,
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The help line at the foot of the sidebar: one line at the label role. */
private val HELP_HEIGHT = 36.dp
