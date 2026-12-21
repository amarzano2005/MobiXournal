package com.mobixournal.desktop.ink

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.PageBackdrop
import com.mobixournal.desktop.sheet.PagePicture
import com.mobixournal.desktop.sheet.SheetLayout
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.sheet.drawPaper
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.ColourPicker
import com.mobixournal.desktop.tools.PointerOwnership
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Page
import java.awt.Cursor
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import org.jetbrains.skia.Bitmap as SkiaBitmap
import org.jetbrains.skia.Surface as SkiaSurface

/** Callback pair for an active desktop eyedropper pick session. */
internal data class EyedropperRequest(
    val onPicked: (Int) -> Unit,
    val onCancelled: () -> Unit = {},
)

/** Live state driving the desktop smooth-loupe eyedropper overlay. */
internal class DesktopEyedropperState {
    var active by mutableStateOf<EyedropperRequest?>(null)
        private set

    fun start(onPicked: (Int) -> Unit, onCancelled: () -> Unit = {}) {
        active = EyedropperRequest(onPicked, onCancelled)
    }

    fun commit(argb: Int) {
        val current = active ?: return
        active = null
        current.onPicked(argb or 0xFF000000.toInt())
    }

    fun cancel(): Boolean {
        val current = active ?: return false
        active = null
        current.onCancelled()
        return true
    }
}

internal val LocalDesktopEyedropper = staticCompositionLocalOf<DesktopEyedropperState?> { null }

/** Magnified patch and centre pixel colour sampled from the active desktop canvas. */
internal data class DesktopEyedropperSample(
    val argb: Int,
    val patch: ImageBitmap,
)

/**
 * Sample a [patchPx]×[patchPx] optical patch centred at canvas pixel `(canvasX, canvasY)` with
 * `2×` magnification. Draws the cached PDF underlay before replaying [picture] because PDF sheets
 * record ink with `skipPdfUnderlay = true`.
 */
internal fun samplePagePatch(
    page: Page,
    picture: PagePicture?,
    backdrop: PageBackdrop?,
    viewport: Viewport,
    zoom: Float,
    density: Float,
    canvasX: Float,
    canvasY: Float,
    patchPx: Int = 29,
    magnify: Float = 2f,
    deskArgb: Int = DesktopTheme.desk.toArgb(),
): DesktopEyedropperSample? {
    if (patchPx < 1) return null
    val surface = SkiaSurface.makeRasterN32Premul(patchPx, patchPx)
    try {
        val native = surface.canvas
        native.clear(deskArgb)
        native.save()
        native.translate(patchPx / 2f, patchPx / 2f)
        native.scale(magnify, magnify)
        native.translate(-canvasX, -canvasY)

        val ox = viewport.offsetX * density
        val oy = viewport.offsetY * density
        val pxPerPt = zoom * density
        val bg = page.background
        if (bg is Background.Pdf && backdrop != null) {
            val wPx = (page.width * pxPerPt).toFloat()
            val hPx = (page.height * pxPerPt).toFloat()
            val frame = backdrop.pdfFrame(bg, page.width, page.height, pxPerPt, 0f, 0f, 1f, 1f)
            CanvasDrawScope().draw(
                density = Density(density),
                layoutDirection = LayoutDirection.Ltr,
                canvas = native.asComposeCanvas(),
                size = Size(wPx.coerceAtLeast(1f), hPx.coerceAtLeast(1f)),
            ) {
                withTransform({ translate(ox, oy) }) {
                    drawPaper(bg, page.width, page.height, pxPerPt, Size(wPx, hPx))
                }
                frame.base?.let { bmp ->
                    drawImage(
                        bmp,
                        dstOffset = IntOffset(floor(ox).toInt(), floor(oy).toInt()),
                        dstSize = IntSize(ceil(wPx).toInt().coerceAtLeast(1), ceil(hPx).toInt().coerceAtLeast(1)),
                    )
                }
                for (tile in frame.tiles) {
                    val l = floor(ox + tile.left * wPx).toInt()
                    val t = floor(oy + tile.top * hPx).toInt()
                    val r = ceil(ox + tile.right * wPx).toInt()
                    val b = ceil(oy + tile.bottom * hPx).toInt()
                    if (r > l && b > t) drawImage(tile.bitmap, dstOffset = IntOffset(l, t), dstSize = IntSize(r - l, b - t))
                }
            }
        }
        picture?.replayInto(native, ox, oy, zoom)
        native.restore()

        val bitmap = SkiaBitmap()
        bitmap.allocN32Pixels(patchPx, patchPx)
        surface.readPixels(bitmap, 0, 0)
        val center = patchPx / 2
        val argb = bitmap.getColor(center, center) or 0xFF000000.toInt()
        return DesktopEyedropperSample(argb = argb, patch = bitmap.asComposeImageBitmap())
    } finally {
        surface.close()
    }
}

