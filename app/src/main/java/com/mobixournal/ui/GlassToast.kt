package com.mobixournal.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlinx.coroutines.delay

/** In-app glass toast dispatcher provided at the window root so overlays and settings never fall back to system Toast. */
val LocalShowToast = compositionLocalOf<(String) -> Unit> { {} }

/**
 * Floating-glass notification pill anchored near the bottom edge, complying with
 * `docs/interface-contract.md` (`FloatingSurface`: `floatingPanelAlpha` fill, `floatingRim` at 20 dp
 * corner, 6 dp lift, and synchronized [DialogPresence] + [liquidGlassSpringAnimation] open/close).
 */
@Composable
fun GlassToastHost(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(2800L)
            onDismiss()
        }
    }

    DialogPresence(message != null) {
        val shown = rememberClosingArgument(message) ?: return@DialogPresence
        Box(
            modifier = modifier
                .navigationBarsPadding()
                .padding(bottom = 24.dp, start = 24.dp, end = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            FloatingSurface(
                modifier = Modifier.liquidGlassSpringAnimation(
                    origin = TransformOrigin(0.5f, 1f),
                ),
            ) {
                Text(
                    text = shown,
                    style = MaterialTheme.typography.bodyMedium,
                    color = rememberChromeInk(),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}
