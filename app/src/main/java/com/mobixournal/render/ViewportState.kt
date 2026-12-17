package com.mobixournal.render


/**
 * The viewport: where the document is scrolled to ([scrollX], [scrollY]) and how far it's zoomed.
 *
 * This is the one owner of the scroll/zoom numbers and of the clamps that keep them inside the
 * content — [DrawingSurfaceView] reads through it rather than keeping its own copies, so "how far
 * can we scroll" and "what does a zoom do to the scroll offset" have a single, unit-testable home.
 *
 * The class is pure: it knows the view size and the content extent only because the host pushes
 * them in with [setBounds] after every relayout. Zoom changes need a relayout in the middle (the
 * stacked layout's px scale with the zoom), so [zoomTo] and [zoomAbout] take that as a callback and
 * re-clamp against the *new* extent afterwards.
 */
internal class ViewportState {

    /** Horizontal scroll offset in pixels (clamped to 0..maxScrollX). */
    var scrollX = 0f
    /** Vertical scroll offset in pixels (clamped to 0..maxScrollY). */
    var scrollY = 0f
    /** Zoom scale factor (clamped to [MIN_ZOOM]..[MAX_ZOOM]); 1.0 = 100%. */
    var zoom = 1f
        private set

    /** Current view width in pixels; set via [setBounds]. */
    var viewWidth = 0f
        private set
    /** Current view height in pixels; set via [setBounds]. */
    var viewHeight = 0f
        private set
    /** Current content width in pixels after zoom; set via [setBounds]. */
    private var contentWidthPx = 0f
    /** Current content height in pixels after zoom; set via [setBounds]. */
    private var contentHeightPx = 0f

    /** Animated chrome insets in pixels reserving space for overlaid bands without resizing the Surface. */
    var chromeAnimating = false
    var insetLeftPx = 0f
        private set
    var insetTopPx = 0f
        private set
    var insetRightPx = 0f
        private set
    var insetBottomPx = 0f
        private set

    /**
     * The pane size the **Compose box reported**, which is not always [viewWidth]: the box is placed a moment
     * before the platform view is laid out, so a resize has to be built for the extent that is *coming* rather
     * than the one still on screen (see `render/DrawingSurfaceResize.kt`). Zero until a box has reported one;
     * the canvas's diagnostics line prints it beside the view's own size, which is how a frame fitted to the
     * old extent is told from a frame fitted to the new.
     */
    var placedViewWidth = 0f
    var placedViewHeight = 0f

    /**
     * Set when the next extent change should *keep* the page's on-screen size instead of re-fitting
     * it to the new width — the split toggle hands a pane a canvas of another width, and under it a
     * page should not jump. Consumed by [adoptResizeZoom]; see `render/DrawingSurfaceScaleKeep.kt`.
     */
    var keepScaleOnResize = false

    /**
     * The zoom to adopt for a canvas [width] pixels wide, accounting for a queued [keepScaleOnResize]:
     * the current zoom when nothing was queued (the ordinary re-fit-on-drag), the compensated zoom
     * from [keptScaleZoom] otherwise. The queue is only spent by the width change it was queued for:
     * a relayout at the *old* extent (the last frame of the old layout, which the toggle's own repaint
     * can still run) leaves it armed, or the real resize would find nothing queued.
     */
    fun adoptResizeZoom(width: Float): Float {
        if (!keepScaleOnResize) return zoom
        val prevUsable = if (viewWidth > 0f) usableWidth() else viewWidth
        if (width <= 0f || width == prevUsable) return zoom
        keepScaleOnResize = false
        return keptScaleZoom(zoom, prevUsable, width)
    }

    /** Unobstructed width inside [totalWidth] after subtracting left and right chrome insets. */
    fun usableWidthFor(totalWidth: Float): Float = (totalWidth - insetLeftPx - insetRightPx).coerceAtLeast(1f)

    /** Current unobstructed viewport width in pixels. */
    fun usableWidth(): Float = if (viewWidth > 0f) usableWidthFor(viewWidth) else 0f

    /** Current unobstructed viewport height in pixels. */
    fun usableHeight(): Float = if (viewHeight > 0f) (viewHeight - insetTopPx - insetBottomPx).coerceAtLeast(1f) else 0f

    /** Horizontal centre of the unobstructed viewport in view pixels. */
    fun usableCenterX(): Float = insetLeftPx + usableWidth() / 2f

    /** Vertical centre of the unobstructed viewport in view pixels. */
    fun usableCenterY(): Float = insetTopPx + usableHeight() / 2f

    /** Record chrome insets before first layout so the very first [relayoutFor] starts aligned. */
    fun seedChromeInsets(left: Float, top: Float, right: Float, bottom: Float) {
        insetLeftPx = left.coerceAtLeast(0f)
        insetTopPx = top.coerceAtLeast(0f)
        insetRightPx = right.coerceAtLeast(0f)
        insetBottomPx = bottom.coerceAtLeast(0f)
    }

