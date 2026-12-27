package com.mobixournal.desktop.ink

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.desktopSurfaceFade
import com.mobixournal.desktop.tools.rememberClosingValue
import kotlinx.coroutines.delay

/** Transient UI state for [DialHudOverlay]; idle when [reading] is null (`0 paints/s`). */
internal class DialHudState {
    var reading by mutableStateOf<DialHudReading?>(null)
        private set

    fun show(next: DialHudReading?) {
        if (next != null) reading = next
    }

    fun clear() {
        reading = null
    }
}

/**
 * Compact, click-through Classic GTK3 readout shown briefly at the bottom-centre of the canvas
 * while rotating or switching the wheel/dial. Carries zero pointer modifiers so it never steals
 * pen, mouse, or wheel input from the sheet underneath.
 */
@Composable
internal fun BoxScope.DialHudOverlay(hud: DialHudState?) {
    val active = hud?.reading
    LaunchedEffect(active?.revision) {
        if (active != null) {
            delay(HUD_TIMEOUT_MS)
            hud.clear()
        }
    }
    val shown = rememberClosingValue(active)
    GlassPresence(visible = active != null) {
        val current = shown ?: return@GlassPresence
        val shape = DesktopTheme.controlShape
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .desktopSurfaceFade()
                .clip(shape)
                .background(DesktopTheme.glass, shape)
                .border(1.dp, DesktopTheme.hairline, shape)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (current.widthDotPt != null) {
                val dotDp = (current.widthDotPt * 1.4f + 3f).coerceIn(4f, 14f).dp
                Box(
                    modifier = Modifier
                        .size(dotDp)
                        .clip(CircleShape)
                        .background(DesktopTheme.ink, CircleShape),
                )
            }
            Text(
                text = current.title,
                color = DesktopTheme.ink,
                style = DesktopTheme.label,
                maxLines = 1,
            )
            if (!current.detail.isNullOrBlank()) {
                Text(
                    text = "·",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                )
                Text(
                    text = current.detail,
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.label,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val HUD_TIMEOUT_MS = 950L
