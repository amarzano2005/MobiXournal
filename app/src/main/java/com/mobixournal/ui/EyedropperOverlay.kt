package com.mobixournal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.render.CanvasEyedropperSampler
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.EyedropperSample
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.microFloatSpec
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlin.math.roundToInt

/** Launches the live on-canvas eyedropper from any colour popover or dialog. */
val LocalEyedropperLauncher = staticCompositionLocalOf<((onPicked: (Int) -> Unit, onCancelled: () -> Unit) -> Unit)?> { null }

/**
 * Full-screen live smooth-loupe eyedropper overlay: drag over the canvas to inspect a magnified
 * circular optical loupe (no pixel-grid overlay), release to commit the sampled ARGB colour.
 */
@Composable
internal fun BoxScope.EyedropperOverlay(
    ui: EditorUiState,
    surface: DrawingSurfaceView?,
) {
    DialogPresence(ui.eyedropper != null) {
        val session = rememberClosingArgument(ui.eyedropper) ?: return@DialogPresence
        EyedropperActiveLayer(
            session = session,
            closing = LocalFloatingSurfaceClosing.current,
            ui = ui,
            surface = surface,
        )
    }
}

@Composable
private fun EyedropperActiveLayer(
    session: EyedropperSession,
    closing: Boolean,
    ui: EditorUiState,
    surface: DrawingSurfaceView?,
) {
    val overlayAlphaState = animateFloatAsState(
        targetValue = if (closing) 0f else 1f,
        animationSpec = microFloatSpec(),
        label = "eyedropperAlpha",
    )
    val dark = chromeIsDark()
    val density = LocalDensity.current
    val loupeDiameter = 88.dp
    val loupePx = with(density) { loupeDiameter.toPx() }
    val offsetYPx = with(density) { 84.dp.toPx() }
    val topFlipThresholdPx = with(density) { 116.dp.toPx() }
    val edgePadPx = with(density) { 12.dp.toPx() }

    val sampler = remember(session, surface) { surface?.let { CanvasEyedropperSampler(it) } }
    DisposableEffect(sampler) { onDispose { sampler?.close() } }

    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var pointerPos by remember { mutableStateOf<Offset?>(null) }
    var sample by remember { mutableStateOf<EyedropperSample?>(null) }

    fun sampleAt(local: Offset) {
        pointerPos = local
        if (sampler == null || surface == null) return
        val surfLoc = IntArray(2)
        surface.getLocationInWindow(surfLoc)
        val viewX = overlayOrigin.x + local.x - surfLoc[0]
        val viewY = overlayOrigin.y + local.y - surfLoc[1]
        sampler.sample(viewX, viewY)?.let { sample = it }
    }

    fun cancel() {
        ui.eyedropper = null
        session.onCancelled()
    }

    if (!closing) {
        BackHandler(onBack = ::cancel)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlphaState.value }
            .onGloballyPositioned {
                overlayOrigin = it.positionInWindow()
                overlaySize = it.size
            }
            .eyedropperDragModifier(
                enabled = !closing,
                session = session,
                sampler = sampler,
                onSample = ::sampleAt,
                onFinish = {
                    val picked = sample?.argb
                    ui.eyedropper = null
                    if (picked != null) session.onPicked(picked) else session.onCancelled()
                },
            ),
    ) {
        EyedropperHintPill(
            dark = dark,
            onCancel = ::cancel,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp)
                .liquidGlassSpringAnimation(
                    origin = TransformOrigin(0.5f, 0f),
                    role = DesignTokens.GlassMotion.SurfaceRole.POPOVER,
                ),
        )
        val currentPos = pointerPos
        val currentSample = sample
        if (currentPos != null && currentSample != null) {
            EyedropperLoupe(
                currentPos = currentPos,
                currentSample = currentSample,
                overlaySize = overlaySize,
                loupeDiameter = loupeDiameter,
                loupePx = loupePx,
                offsetYPx = offsetYPx,
                topFlipThresholdPx = topFlipThresholdPx,
                edgePadPx = edgePadPx,
                dark = dark,
            )
        }
    }
}

private fun Modifier.eyedropperDragModifier(
    enabled: Boolean,
    session: EyedropperSession,
    sampler: CanvasEyedropperSampler?,
    onSample: (Offset) -> Unit,
    onFinish: () -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    this.pointerInput(session, sampler) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            onSample(down.position)
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                onSample(change.position)
                if (!change.pressed) break
            }
            onFinish()
        }
    }
}

@Composable
private fun EyedropperHintPill(dark: Boolean, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = ModernTheme.floatingSurface(dark),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Text(
                "Drag to sample, release to pick",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    ChromeGlyph.CLOSE.imageVector(),
                    contentDescription = "Cancel colour pick",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun EyedropperLoupe(
    currentPos: Offset,
    currentSample: EyedropperSample,
    overlaySize: IntSize,
    loupeDiameter: androidx.compose.ui.unit.Dp,
    loupePx: Float,
    offsetYPx: Float,
    topFlipThresholdPx: Float,
    edgePadPx: Float,
    dark: Boolean,
) {
    val half = loupePx / 2f
    val targetY = if (currentPos.y < topFlipThresholdPx) currentPos.y + offsetYPx - half else currentPos.y - offsetYPx - half
    val maxLeft = (overlaySize.width - loupePx - edgePadPx).coerceAtLeast(edgePadPx)
    val maxTop = (overlaySize.height - loupePx - edgePadPx).coerceAtLeast(edgePadPx)
    val left = (currentPos.x - half).coerceIn(edgePadPx, maxLeft)
    val top = targetY.coerceIn(edgePadPx, maxTop)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) },
    ) {
        Box(
            modifier = Modifier
                .size(loupeDiameter)
                .clip(CircleShape)
                .border(3.dp, Color(currentSample.argb), CircleShape)
                .padding(3.dp)
                .clip(CircleShape)
                .border(1.dp, ModernTheme.hairlineBorder(dark), CircleShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val img = currentSample.patch.asImageBitmap()
                drawImage(image = img, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
                val c = Offset(size.width / 2f, size.height / 2f)
                val arm = 6.dp.toPx()
                drawLine(Color.White, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 2.dp.toPx())
                drawLine(Color.White, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 2.dp.toPx())
                drawCircle(Color.Black.copy(alpha = 0.7f), radius = 3.dp.toPx(), center = c, style = Stroke(1.dp.toPx()))
            }
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(ModernTheme.floatingSurface(dark))
                .border(1.dp, ModernTheme.hairlineBorder(dark), CircleShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(argbToHex(currentSample.argb), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
