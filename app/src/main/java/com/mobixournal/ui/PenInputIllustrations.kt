package com.mobixournal.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal const val GESTURE_PREVIEW_PERIOD_MS = 1350
private const val FIRST_CONTACT_MS = 240f
private const val SECOND_CONTACT_MS = 450f
private const val TRAVEL_MS = 85f
private const val RIPPLE_MS = 190f

internal enum class GestureTap(val fingers: Int) {
    Double(1),
    TwoFingers(2),
    ThreeFingers(3),
}

internal data class GestureTapFrame(val lift: Float, val ripple: Float?)

/** One position for the whole group of fingers, with a ripple that starts only on contact. */
internal fun gestureTapFrame(tap: GestureTap, timeMs: Float): GestureTapFrame {
    if (timeMs >= GESTURE_PREVIEW_PERIOD_MS) return GestureTapFrame(lift = 0f, ripple = 0f)

    val sinceFirst = timeMs - FIRST_CONTACT_MS
    val sinceSecond = if (tap == GestureTap.Double) timeMs - SECOND_CONTACT_MS else Float.POSITIVE_INFINITY
    val lift = (minOf(abs(sinceFirst), abs(sinceSecond)) / TRAVEL_MS).coerceAtMost(1f)
    val latestContact = if (sinceSecond >= 0f && sinceSecond.isFinite()) sinceSecond else sinceFirst
    val ripple = if (latestContact in 0f..<RIPPLE_MS) latestContact / RIPPLE_MS else null
    return GestureTapFrame(lift, ripple)
}

@Composable
internal fun GestureTapIllustration(tap: GestureTap) {
    var visible by remember { mutableStateOf(false) }
    val phase = if (visible) {
        rememberInfiniteTransition(label = "gesture preview").animateFloat(
            initialValue = 0f,
            targetValue = GESTURE_PREVIEW_PERIOD_MS.toFloat(),
            animationSpec = infiniteRepeatable(tween(GESTURE_PREVIEW_PERIOD_MS, easing = LinearEasing)),
            label = "tap phase",
        )
    } else null
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val fill = MaterialTheme.colorScheme.surfaceContainerHigh
    val finger = remember { fingertipPath() }
    val nail = remember { fingertipNail() }

    Box(
        modifier = Modifier.fillMaxWidth().height(56.dp).onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInWindow()
            visible = bounds.width > 0f && bounds.height > 0f
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.widthIn(max = 104.dp).fillMaxWidth().height(56.dp)) {
            val frame = gestureTapFrame(tap, phase?.value ?: GESTURE_PREVIEW_PERIOD_MS.toFloat())
            drawIllustration(width = 104f, height = 56f) {
                val span = (tap.fingers - 1) * 23f
                val start = (104f - span) / 2f - if (tap == GestureTap.Double) 12f else 0f
                val glass = 44f
                drawLine(ink.copy(alpha = 0.50f), Offset(start - 16f, glass), Offset(start + span + 25f, glass), 1f)
                repeat(tap.fingers) { index ->
                    val x = start + index * 23f
                    frame.ripple?.let { progress -> drawTapRipple(accent, Offset(x, glass), progress) }
                    translate(x, -frame.lift * 7f) {
                        drawPath(finger, fill)
                        drawPath(finger, ink, style = Stroke(1.25f))
                        drawPath(nail, ink.copy(alpha = 0.65f), style = Stroke(0.85f, cap = StrokeCap.Round))
                    }
                }
            }
        }
        if (tap == GestureTap.Double) {
            Text(
                "×2",
                modifier = Modifier.padding(start = 55.dp, top = 10.dp).clearAndSetSemantics {},
                style = MaterialTheme.typography.labelSmall,
                color = ink,
            )
        }
    }
}

private fun fingertipPath(): Path = Path().apply {
    moveTo(13f, 12f)
    lineTo(24f, 15f)
    cubicTo(21f, 22f, 15f, 27f, 12f, 33f)
    cubicTo(9f, 39f, 6f, 44f, 0f, 44f)
    cubicTo(-5f, 44f, -9f, 41f, -7f, 35f)
    cubicTo(-4f, 27f, 6f, 20f, 13f, 12f)
    close()
}

private fun fingertipNail(): Path = Path().apply {
    moveTo(-6f, 36f)
    cubicTo(-2f, 32f, 4f, 33f, 7f, 36f)
    cubicTo(6f, 40f, 2f, 43f, -2f, 42f)
}

private fun DrawScope.drawTapRipple(accent: Color, center: Offset, progress: Float) {
    val radius = 7f + 6f * progress
    val height = radius * 0.42f
    drawOval(
        accent.copy(alpha = 0.14f * (1f - progress)),
        topLeft = Offset(center.x - radius, center.y - height),
        size = Size(radius * 2f, height * 2f),
    )
    drawOval(
        accent.copy(alpha = 0.85f * (1f - progress)),
        topLeft = Offset(center.x - radius, center.y - height),
        size = Size(radius * 2f, height * 2f),
        style = Stroke(1.1f),
    )
}

@Composable
internal fun PenSideButtonIllustration(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val barrel = MaterialTheme.colorScheme.surfaceContainerHigh
    val grip = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.widthIn(max = 252.dp).fillMaxWidth().height(58.dp)) {
        Canvas(Modifier.matchParentSize()) {
            drawIllustration(width = 252f, height = 58f) {
                rotate(-6f, pivot = Offset(130f, 34f)) { drawStylus(ink, accent, barrel, grip) }
                drawLine(ink, Offset(85f, 16f), Offset(74f, 39f), strokeWidth = 1f)
                drawCircle(ink, radius = 1.5f, center = Offset(74f, 39f))
            }
        }
        Text(
            "Side button",
            modifier = Modifier.padding(start = 84.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.labelSmall,
            color = ink,
        )
    }
}

private fun DrawScope.drawStylus(ink: Color, accent: Color, barrel: Color, grip: Color) {
    val outline = Stroke(width = 1.25f)
    val body = Path().apply {
        moveTo(14f, 34f)
        cubicTo(14f, 33.2f, 15f, 32.7f, 17f, 32.5f)
        cubicTo(30f, 31.5f, 39f, 26f, 52f, 26f)
        lineTo(220f, 26f)
        cubicTo(232f, 26f, 232f, 42f, 220f, 42f)
        lineTo(52f, 42f)
        cubicTo(39f, 42f, 30f, 36.5f, 17f, 35.5f)
        cubicTo(15f, 35.3f, 14f, 34.8f, 14f, 34f)
        close()
    }
    val nose = Path().apply {
        moveTo(13f, 26f)
        lineTo(52f, 26f)
        cubicTo(55f, 30f, 55f, 38f, 52f, 42f)
        lineTo(13f, 42f)
        close()
    }
    drawPath(body, barrel)
    clipPath(body) {
        drawPath(nose, grip)
        drawRect(ink, topLeft = Offset(13f, 30f), size = Size(10f, 8f))
    }
    drawPath(body, ink, style = outline)
    drawLine(ink.copy(alpha = 0.60f), Offset(215f, 26f), Offset(215f, 42f), 1f)
    drawRoundRect(accent, Offset(62f, 30.5f), Size(24f, 7f), CornerRadius(3.5f))
}

private fun DrawScope.drawIllustration(width: Float, height: Float, content: DrawScope.() -> Unit) {
    val factor = minOf(size.width / width, size.height / height)
    withTransform({
        translate((size.width - width * factor) / 2f, (size.height - height * factor) / 2f)
        scale(factor, factor, pivot = Offset.Zero)
    }, content)
}

