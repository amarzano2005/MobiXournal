package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.mobixournal.format.model.Page
import kotlin.math.roundToInt

/**
 * Capture a lightweight downscaled snapshot of this canvas's visible viewport so Split View can
 * slide Pane 1 out (and back in) as pure Compose GPU content at 144 Hz without moving a
 * `SurfaceView` or flashing a black hole.
 */
internal fun DrawingSurfaceView.captureStandInBitmap(maxWidthPx: Int = 540): Bitmap? {
    val w = width
    val h = height
    if (w <= 0 || h <= 0 || layout.boxes.isEmpty()) return null
    val scale = if (w > maxWidthPx) maxWidthPx.toFloat() / w else 1f
    val dstW = (w * scale).roundToInt().coerceAtLeast(1)
    val dstH = (h * scale).roundToInt().coerceAtLeast(1)
    return runCatching {
        val bmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        canvas.drawColor(chrome.backdropColor)
        val visible = layout.visible(scrollY, h.toFloat())
        val prevAnimating = viewport.chromeAnimating
        viewport.chromeAnimating = true
        try {
            for (box in visible) {
                BackgroundRenderer.draw(
                    canvas, box, scrollX, scrollY, pageBitmapFor(box), emptyList(),
                    w.toFloat(), h.toFloat(),
                )
                drawPageElements(canvas, box)
                drawPageOutline(canvas, box)
            }
        } finally {
            viewport.chromeAnimating = prevAnimating
        }
        bmp
    }.getOrNull()
}

/**
 * Downscaled GPU snapshot of Pane 0's viewport plus vertical headroom so Full View ↔ Split View
 * can scale and slide Pane 0 in a pure Compose `Canvas` at 144 Hz without calling `SurfaceView.paint()`.
 */
internal data class Pane0StandInSnapshot(
    val bitmap: Bitmap,
    val capturedUsableWidthPx: Float,
    val capturedUsableHeightPx: Float,
    val capturedTopPx: Float,
    val extraTopPx: Float,
    val extraBottomPx: Float,
    val centerVerticalAnchor: Boolean,
)

/**
 * Capture a lightweight downscaled snapshot of Pane 0's unobstructed viewport with vertical margin
 * matching [minScale] so zooming down toward Split View never reveals a cropped bottom edge.
 */
internal fun DrawingSurfaceView.capturePane0StandIn(
    minScale: Float,
    maxWidthPx: Int = 720,
): Pane0StandInSnapshot? {
    val w = width
    val h = height
    if (w <= 0 || h <= 0 || layout.boxes.isEmpty()) return null
    val leftPx = viewport.insetLeftPx
    val topPx = viewport.insetTopPx
    val usableW = viewport.usableWidth().coerceAtLeast(1f)
    val usableH = viewport.usableHeight().coerceAtLeast(1f)
    val centerVerticalAnchor = scrollY > 0.5f
    val safeMinScale = minScale.coerceIn(0.35f, 1f)
    val extraTopPx = if (centerVerticalAnchor) {
        (usableH * 0.5f * (1f / safeMinScale - 1f)).coerceIn(0f, usableH * 0.75f)
    } else {
        0f
    }
    val extraBottomPx = if (centerVerticalAnchor) {
        extraTopPx
    } else {
        (usableH * (1f / safeMinScale - 1f)).coerceIn(0f, usableH * 1.4f)
    }
    val captureH = (usableH + extraTopPx + extraBottomPx).coerceAtLeast(1f)
    val scale = if (usableW > maxWidthPx) maxWidthPx.toFloat() / usableW else 1f
    val dstW = (usableW * scale).roundToInt().coerceAtLeast(1)
    val dstH = (captureH * scale).roundToInt().coerceAtLeast(1)
    return runCatching {
        val bmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        canvas.drawColor(chrome.backdropColor)
        canvas.translate(-leftPx, -(topPx - extraTopPx))
        val visible = layout.visible((scrollY - extraTopPx).coerceAtLeast(0f), h.toFloat() + extraTopPx + extraBottomPx)
        val prevAnimating = viewport.chromeAnimating
        viewport.chromeAnimating = true
        try {
            for (box in visible) {
                BackgroundRenderer.draw(
                    canvas, box, scrollX, scrollY, pageBitmapFor(box), emptyList(),
                    0f, 0f,
                )
                drawPageElements(canvas, box)
                drawPageOutline(canvas, box)
                drawBookmarkFlag(canvas, box)
            }
        } finally {
            viewport.chromeAnimating = prevAnimating
        }
        Pane0StandInSnapshot(
            bitmap = bmp,
            capturedUsableWidthPx = usableW,
            capturedUsableHeightPx = usableH,
            capturedTopPx = topPx,
            extraTopPx = extraTopPx,
            extraBottomPx = extraBottomPx,
            centerVerticalAnchor = centerVerticalAnchor,
        )
    }.getOrNull()
}

/**
 * Rasterise a single [page] sheet once into a downscaled [Bitmap] so Pane 1's sliding stand-in
 * only performs a GPU blit during the 144 Hz transition.
 */
internal fun renderSplitStandInPageBitmap(
    page: Page,
    viewWidthPx: Int,
    viewHeightPx: Int,
    topInsetPx: Float,
    rightInsetPx: Float,
    backdropColor: Int,
    outlineColor: Int,
    maxWidthPx: Int = 720,
): Bitmap? {
    if (viewWidthPx <= 0 || viewHeightPx <= 0) return null
    val scale = if (viewWidthPx > maxWidthPx) maxWidthPx.toFloat() / viewWidthPx else 1f
    val dstW = (viewWidthPx * scale).roundToInt().coerceAtLeast(1)
    val dstH = (viewHeightPx * scale).roundToInt().coerceAtLeast(1)
    return runCatching {
        val bmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(scale, scale)
        canvas.drawColor(backdropColor)
        drawSplitStandInPage(
            canvas = canvas,
            page = page,
            viewWidthPx = viewWidthPx,
            viewHeightPx = viewHeightPx,
            topInsetPx = topInsetPx,
            rightInsetPx = rightInsetPx,
            outlineColor = outlineColor,
        )
        bmp
    }.getOrNull()
}

/**
 * Render a single [page] sheet onto a Compose-backed [canvas] using the exact same [PageStacker]
 * and [BackgroundRenderer] geometry as [DrawingSurfaceView], so the sliding right-pane preview
 * matches the live canvas pixel-for-pixel when Split View opens on a fresh or restored sheet.
 */
internal fun drawSplitStandInPage(
    canvas: Canvas,
    page: Page,
    viewWidthPx: Int,
    viewHeightPx: Int,
    topInsetPx: Float,
    rightInsetPx: Float,
    outlineColor: Int,
) {
    if (viewWidthPx <= 0 || viewHeightPx <= 0) return
    val stacked = PageStacker.stack(
        pages = listOf(page),
        viewWidthPx = viewWidthPx,
        gapPx = DrawingSurfaceDefaults.GAP_PX,
        zoom = 1f,
        insetLeftPx = 0f,
        insetTopPx = topInsetPx,
        insetRightPx = rightInsetPx,
        insetBottomPx = 0f,
    )
    val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = outlineColor
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    for (box in stacked.boxes) {
        BackgroundRenderer.draw(
            canvas, box, 0f, 0f, null, emptyList(),
            viewWidthPx.toFloat(), viewHeightPx.toFloat(),
        )
        canvas.drawRect(
            RectF(box.leftPx, box.topPx, box.leftPx + box.widthPx, box.topPx + box.heightPx),
            outline,
        )
    }
}
