/**
 * The canvas's zoom controls — the chrome's **+ / − / reset** and the anchor a pinch scales about.
 *
 * Extensions rather than members: `DrawingSurfaceView` is one of the legacy size ceilings in
 * `SourceStructureTest`, and zoom policy grows here now.
 */
package com.mobixournal.render

import com.mobixournal.design.MotionTokens

fun DrawingSurfaceView.zoomIn() =
    animateZoomValue(zoomAnimator().pendingTargetZoom * DrawingSurfaceDefaults.ZOOM_STEP, MotionTokens.Canvas.ZOOM_STEP_MS)

fun DrawingSurfaceView.zoomOut() =
    animateZoomValue(zoomAnimator().pendingTargetZoom / DrawingSurfaceDefaults.ZOOM_STEP, MotionTokens.Canvas.ZOOM_STEP_MS)

/** Back to 100%. */
fun DrawingSurfaceView.resetZoom() = animateZoomValue(1f, MotionTokens.Canvas.ZOOM_RESET_MS)

/**
 * Put a tab's saved viewport back after its document loads: zoom first (which relayouts the stack),
 * then the scroll offsets. [fallbackPage] keeps older saved tabs landing on their page when their
 * record has no scroll offsets yet.
 */
internal fun DrawingSurfaceView.restoreViewport(
    scrollX: Float,
    scrollY: Float,
    zoom: Float,
    fallbackPage: Int = 0,
) {
    cancelZoomAnimation()
    viewport.restore(scrollX, scrollY, zoom) { relayout() }
    if (scrollX == 0f && scrollY == 0f && fallbackPage > 0) {
        layout.boxes.getOrNull(fallbackPage)?.let { box ->
            viewport.scrollToY((box.topPx - viewport.insetTopPx).coerceAtLeast(0f))
            viewport.centerHorizontal()
        }
    }
    render()
    reportZoom(force = true)
}

/** Smoothly animate the zoom factor (clamped), centre fixed. */
private fun DrawingSurfaceView.animateZoomValue(target: Float, durationMs: Int) {
    zoomAnimator().animateTo(target, durationMs)
}

/**
 * Multiply the zoom by [factor] (clamped) while keeping the content point under the viewport pixel
 * ([focusVx], [focusVy]) fixed — the anchor for pinch-zoom. Unlike [animateZoomValue] this does not
 * render; the pan frame that drives it renders once at the end. No-op if the clamp bites.
 */
internal fun DrawingSurfaceView.zoomAbout(focusVx: Float, focusVy: Float, factor: Float) {
    cancelZoomAnimation()
    if (viewport.zoomAbout(focusVx, focusVy, factor) { relayout() }) reportZoom(force = false)
}
