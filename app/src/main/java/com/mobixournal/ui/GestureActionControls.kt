package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.mobixournal.render.BarrelAction
import com.mobixournal.render.EraserMode
import com.mobixournal.render.QuickAction

@Composable
internal fun QuickGestureControls(
    settings: AppSettings,
    trigger: GestureTrigger,
    onChange: (AppSettings) -> Unit,
) {
    val action = settings.quickGestureAction(trigger)
    val family = action.gestureFamily()
    SettingsCompactSelect(
        options = gestureActionOptions(allowRing = trigger == GestureTrigger.DOUBLE_CLICK),
        selected = family,
        label = ::quickActionLabel,
        onSelect = { onChange(settings.chooseQuickGesture(trigger, it)) },
    )
    GestureVariantControl(
        family = family,
        alternate = { shown ->
            val selected = if (shown == family) action else settings.gestureVariants[trigger]?.actionFor(shown) ?: shown
            settings.gestureAlternate(selected)
        },
        onSelect = { shown, alternate -> onChange(settings.chooseQuickGesture(trigger, gestureVariant(shown, alternate))) },
    )
}

@Composable
internal fun HeldGestureControls(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val action = settings.barrelAction
    val selected = if (action == BarrelAction.SELECT_LASSO) BarrelAction.SELECT else action
    SettingsCompactSelect(
        options = BarrelAction.entries.filter { it != BarrelAction.SELECT_LASSO },
        selected = selected,
        label = ::barrelActionLabel,
        onSelect = { onChange(settings.chooseHeldGesture(it)) },
    )
    val family = when (selected) {
        BarrelAction.ERASE -> QuickAction.TOGGLE_ERASER
        BarrelAction.SELECT -> QuickAction.TOGGLE_SELECT
        else -> QuickAction.NONE
    }
    GestureVariantControl(
        family = family,
        alternate = { shown ->
            if (shown == QuickAction.TOGGLE_ERASER) settings.barrelEraserMode == EraserMode.WHOLE_STROKE
            else action == BarrelAction.SELECT_LASSO || settings.gestureVariants[GestureTrigger.HELD]?.lasso == true
        },
        onSelect = { shown, alternate ->
            val next = if (shown == QuickAction.TOGGLE_ERASER) {
                settings.copy(barrelEraserMode = if (alternate) EraserMode.WHOLE_STROKE else EraserMode.STANDARD)
            } else {
                settings.chooseHeldSelection(alternate)
            }
            onChange(next)
        },
    )
}

/** Keep the selector in the same tile and retain its contents while the tile closes. */
@Composable
private fun GestureVariantControl(
    family: QuickAction,
    alternate: (QuickAction) -> Boolean,
    onSelect: (QuickAction, Boolean) -> Unit,
) {
    val visibleFamily = family.takeIf { it == QuickAction.TOGGLE_ERASER || it == QuickAction.TOGGLE_SELECT }
    var lastVisible by remember { mutableStateOf(visibleFamily) }
    SideEffect { if (visibleFamily != null) lastVisible = visibleFamily }
    AnimatedVisibility(
        visible = visibleFamily != null,
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
    ) {
        val shown = visibleFamily ?: lastVisible ?: return@AnimatedVisibility
        val eraser = shown == QuickAction.TOGGLE_ERASER
        val labels = if (eraser) "Partial" to "Whole stroke" else "Marquee" to "Lasso"
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (eraser) "Eraser mode" else "Selection mode",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingsSegmentedControl(
                options = listOf(false, true),
                selected = alternate(shown),
                label = { if (it) labels.second else labels.first },
                onSelect = { if (visibleFamily != null) onSelect(shown, it) },
            )
        }
    }
}
