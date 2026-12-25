package com.mobixournal.desktop.tools

import com.mobixournal.design.DesignTokens
import com.mobixournal.design.ImportCardLayout
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Standard desktop dialog widths. */
internal enum class DialogWidth(val dp: Dp) {
    /** One decision and two or three answers (`Save your changes?`, `Rename layer`). */
    Compact(360.dp),

    /** Ordinary card: title, body, and footer answers. */
    Standard(420.dp),

    /** Card carrying a grid or preview beside its controls. */
    Wide(520.dp),

    /** Two-column studio dialog (unified Page setup with live sheet preview). */
    Studio(640.dp),

    /** Spacious two-column studio dialog (Import PDF). */
    StudioWide(740.dp),
}

/**
 * Classic GTK3 modal dialog frame shared by every desktop dialog.
 *
 * Renders a full-window scrim, centered titlebar with optional `×` close button, crisp `1 dp`
 * dividers, padded body, and right-aligned button footer. Respects the full requested [DialogWidth]
 * (only clamped to the available window width minus edge margin) and handles `Esc` dismissal cleanly.
 */
@Composable
internal fun DesktopDialogFrame(
    title: String,
    width: DialogWidth = DialogWidth.Standard,
    subtitle: String? = null,
    dismissOnOutside: Boolean = false,
    dismissOnEscape: Boolean = true,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialFocus: FocusRequester? = null,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closing = LocalGlassClosing.current
    DisposableEffect(Unit) {
        PointerOwnership.take()
        onDispose { PointerOwnership.release() }
    }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (closing) 0f else 1f,
        animationSpec = tween(
            if (closing) DesignTokens.GlassMotion.DIALOG_FADE_OUT_MS else DesignTokens.GlassMotion.DIALOG_FADE_IN_MS,
        ),
    )
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(dismissOnOutside) {
                detectTapGestures { if (dismissOnOutside) onDismiss() }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimAlpha }
                .background(DesktopTheme.scrim),
        )
        val room = (maxWidth - ImportCardLayout.EDGE_DP.dp * 2).coerceAtLeast(0.dp)
        val card = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { (initialFocus ?: card).requestFocus() } }
        Column(
            modifier
                .width(minOf(width.dp, room))
                .heightIn(max = (maxHeight - ImportCardLayout.EDGE_DP.dp * 2).coerceAtLeast(0.dp))
                .focusRequester(card)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (dismissOnEscape && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .glassSpring(role = DesignTokens.GlassMotion.SurfaceRole.DIALOG)
                .glassSurface()
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            DialogTitleBar(title = title, showClose = dismissOnEscape, onDismiss = onDismiss)
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.borderSubtle))
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (subtitle != null) {
                    Text(subtitle, color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
                    Spacer(Modifier.height(10.dp))
                }
                content()
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.borderSubtle))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(DesktopTheme.bandAlt)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = footer,
            )
        }
    }
}

@Composable
private fun DialogTitleBar(
    title: String,
    showClose: Boolean,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(DesktopTheme.bandAlt)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            color = DesktopTheme.ink,
            style = DesktopTheme.heading,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = if (showClose) 28.dp else 0.dp),
        )
        if (showClose) {
            Box(Modifier.align(Alignment.CenterEnd)) {
                DesktopIconButton(
                    description = "Close",
                    onClick = onDismiss,
                    size = 24.dp,
                    tooltip = "Close",
                    modifier = Modifier.focusProperties { canFocus = false },
                ) {
                    Canvas(Modifier.size(12.dp)) {
                        drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.inkSecondary)
                    }
                }
            }
        }
    }
}