    /**
     * Update chrome insets and re-stack via [relayout], preserving the focal document point at the
     * centre of the unobstructed viewport so sliding bars do not jump the page.
     */
    fun updateChromeInsets(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        relayout: () -> Unit,
    ): Boolean {
        val l = left.coerceAtLeast(0f)
        val t = top.coerceAtLeast(0f)
        val r = right.coerceAtLeast(0f)
        val b = bottom.coerceAtLeast(0f)
        if (kotlin.math.abs(l - insetLeftPx) < 0.25f &&
            kotlin.math.abs(t - insetTopPx) < 0.25f &&
            kotlin.math.abs(r - insetRightPx) < 0.25f &&
            kotlin.math.abs(b - insetBottomPx) < 0.25f
        ) {
            return false
        }
        val oldUsableContentW = (contentWidthPx - insetLeftPx - insetRightPx).coerceAtLeast(0f)
        val oldUsableContentH = (contentHeightPx - insetTopPx - insetBottomPx).coerceAtLeast(0f)
        val hadScrollX = maxScrollX() > 0.5f
        val hadScrollY = scrollY > 0.5f
        val xFrac = if (oldUsableContentW > 0f) (scrollX + usableCenterX() - insetLeftPx) / oldUsableContentW else 0.5f
        val yFrac = if (oldUsableContentH > 0f) (scrollY + usableCenterY() - insetTopPx) / oldUsableContentH else 0f
        insetLeftPx = l
        insetTopPx = t
        insetRightPx = r
        insetBottomPx = b
        relayout()
        val newUsableContentW = (contentWidthPx - insetLeftPx - insetRightPx).coerceAtLeast(0f)
        val newUsableContentH = (contentHeightPx - insetTopPx - insetBottomPx).coerceAtLeast(0f)
        if (hadScrollX && newUsableContentW > 0f) {
            scrollX = (xFrac * newUsableContentW + insetLeftPx - usableCenterX()).coerceIn(0f, maxScrollX())
        } else {
            centerHorizontal()
        }
        if (hadScrollY && newUsableContentH > 0f) {
            scrollY = (yFrac * newUsableContentH + insetTopPx - usableCenterY()).coerceIn(0f, maxScrollY())
        } else {
            scrollY = 0f
        }
        return true
    }

    /**
     * Adopt the current view size and content extent, then clamp the offsets into the new range.
     * @param viewWidth View width in pixels.
     * @param viewHeight View height in pixels.
     * @param contentWidthPx Content width in pixels (after zoom).
     * @param contentHeightPx Content height in pixels (after zoom).
     */
    fun setBounds(viewWidth: Float, viewHeight: Float, contentWidthPx: Float, contentHeightPx: Float) {
        this.viewWidth = viewWidth
        this.viewHeight = viewHeight
        this.contentWidthPx = contentWidthPx
        this.contentHeightPx = contentHeightPx
        clamp()
    }

    /** Maximum horizontal scroll in pixels (contentWidthPx - viewWidth, minimum 0). */
    fun maxScrollX(): Float = (contentWidthPx - viewWidth).coerceAtLeast(0f)
    /** Maximum vertical scroll in pixels (contentHeightPx - viewHeight, minimum 0). */
    fun maxScrollY(): Float = (contentHeightPx - viewHeight).coerceAtLeast(0f)

    /** True when there is anywhere left to scroll in either axis. */
    fun canScroll(): Boolean = maxScrollX() > 0f || maxScrollY() > 0f

    /** Pull offsets back inside the scrollable range. */
    fun clamp() {
        scrollX = scrollX.coerceIn(0f, maxScrollX())
        scrollY = scrollY.coerceIn(0f, maxScrollY())
    }

    /**
     * Set the vertical offset.
     * @param y Target scroll position in pixels.
     */
    fun scrollToY(y: Float) {
        scrollY = y.coerceIn(0f, maxScrollY())
    }

    /**
     * Set the horizontal offset.
     * @param x Target scroll position in pixels.
     */
    fun scrollToX(x: Float) {
        scrollX = x.coerceIn(0f, maxScrollX())
    }

    /** Centre horizontal scroll so content is balanced across [viewWidth]. */
    fun centerHorizontal() {
        scrollToX(((contentWidthPx - viewWidth) / 2f).coerceAtLeast(0f))
    }

