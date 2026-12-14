package com.mobixournal.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.floatingRim
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberGlassSurfaceColor

/**
 * Coordinates Android system bars when Focus mode (`fullPage`) toggles: hides status and
 * navigation bars using transient swipe reveal while active and restores them on exit or disposal.
 *
 * The platform owns the screen edges: a drag that starts on an edge always reveals the bars for a
 * moment, and no app can refuse that gesture. So the effect watches the window's inset visibility
 * and hides the bars on the next main-loop turn — before the reveal can draw — which keeps a stray
 * pen or finger drag from leaving a status bar and a gesture handle over the page. If a hide lands
 * while the finger still holds the bars on screen it is repeated, at most [REHIDE_ATTEMPTS] times:
 * the system ends a transient reveal by itself too, a few seconds later, so a reveal that will not
 * go away is left to that timeout instead of being fought forever.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun FocusModeEffect(
    active: Boolean,
    hideNavigationBar: Boolean = false,
    onRepaint: () -> Unit = {},
) {
    val view = LocalView.current
    val context = LocalContext.current

    val systemBars = WindowInsetsCompat.Type.systemBars()
    val barsToHide = (if (active) systemBars else 0) or
        (if (hideNavigationBar) WindowInsetsCompat.Type.navigationBars() else 0)
    val barsToShow = systemBars and barsToHide.inv()
    val hideActive = barsToHide != 0

    DisposableEffect(active, hideNavigationBar, view) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (window == null || controller == null) return@DisposableEffect onDispose {}

        val handler = Handler(Looper.getMainLooper())
        val decor = window.decorView
        val hideBars = { controller.hide(barsToHide) }

        // One reveal runs at most REHIDE_ATTEMPTS hides; the running flag keeps a second reveal,
        // or the insets dispatch that follows each hide, from stacking a second retry loop.
        var retrying = false
        var attempts = 0
        val rehide = object : Runnable {
            override fun run() {
                if (!hideActive) {
                    retrying = false
                    return
                }
                attempts++
                hideBars()
                val stillShowing = decor.rootWindowInsets?.let {
                    WindowInsetsCompat.toWindowInsetsCompat(it).isVisible(barsToHide)
                } == true
                if (stillShowing && attempts < REHIDE_ATTEMPTS) {
                    handler.postDelayed(this, REHIDE_INTERVAL_MS)
                } else {
                    retrying = false
                }
            }
        }

        if (hideActive) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hideBars()
            if (barsToShow != 0) controller.show(barsToShow)
            decor.setOnApplyWindowInsetsListener { _, insets ->
                val barsVisible = WindowInsetsCompat.toWindowInsetsCompat(insets)
                    .isVisible(barsToHide)
                if (barsVisible && !retrying) {
                    retrying = true
                    attempts = 0
                    // Posted, not called here: hiding from inside the insets dispatch re-enters the
                    // controller. One main-loop turn later nothing of the reveal has been drawn yet.
                    handler.post(rehide)
                }
                insets
            }
        } else {
            decor.setOnApplyWindowInsetsListener(null)
            controller.show(systemBars)
        }
        onDispose {
            handler.removeCallbacksAndMessages(null)
            retrying = false
            if (hideActive) {
                decor.setOnApplyWindowInsetsListener(null)
                controller.show(barsToHide)
            }
        }
    }
}

/** How long a retry waits before it looks again — only between retries, never before the first. */
private const val REHIDE_INTERVAL_MS = 120L

/** How many hides one reveal may take before the system's own timeout is left to finish it. */
private const val REHIDE_ATTEMPTS = 10

/**
 * Keeps the screen awake while [enabled], through `View.keepScreenOn` — the window-level
 * `FLAG_KEEP_SCREEN_ON` a page of notes needs when the writing session outlasts the display
 * timeout. This is the only "always on" an app can ask for: the system's Always-on Display is
 * the display's own setting and no app can turn it on. Not persisted; the caller owns the state.
 */
@Composable
internal fun KeepScreenOnEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled, view) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * The one place the editor screen hands the window its system state: the immersive bars of Focus
 * mode ([FocusModeEffect]) and the awake display ([KeepScreenOnEffect]). The two stay separate
 * effects; this is their shared call site.
 */
@Composable
internal fun EditorWindowEffect(
    active: Boolean,
    hideNavigationBar: Boolean = false,
    keepScreenOn: Boolean = false,
    onRepaint: () -> Unit = {},
) {
    FocusModeEffect(active = active, hideNavigationBar = hideNavigationBar, onRepaint = onRepaint)
    KeepScreenOnEffect(enabled = keepScreenOn)
}

/**
 * Floating frosted-glass pill shown while Focus mode is active so touch/stylus users can exit
 * immersive view with a single tap without relying on hardware keys or the system Back gesture.
 */
@Composable
internal fun FocusModeExitButton(
    visible: Boolean,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val glassColor = rememberGlassSurfaceColor()
    val ink = rememberChromeInk()
    val slideOffsetPx = with(LocalDensity.current) { 12.dp.toPx() }
    Box(modifier = modifier.displayCutoutPadding().padding(top = 12.dp, end = 12.dp)) {
        DialogPresence(visible) {
            val closing = LocalFloatingSurfaceClosing.current
            val enterProgress = remember { Animatable(0f) }
            LaunchedEffect(closing) {
                enterProgress.animateTo(
                    targetValue = if (!closing) 1f else 0f,
                    animationSpec = if (!closing) {
                        tween(220, delayMillis = 70, easing = FastOutSlowInEasing)
                    } else {
                        tween(140, easing = FastOutSlowInEasing)
                    },
                )
            }
            Surface(
                shape = shape,
                color = glassColor,
                tonalElevation = 0.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .graphicsLayer {
                        translationY = -(1f - enterProgress.value) * slideOffsetPx
                    }
                    .liquidGlassSpringAnimation(
                        expanded = !closing,
                        origin = TransformOrigin(1f, 0f),
                    )
                    .floatingRim(18.dp)
                    .clip(shape)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Exit focus mode"
                    }
                    .clickable(onClick = onExit),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FullscreenExit,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Exit focus",
                        style = MaterialTheme.typography.labelMedium,
                        color = ink,
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
