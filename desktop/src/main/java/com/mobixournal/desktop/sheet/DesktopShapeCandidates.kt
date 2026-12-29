package com.mobixournal.desktop.sheet

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.PointerOwnership
import com.mobixournal.desktop.tools.desktopSurfaceFade
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.pointerBarrier
import com.mobixournal.desktop.tools.rememberClosingValue
import com.mobixournal.render.ActiveShapeCandidates
import com.mobixournal.render.ShapeCandidate
import com.mobixournal.render.ShapeCandidates
import kotlinx.coroutines.delay

/**
 * Per-tab state for the live multi-hypothesis shape candidate pill and Surface Dial cycling.
 * Bridges both live hold-to-snap previews and post-snap replacements without erasing raw ink.
 */
internal class DesktopShapeCandidateState {
    var active: ActiveShapeCandidates? by mutableStateOf(null)
        private set

    private var onHoldPick: ((Int) -> Unit)? = null
    private var onPostSnapPick: ((Int) -> Unit)? = null

    val hasCandidates: Boolean get() = active?.shouldShowPill == true

    fun beginHold(candidates: List<ShapeCandidate>, selectedIndex: Int, onPick: (Int) -> Unit) {
        if (!ShapeCandidates.shouldShowPill(candidates, isHolding = true)) {
            dismiss()
            return
        }
        onPostSnapPick = null
        onHoldPick = onPick
        active = ActiveShapeCandidates(candidates, selectedIndex.coerceIn(0, candidates.lastIndex), isHolding = true)
    }

    fun recordPostSnap(candidates: List<ShapeCandidate>, selectedIndex: Int, onPick: (Int) -> Unit) {
        if (!ShapeCandidates.shouldShowPill(candidates, isHolding = false)) {
            dismiss()
            return
        }
        onHoldPick = null
        onPostSnapPick = onPick
        active = ActiveShapeCandidates(candidates, selectedIndex.coerceIn(0, candidates.lastIndex), isHolding = false)
    }

    fun select(index: Int): Boolean {
        val current = active ?: return false
        if (index !in current.candidates.indices) return false
        active = current.copy(selectedIndex = index)
        if (current.isHolding) onHoldPick?.invoke(index) else onPostSnapPick?.invoke(index)
        return true
    }

    /** Steps circularly by [delta] (used by Surface Dial rotation) and returns the selected label. */
    fun step(delta: Int): String? {
        val current = active ?: return null
        val next = current.step(delta)
        active = next
        if (current.isHolding) onHoldPick?.invoke(next.selectedIndex) else onPostSnapPick?.invoke(next.selectedIndex)
        return next.selected?.label
    }

    fun dismiss() {
        onHoldPick = null
        onPostSnapPick = null
        active = null
    }
}

/**
 * Compact Classic GTK3 bottom candidate pill matching `DesktopSplineBar` and `DesktopMotion`.
 * Uses pure-alpha `GlassPresence` fade (`80 / 60 ms`), catalogue glyphs via `drawToolGlyph`,
 * and `"Keep ink"` to restore the raw freehand stroke.
 */
@Composable
internal fun DesktopShapeCandidatesBar(
    state: DesktopShapeCandidateState,
    dismissKey: Any? = null,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(dismissKey) {
        if (dismissKey != null) state.dismiss()
    }
    val pageIsLive = PointerOwnership.pageIsLive
    LaunchedEffect(pageIsLive) {
        if (!pageIsLive) state.dismiss()
    }
    val active = state.active
    LaunchedEffect(active?.candidates, active?.selectedIndex, active?.isHolding) {
        if (active != null && !active.isHolding) {
            delay(DESKTOP_CANDIDATES_AUTO_DISMISS_MS)
            state.dismiss()
        }
    }
    val shown = rememberClosingValue(active)
    GlassPresence(visible = active != null && pageIsLive) {
        val current = shown ?: return@GlassPresence
        val barrier = pointerBarrier()
        Row(
            modifier = modifier
                .then(barrier)
                .desktopSurfaceFade()
                .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            current.candidates.forEachIndexed { index, candidate ->
                DesktopShapeCandidateChip(
                    candidate = candidate,
                    selected = index == current.selectedIndex,
                    onClick = { state.select(index) },
                )
            }
            if (!current.isHolding) {
                BarButton(
                    glyph = ChromeGlyph.CLOSE,
                    enabled = true,
                    tooltip = "Dismiss shape suggestions",
                    shortcut = "",
                ) {
                    state.dismiss()
                }
            }
        }
    }
}

@Composable
private fun DesktopShapeCandidateChip(
    candidate: ShapeCandidate,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = DesktopTheme.controlShape
    val bg = if (selected) DesktopTheme.activeSlot else Color.Transparent
    val border = if (selected) DesktopTheme.accent else DesktopTheme.borderSubtle
    val tint = if (selected) DesktopTheme.accent else DesktopTheme.ink
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(14.dp)) { drawToolGlyph(candidate.glyph, tint) }
        Text(
            text = candidate.label,
            color = tint,
            style = DesktopTheme.label.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            maxLines = 1,
        )
    }
}

private const val DESKTOP_CANDIDATES_AUTO_DISMISS_MS = 4_000L