    /**
     * Scroll by ([dx], [dy]) pixels, clamped; false when nothing moved (pinned at a bound).
     * @param dx Horizontal delta in pixels.
     * @param dy Vertical delta in pixels.
     * @return true if scroll position changed.
     */
    fun scrollBy(dx: Float, dy: Float): Boolean {
        val prevX = scrollX
        val prevY = scrollY
        scrollX = (scrollX + dx).coerceIn(0f, maxScrollX())
        scrollY = (scrollY + dy).coerceIn(0f, maxScrollY())
        return scrollX != prevX || scrollY != prevY
    }

    /**
     * Zoom to [target] (clamped to [MIN_ZOOM]..[MAX_ZOOM]), keeping the viewport centre roughly fixed.
     * [relayout] must re-stack the pages at the new zoom and push the fresh extent back in via [setBounds].
     * @param target Target zoom scale (1.0 = 100%).
     * @param relayout Callback to recompute layout at the new zoom.
     * @return false if zoom didn't change (already at clamp boundary).
     */
    fun zoomTo(target: Float, relayout: () -> Unit): Boolean =
        zoomAbout(usableCenterX(), usableCenterY(), target.coerceIn(MIN_ZOOM, MAX_ZOOM) / zoom, relayout)

    /**
     * Multiply the zoom by [factor] (clamped to [MIN_ZOOM]..[MAX_ZOOM]) while keeping the content point
     * under the viewport pixel ([focusVx], [focusVy]) fixed — the anchor for pinch-zoom.
     * @param focusVx Focus X in viewport pixels (e.g. pinch centroid).
     * @param focusVy Focus Y in viewport pixels.
     * @param factor Zoom multiplier (>1 zooms in, <1 zooms out).
     * @param relayout Callback to recompute layout at the new zoom.
     * @return false if zoom didn't change (already at clamp boundary).
     */
    fun zoomAbout(focusVx: Float, focusVy: Float, factor: Float, relayout: () -> Unit): Boolean {
        val next = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (next == zoom) return false
        // Work in zoom-invariant fractions relative to the usable content span so the anchor survives relayout.
        val oldUsableContentW = (contentWidthPx - insetLeftPx - insetRightPx).coerceAtLeast(0f)
        val oldUsableContentH = (contentHeightPx - insetTopPx - insetBottomPx).coerceAtLeast(0f)
        val xFrac = if (oldUsableContentW > 0f) (scrollX + focusVx - insetLeftPx) / oldUsableContentW else 0f
        val yFrac = if (oldUsableContentH > 0f) (scrollY + focusVy - insetTopPx) / oldUsableContentH else 0f
        zoom = next
        relayout()
        val newUsableContentW = (contentWidthPx - insetLeftPx - insetRightPx).coerceAtLeast(0f)
        val newUsableContentH = (contentHeightPx - insetTopPx - insetBottomPx).coerceAtLeast(0f)
        scrollX = (xFrac * newUsableContentW + insetLeftPx - focusVx).coerceIn(0f, maxScrollX())
        scrollY = (yFrac * newUsableContentH + insetTopPx - focusVy).coerceIn(0f, maxScrollY())
        return true
    }

    /**
     * Restore a saved view: adopt [zoom], rebuild the extent via [relayout], then put the scroll offsets
     * back (clamped to the fresh range). Used when a tab returns to the canvas.
     */
    fun restore(scrollX: Float, scrollY: Float, zoom: Float, relayout: () -> Unit) {
        this.zoom = zoom.takeIf { it.isFinite() }?.coerceIn(MIN_ZOOM, MAX_ZOOM) ?: 1f
        relayout()
        this.scrollX = scrollX.takeIf { it.isFinite() }?.coerceIn(0f, maxScrollX()) ?: 0f
        this.scrollY = scrollY.takeIf { it.isFinite() }?.coerceIn(0f, maxScrollY()) ?: 0f
    }

    /** Reset to the top-left at 100% zoom, for adopting a fresh document. */
    fun reset() {
        scrollX = 0f
        scrollY = 0f
        zoom = 1f
    }

    companion object {
        const val ZOOM_STEP = 1.25f
        const val MIN_ZOOM = 0.25f
        const val MAX_ZOOM = 10f
    }
}

/**
 * The zoom that keeps the page the same size on screen when the canvas changes width.
 *
 * A page is drawn at `viewWidth × zoom` (the stack fits it to the pane and then scales by the zoom),
 * so the factor that preserves its on-screen size across a resize is `previousWidth / width` — what
 * the split toggle asks for when it hands a pane a canvas of another width (`docs/rendering.md`).
 * Degenerate widths leave the zoom alone, and the result is clamped like every other zoom change.
 */
internal fun keptScaleZoom(zoom: Float, previousWidth: Float, width: Float): Float =
    if (previousWidth <= 0f || width <= 0f) zoom
    else (zoom * previousWidth / width).coerceIn(ViewportState.MIN_ZOOM, ViewportState.MAX_ZOOM)
