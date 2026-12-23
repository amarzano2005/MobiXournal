package com.mobixournal.desktop.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.mobixournal.design.DesignTokens
import kotlinx.coroutines.launch

/** Shared near-critically damped arrival from `DesignTokens.GlassMotion` (no desktop overshoot). */
private val EntranceSpec = DesignTokens.GlassMotion.spec(DesignTokens.GlassMotion.SurfaceRole.DIALOG)

private val EntranceSpring = spring<Float>(
    dampingRatio = EntranceSpec.openDamping,
    stiffness = EntranceSpec.openStiffness,
)

/**
 * One slot on screen, arriving: the entry screen settles in when the last tab closes, and the page
 * settles in when a document opens, so neither swap is a cut.
 *
 * [key] is what counts as "the other surface" — the window passes whether it has a document open — and a
 * change of it replays the arrival. Only the surface that arrives is animated: the one leaving is drawn
 * from live state, and a closed document has nothing left to paint, so it is gone on the same frame.
 */
@Composable
internal fun ScreenEntrance(key: Any, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(1f) }
    // Only a **change** of surface arrives: the first composition is already where the window belongs, and
    // animating it would make a document restored at startup start invisible.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (!settled) {
            settled = true
            return@LaunchedEffect
        }
        scale.snapTo(EntranceSpec.startScale)
        alpha.snapTo(0f)
        launch { scale.animateTo(1f, EntranceSpring) }
        alpha.animateTo(1f, tween(EntranceSpec.fadeInMs))
    }
    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            this.alpha = alpha.value
        },
    ) {
        content()
    }
}
