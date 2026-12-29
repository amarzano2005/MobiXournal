package com.mobixournal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.render.ActiveShapeCandidates
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.ShapeCandidate
import com.mobixournal.render.activeShapeCandidates
import com.mobixournal.render.dismissShapeCandidates
import com.mobixournal.render.pickShapeCandidate
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlinx.coroutines.delay

/**
 * Compact floating glass pill exposing ranked multi-hypothesis shape candidates during hold-to-snap
 * and immediately after an ambiguous snap commit. Mounted in the canvas layer so Settings and
 * modal dialogs always cover it, and auto-dismisses after 4 s of inactivity.
 */
@Composable
internal fun ShapeCandidatesBarHost(
    surface: DrawingSurfaceView?,
    ui: EditorUiState,
    modifier: Modifier = Modifier,
) {
    var version by remember(surface) { mutableIntStateOf(0) }
    DisposableEffect(surface) {
        val state = surface?.shapeCandidates
        state?.onChanged = { version++ }
        onDispose {
            if (state?.onChanged != null) state.onChanged = null
        }
    }
    LaunchedEffect(
        ui.showSettings, ui.tool, ui.texPlacement, ui.expandedMathStudio,
        ui.showSaveAs, ui.exportAsOpen, ui.exportPdfOpen, ui.pageListOpen,
    ) {
        surface?.dismissShapeCandidates()
    }
    @Suppress("UNUSED_EXPRESSION")
    version
    val live = surface?.activeShapeCandidates()
    LaunchedEffect(live?.candidates, live?.selectedIndex, live?.isHolding) {
        if (live != null && !live.isHolding) {
            delay(CANDIDATES_AUTO_DISMISS_MS)
            surface?.dismissShapeCandidates()
        }
    }
    val visible = live != null && !ui.showSettings
    DialogPresence(visible) {
        val shown = rememberClosingArgument(live) ?: return@DialogPresence
        ShapeCandidatesBar(
            active = shown,
            onPick = { index -> surface?.pickShapeCandidate(index) },
            onDismiss = { surface?.dismissShapeCandidates() },
            modifier = modifier.liquidGlassSpringAnimation(
                origin = TransformOrigin(0.5f, 1f),
                role = DesignTokens.GlassMotion.SurfaceRole.POPOVER,
            ),
        )
    }
}

private const val CANDIDATES_AUTO_DISMISS_MS = 4_000L

@Composable
private fun ShapeCandidatesBar(
    active: ActiveShapeCandidates,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = chromeIsDark()
    FloatingSurface(modifier = modifier.padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            active.candidates.forEachIndexed { index, candidate ->
                ShapeCandidateChip(
                    candidate = candidate,
                    selected = index == active.selectedIndex,
                    dark = dark,
                    onClick = { onPick(index) },
                )
            }
            if (!active.isHolding) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = ChromeGlyph.CLOSE.imageVector(),
                        contentDescription = "Dismiss shape suggestions",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShapeCandidateChip(
    candidate: ShapeCandidate,
    selected: Boolean,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val bg = if (selected) scheme.primary.copy(alpha = 0.16f) else scheme.surface.copy(alpha = 0.0f)
    val border = if (selected) BorderStroke(1.dp, scheme.primary) else BorderStroke(1.dp, ModernTheme.hairlineBorder(dark))
    val tint = if (selected) scheme.primary else scheme.onSurface
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .background(bg)
            .border(border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = candidate.glyph.imageVector(),
            contentDescription = candidate.label,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = candidate.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
