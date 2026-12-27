package com.mobixournal.desktop.settings

import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.DesktopSettingsGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopSettingsGlyph
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.tools.BandEdge
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.LocalGlassClosing
import com.mobixournal.desktop.tools.PointerOwnership
import com.mobixournal.desktop.tools.bandDivider
import com.mobixournal.desktop.tools.glassSpring
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.smoothSectionTransform

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Classic GTK3 **Preferences** modal mounted at the root of `DesktopShell` so its scrim covers
 * the entire window (menu bar, toolbars, tabs, workspace, and status bar).
 */
@Composable
internal fun SettingsSurface(
    policy: DesktopSettingsState,
    palette: PaletteActions = PaletteActions(),
    highlighterPalette: PaletteActions = PaletteActions(palette = { com.mobixournal.design.PenPalette.HIGHLIGHTER_COLORS }),
    tablet: DesktopTablet? = null,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) {
        PointerOwnership.take()
        onDispose { PointerOwnership.release() }
    }
    LaunchedEffect(Unit) { policy.resetPanelOffset() }
    val help = remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val customCount = customizedCount(policy)

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .pointerHoverIcon(PointerIcon.Default)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.F) {
                    runCatching { searchFocus.requestFocus() }
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val panelWidth = minOf(maxWidth * 0.92f, SettingsMetrics.PANEL_MAX_WIDTH)
        val panelHeight = minOf(maxHeight * 0.9f, SettingsMetrics.PANEL_MAX_HEIGHT)
        val density = LocalDensity.current
        val roomX = with(density) { ((maxWidth - panelWidth) / 2f).toPx() }.coerceAtLeast(0f)
        val roomY = with(density) { ((maxHeight - panelHeight) / 2f).toPx() }.coerceAtLeast(0f)
        val dx = policy.panelDx.coerceIn(-roomX, roomX)
        val dy = policy.panelDy.coerceIn(-roomY, roomY)
        val onDragPanel: (Float, Float) -> Unit = { dragX, dragY ->
            val clampedX = (policy.panelDx + dragX).coerceIn(-roomX, roomX) - policy.panelDx
            val clampedY = (policy.panelDy + dragY).coerceIn(-roomY, roomY) - policy.panelDy
            policy.dragPanel(clampedX, clampedY)
        }
        val closing = LocalGlassClosing.current
        val scrimAlpha by animateFloatAsState(
            targetValue = if (closing) 0f else 1f,
            animationSpec = tween(
                if (closing) DesignTokens.GlassMotion.DIALOG_FADE_OUT_MS else DesignTokens.GlassMotion.DIALOG_FADE_IN_MS,
            ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(DesktopTheme.scrim.copy(alpha = DesktopTheme.scrim.alpha * scrimAlpha))
                .pointerInput(policy) { detectTapGestures { policy.close() } },
        )
        Column(
            Modifier
                .offset { IntOffset(dx.roundToInt(), dy.roundToInt()) }
                .width(panelWidth)
                .height(panelHeight)
                .glassSpring(role = DesignTokens.GlassMotion.SurfaceRole.DIALOG)
                .glassSurface(fill = DesktopTheme.settingsPanel)
                .pointerInput(Unit) { detectTapGestures { } }
                .pointerHoverIcon(PointerIcon.Default),
        ) {
            CompositionLocalProvider(
                LocalSettingsHelp provides help,
                LocalSettingsSearchQuery provides policy.query,
            ) {
                PreferencesTitleBar(policy = policy, customizedCount = customCount, onDrag = onDragPanel)
                SettingsModalBody(policy, searchFocus, palette, highlighterPalette, tablet, Modifier.weight(1f))
                PreferencesFooterBar(
                    statusText = policy.lastActionNotice ?: help.value.ifEmpty { "Changes apply immediately" },
                    hasNotice = policy.lastActionNotice != null,
                    onClose = policy::close,
                )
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

@Composable
private fun SettingsModalBody(
    policy: DesktopSettingsState,
    searchFocus: FocusRequester,
    palette: PaletteActions,
    highlighterPalette: PaletteActions,
    tablet: DesktopTablet?,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth()) {
        SettingsIndex(policy, searchFocus)
        Box(Modifier.width(1.dp).fillMaxHeight().background(DesktopTheme.borderSubtle))
        Column(Modifier.weight(1f).fillMaxHeight().background(DesktopTheme.settingsPanel)) {
            SettingsPanelHeader(policy)
            val searching = policy.query.isNotBlank()
            SettingsScrollPane(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                resetKey = if (searching) "search:${policy.query}" else policy.shownSection,
                contentPadding = Modifier.padding(horizontal = DesktopSpacing.space4, vertical = DesktopSpacing.space3),
            ) {
                Column(Modifier.fillMaxWidth().widthIn(max = SettingsMetrics.PAGE_MAX_WIDTH)) {
                    if (searching) {
                        SettingsSearchResults(policy, palette, highlighterPalette, tablet)
                    } else {
                        AnimatedContent(
                            targetState = policy.shownSection,
                            transitionSpec = { smoothSectionTransform(animateSize = false) },
                        ) { section ->
                            Column(Modifier.fillMaxWidth()) {
                                DesktopSettingPage(policy, palette, highlighterPalette, section, tablet = tablet)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Classic GTK3 draggable titlebar with icon, title, customized count badge, and close button. */
@Composable
private fun PreferencesTitleBar(
    policy: DesktopSettingsState,
    customizedCount: Int,
    onDrag: (Float, Float) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(TITLEBAR_HEIGHT)
            .background(DesktopTheme.bandAlt)
            .bandDivider(BandEdge.BOTTOM, DesktopTheme.borderSubtle)
            .pointerInput(policy) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                }
            }
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(15.dp)) {
            drawDesktopSettingsGlyph(DesktopSettingsGlyph.APPEARANCE, DesktopTheme.accent)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Preferences",
            color = DesktopTheme.ink,
            style = DesktopTheme.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (customizedCount > 0) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(DesktopTheme.controlShape)
                    .background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.accent.copy(alpha = 0.35f), DesktopTheme.controlShape)
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "$customizedCount customized",
                    color = DesktopTheme.accent,
                    style = DesktopTheme.label,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        DesktopIconButton(
            description = "Close preferences",
            onClick = policy::close,
            size = 24.dp,
            tooltip = "Close",
            shortcut = "Esc",
            modifier = Modifier.focusProperties { canFocus = false },
        ) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.inkSecondary)
            }
        }
    }
}

/** Compact section header inside the right content pane. */
@Composable
private fun SettingsPanelHeader(policy: DesktopSettingsState) {
    val searching = policy.query.isNotBlank()
    val section = policy.shownSection
    Column(
        Modifier
            .fillMaxWidth()
            .bandDivider(BandEdge.BOTTOM, DesktopTheme.borderSubtle)
            .padding(horizontal = DesktopSpacing.space4, vertical = 10.dp),
    ) {
        Text(
            text = if (searching) "Search results for “${policy.query.trim()}”" else (section?.title ?: "No settings found"),
            color = DesktopTheme.ink,
            style = DesktopTheme.subtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (searching) {
                "Matching controls across all sections. Clear search to return."
            } else {
                section?.summary ?: "Try searching for pressure, dial, theme, paper, or audio."
            },
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Left category navigation rail with search field and three desktop area groups. */
@Composable
private fun SettingsIndex(policy: DesktopSettingsState, searchFocus: FocusRequester) {
    val query = policy.query.trim()
    val matching = remember(query) {
        if (query.isEmpty()) DesktopSettingSection.ORDERED.toSet()
        else matchingSections(policy, query)
    }
    Column(Modifier.width(SettingsMetrics.INDEX_WIDTH).fillMaxHeight().background(DesktopTheme.sidebarBand)) {
        Box(
            Modifier
                .fillMaxWidth()
                .bandDivider(BandEdge.BOTTOM, DesktopTheme.borderSubtle)
                .padding(horizontal = DesktopSpacing.space2, vertical = 8.dp),
        ) {
            SettingsSearchField(
                query = policy.query,
                onQuery = policy::search,
                onFocus = { focused ->
                    policy.typing = focused
                    if (focused) policy.cancelArmed()
                },
                modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
            )
        }
        SettingsScrollPane(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            resetKey = "index",
            contentPadding = Modifier.padding(horizontal = DesktopSpacing.space2, vertical = DesktopSpacing.space2),
        ) {
            var firstArea = true
            for (area in DesktopSettingArea.entries) {
                val rows = DesktopSettingSection.ORDERED.filter { it.area == area }
                if (rows.isEmpty()) continue
                Text(
                    area.title,
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.eyebrow,
                    modifier = Modifier.padding(
                        start = DesktopSpacing.space3,
                        top = if (firstArea) DesktopSpacing.space1 else DesktopSpacing.space3,
                        bottom = DesktopSpacing.space1,
                    ),
                )
                firstArea = false
                for (section in rows) {
                    val dimmed = query.isNotEmpty() && section !in matching
                    Box(Modifier.alpha(if (dimmed) 0.42f else 1f)) {
                        SettingsSectionRow(
                            section = section,
                            selected = query.isEmpty() && section == policy.shownSection,
                            onClick = {
                                if (query.isNotEmpty()) policy.search("")
                                policy.show(section)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Full-width bottom footer carrying calm live feedback and a Secondary Close button. */
@Composable
private fun PreferencesFooterBar(
    statusText: String,
    hasNotice: Boolean,
    onClose: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(FOOTER_HEIGHT)
            .background(DesktopTheme.bandAlt)
            .bandDivider(BandEdge.TOP, DesktopTheme.borderSubtle)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (hasNotice) DesktopTheme.accent else DesktopTheme.inkMuted),
        )
        Text(
            text = statusText,
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        DesktopButton(
            label = "Close",
            variant = DesktopButtonVariant.Secondary,
            minHeight = 26.dp,
            style = DesktopTheme.label,
            onClick = onClose,
        )
    }
}

private val TITLEBAR_HEIGHT = 36.dp
private val FOOTER_HEIGHT = 36.dp