/** Smooth-loupe crosshair overlay drawn over the active sheet while picking a colour from the page. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun BoxScope.DesktopEyedropperOverlay(
    tab: DesktopTab,
    sheet: SheetLayout,
    density: Float,
) {
    val state = LocalDesktopEyedropper.current ?: return
    if (state.active == null) return
    DisposableEffect(Unit) {
        PointerOwnership.take()
        onDispose { PointerOwnership.release() }
    }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var cursor by remember { mutableStateOf<Offset?>(null) }
    var sample by remember { mutableStateOf<DesktopEyedropperSample?>(null) }
    val uiDensity = LocalDensity.current
    val loupeDp = 84.dp
    val loupePx = with(uiDensity) { loupeDp.toPx() }
    val offsetPx = with(uiDensity) { 26.dp.toPx() }
    val edgePadPx = with(uiDensity) { 12.dp.toPx() }

    fun updateSample(pos: Offset) {
        cursor = pos
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return
        sample = samplePagePatch(
            page = page,
            picture = tab.livePicture,
            backdrop = tab.document.backdrop,
            viewport = sheet.liveViewport(tab.viewport),
            zoom = sheet.zoom,
            density = density,
            canvasX = pos.x,
            canvasY = pos.y,
        )
    }

    Box(
        Modifier
            .matchParentSize()
            .onSizeChanged { boxSize = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)), overrideDescendants = true)
            .onPointerEvent(PointerEventType.Enter) { event ->
                event.changes.firstOrNull()?.position?.let(::updateSample)
            }
            .onPointerEvent(PointerEventType.Move) { event ->
                event.changes.firstOrNull()?.let { it.consume(); updateSample(it.position) }
            }
            .onPointerEvent(PointerEventType.Press) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                change.consume()
                if (event.buttons.isSecondaryPressed) {
                    state.cancel()
                } else {
                    updateSample(change.position)
                    sample?.let { state.commit(it.argb) }
                }
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.floating, DesktopTheme.surfaceShape)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text("Pick colour from page — click to confirm", color = DesktopTheme.ink, style = DesktopTheme.body)
            Text("Esc", color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
        }
        val at = cursor
        val current = sample
        if (at != null && current != null) {
            DesktopEyedropperLoupe(at, current, boxSize, loupeDp, loupePx, offsetPx, edgePadPx)
        }
    }
}

@Composable
private fun DesktopEyedropperLoupe(
    at: Offset,
    current: DesktopEyedropperSample,
    boxSize: IntSize,
    loupeDp: androidx.compose.ui.unit.Dp,
    loupePx: Float,
    offsetPx: Float,
    edgePadPx: Float,
) {
    val rawX = if (at.x + offsetPx + loupePx + edgePadPx > boxSize.width) at.x - offsetPx - loupePx else at.x + offsetPx
    val rawY = if (at.y + offsetPx + loupePx + 30f + edgePadPx > boxSize.height) at.y - offsetPx - loupePx - 24f else at.y + offsetPx
    val left = rawX.coerceIn(edgePadPx, (boxSize.width - loupePx - edgePadPx).coerceAtLeast(edgePadPx))
    val top = rawY.coerceIn(edgePadPx, (boxSize.height - loupePx - edgePadPx).coerceAtLeast(edgePadPx))
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) },
    ) {
        Box(
            Modifier
                .size(loupeDp)
                .clip(CircleShape)
                .border(3.dp, Color(current.argb), CircleShape)
                .padding(3.dp)
                .clip(CircleShape)
                .border(1.dp, DesktopTheme.borderStrong, CircleShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(
                    image = current.patch,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
                val c = Offset(size.width / 2f, size.height / 2f)
                val arm = 6.dp.toPx()
                drawLine(Color.White, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 2.dp.toPx())
                drawLine(Color.White, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 2.dp.toPx())
                drawCircle(Color.Black.copy(alpha = 0.7f), radius = 3.dp.toPx(), center = c, style = Stroke(1.dp.toPx()))
            }
        }
        Box(
            Modifier
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.floating, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(ColourPicker.hex(current.argb), color = DesktopTheme.ink, style = DesktopTheme.numeric)
        }
    }
}
