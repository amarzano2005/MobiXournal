package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.shell.PageIndexScroll
import com.mobixournal.desktop.shell.zoomBy
import com.mobixournal.render.ViewportReveal

import kotlin.math.roundToInt

/**
 * Where the page sits in the window — the whole of the desktop canvas' transform, kept free of Compose
 * so the arithmetic can be tested without a window.
 *
 * Everything is in **dp**, the unit the canvas lays a page out in (`PageView` scales a page by
 * `zoom * density` to pixels); the composable converts pointer positions from pixels to dp before
 * asking here, so a HiDPI screen pans at the same speed as a 1× one.
 *
 * The two invariants that make zoom feel right rather than merely work:
 *  - **zoom keeps a point under the cursor**, not the centre of the page, so the thing you are looking
 *    at stays where you are looking when the wheel turns;
 *  - **offsets are clamped**, so a page cannot be dragged off into the void — and a page smaller than
 *    the viewport is centred instead of parked wherever the last drag left it.
 */
data class Viewport(
    val zoom: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {

    /** Zoom one step around the viewport point ([anchorX], [anchorY]), keeping that point fixed. */
    fun zoomBy(
        factor: Float,
        anchorX: Float,
        anchorY: Float,
        pageW: Float,
        pageH: Float,
        viewW: Float,
        viewH: Float,
        margin: Float = 0f,
    ): Viewport {
        val next = clampToFitWidth(zoom * factor, pageW, viewW)
        if (next == zoom) return this
        // The page-space point under the anchor is what stays put.
        val pageX = (anchorX - offsetX) / zoom
        val pageY = (anchorY - offsetY) / zoom
        return Viewport(next, anchorX - pageX * next, anchorY - pageY * next).clamped(pageW, pageH, viewW, viewH, margin)
    }

    /** Zoom to an absolute factor around the viewport centre — what `Ctrl + =` / `Ctrl + -` do. */
    fun zoomTo(
        factor: Float,
        pageW: Float,
        pageH: Float,
        viewW: Float,
        viewH: Float,
        margin: Float = 0f,
    ): Viewport =
        zoomBy(factor / zoom, viewW / 2f, viewH / 2f, pageW, pageH, viewW, viewH, margin)

    /** Drag by ([dx], [dy]) dp, clamped to the page. */
    fun pannedBy(
        dx: Float,
        dy: Float,
        pageW: Float,
        pageH: Float,
        viewW: Float,
        viewH: Float,
        margin: Float = 0f,
    ): Viewport =
        copy(offsetX = offsetX + dx, offsetY = offsetY + dy).clamped(pageW, pageH, viewW, viewH, margin)

    /** Put [offsetX]/[offsetY] back inside the page, centring an axis the page does not fill. */
    fun clamped(pageW: Float, pageH: Float, viewW: Float, viewH: Float, margin: Float = 0f): Viewport = copy(
        offsetX = PageIndexScroll.clamp(offsetX, pageW * zoom, viewW, margin),
        offsetY = PageIndexScroll.clamp(offsetY, pageH * zoom, viewH, margin),
    )

    /**
     * The same, in the room the floating strips leave: a page that fits them **centres beside** the strip
     * instead of under it, and a page too big for them keeps its full-range travel, so it can still be
     * dragged behind the glass to look at the part it covers.
     *
     * This is the whole of "the toolbar sits over black": the window is not smaller, the *resting place*
     * of a fitted page is. Opening a document therefore frames it in the space that is clear, exactly as a
     * window with a lane did, while nothing is taken away from the canvas.
     */
    fun inChrome(
        chrome: ChromeInset,
        pageW: Float,
        pageH: Float,
        viewW: Float,
        viewH: Float,
        margin: Float = 0f,
    ): Viewport {
        val contentW = pageW * zoom
        val contentH = pageH * zoom
        val freeW = (viewW - chrome.width).coerceAtLeast(1f)
        val freeH = (viewH - chrome.height).coerceAtLeast(1f)
        val x = if (contentW + margin * 2f <= freeW) {
            chrome.left + (freeW - contentW) / 2f
        } else {
            PageIndexScroll.clamp(offsetX, contentW, viewW, margin)
        }
        val y = if (contentH + margin * 2f <= freeH) {
            chrome.top + (freeH - contentH) / 2f
        } else {
            PageIndexScroll.clamp(offsetY, contentH, viewH, margin)
        }
        return copy(offsetX = x, offsetY = y)
    }

    /**
     * The viewport that puts the box ([left], [top])–([right], [bottom]) — page points — inside the
     * window with [margin] dp to spare, moving as little as it takes.
     *
     * A box already in view leaves the offsets alone, so stepping between matches on one line does not
     * jerk the sheet; a box above or below is brought to the nearest edge that shows it; and one taller
     * than the window is shown **from its top**, because a word's beginning is what the reader came for.
     * An axis the page does not fill is left to [clamped], which centres it.
     */
    fun showing(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        pageW: Float,
        pageH: Float,
        viewW: Float,
        viewH: Float,
        margin: Float = REVEAL_MARGIN_DP,
        chrome: ChromeInset = ChromeInset.NONE,
        clampMargin: Float = 0f,
    ): Viewport {
        val visibleLeft = (chrome.left - offsetX) / zoom
        val visibleRight = (viewW - chrome.right - offsetX) / zoom
        val visibleTop = (chrome.top - offsetY) / zoom
        val visibleBottom = (viewH - offsetY) / zoom
        val marginPt = margin / zoom
        val shiftX = ViewportReveal.revealAxis(left, right, visibleLeft, visibleRight, marginPt)
        val shiftY = ViewportReveal.revealAxis(top, bottom, visibleTop, visibleBottom, marginPt)
        if (shiftX == 0f && shiftY == 0f) return this
        return copy(
            offsetX = offsetX - shiftX * zoom,
            offsetY = offsetY - shiftY * zoom,
        ).inChrome(chrome, pageW, pageH, viewW, viewH, clampMargin)
    }

    /** The page-space point ([pageX], [pageY]) in dp on the canvas. */
    fun toScreen(pageX: Float, pageY: Float): Pair<Float, Float> =
        (offsetX + pageX * zoom) to (offsetY + pageY * zoom)

    /** The page-space point under the canvas point ([screenX], [screenY]) in dp. */
    fun toPage(screenX: Float, screenY: Float): Pair<Float, Float> =
        ((screenX - offsetX) / zoom) to ((screenY - offsetY) / zoom)

    /** True when the page is on screen with nothing cut off at the edges. */
    fun showsWholePage(pageW: Float, pageH: Float, viewW: Float, viewH: Float): Boolean =
        pageW * zoom <= viewW + 0.5f && pageH * zoom <= viewH + 0.5f

    /** The zoom plus the centred/page-anchored offset that shows the whole page. */
    companion object {

        /**
         * The shallowest zoom the window offers: **25 % of the fit width** — a quarter of the scale the
         * status bar calls 100 %, whatever that scale is for this page and this window.
         *
         * The two limits are percentages of the **fit width** rather than absolute scales because the
         * readout is ([zoomPercentOfWidthFit]): an absolute ceiling would print a different number for every
         * page, and "25 %–3 200 %" would be true of only one of them.
         */
        const val MIN_ZOOM = 0.25f

        /**
         * The deepest zoom the window offers: **3 200 % of the fit width** — thirty-two times the scale the
         * status bar calls 100 %.
         *
         * 400 % was the room a retouched stroke or a single glyph needed, and nothing more: the sheet is a
         * recorded **vector** picture replayed under the canvas's own matrix (`PagePicture`), so a deeper
         * zoom costs no memory (the surface is the window, not the page) and no accuracy that matters —
         * Skia transforms the paths themselves. What does start to matter is float arithmetic on page
         * points far from the origin, which stays exact well past this point, and the tick labels, which
         * are drawn in page units and remain crisp for the same reason.
         */
        const val MAX_ZOOM = 32f

        /** The fit's own safety range: a page of nonsense size must not ask for a degenerate scale. */
        private const val SAFE_MIN_ZOOM = 0.01f
        private const val SAFE_MAX_ZOOM = 64f

        /**
         * [zoom] brought inside the window's limits for a page whose width fit is [widthFitZoom] — 25 % …
         * 3 200 % of it, so the readout spans exactly those two numbers however big the page is.
         *
         * A reference of 0 (no page laid out yet) leaves the scale to the safe range: there is no
         * percentage to be a percentage *of*.
         */
        fun clampZoom(zoom: Float, widthFitZoom: Float): Float =
            if (widthFitZoom <= 0f) {
                zoom.coerceIn(SAFE_MIN_ZOOM, SAFE_MAX_ZOOM)
            } else {
                zoom.coerceIn(widthFitZoom * MIN_ZOOM, widthFitZoom * MAX_ZOOM)
            }

        /** The same, from the page and the room it is framed in — the fit width is the readout's 100 %. */
        fun clampToFitWidth(zoom: Float, pageW: Float, viewW: Float): Float =
            clampZoom(zoom, fitWidthZoom(pageW, viewW))

        /** The zoom at which `pageW × pageH` fits `viewW × viewH` with [margin] dp to spare. */
        fun fitZoom(pageW: Float, pageH: Float, viewW: Float, viewH: Float, margin: Float = PAGE_MARGIN_DP): Float {
            if (pageW <= 0f || pageH <= 0f) return 1f
            val usableW = (viewW - margin * 2f).coerceAtLeast(1f)
            val usableH = (viewH - margin * 2f).coerceAtLeast(1f)
            return (minOf(usableW / pageW, usableH / pageH)).coerceIn(SAFE_MIN_ZOOM, SAFE_MAX_ZOOM)
        }

        /** The zoom at which the page's width fits, keeping its height scrollable. */
        fun fitWidthZoom(pageW: Float, viewW: Float, margin: Float = PAGE_MARGIN_DP): Float {
            if (pageW <= 0f) return 1f
            val usableW = (viewW - margin * 2f).coerceAtLeast(1f)
            return (usableW / pageW).coerceIn(SAFE_MIN_ZOOM, SAFE_MAX_ZOOM)
        }

        /** A viewport at [zoom] with the page centred (or, when taller than the view, aligned to its top). */
        fun centred(zoom: Float, pageW: Float, pageH: Float, viewW: Float, viewH: Float): Viewport =
            Viewport(zoom, 0f, 0f).clamped(pageW, pageH, viewW, viewH)
    }
}

/**
 * The room the window's **floating strips** take on the page's own canvas, in dp.
 *
 * Nothing is subtracted from the canvas — the page may run under the glass — but this is the space a
 * fitted page is framed in, and the space it is centred in when it fits. A placement's strip contributes
 * one edge; the rest are zero.
 */
data class ChromeInset(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
) {
    val width: Float get() = left + right
    val height: Float get() = top

    companion object {
        val NONE = ChromeInset()
    }
}

/**
 * How the page's zoom follows the window: fitted, or whatever the user set.
 *
 * [AUTO] is the only mode that *decides*: a sheet whose shape is a sheet's (A4 is 1.41 high) is shown
 * whole, and a page written as a long strip is fitted to its width and read by scrolling. A tab no longer
 * starts as it — the readout's 100 % is [WIDTH] (FitOnOpen.DEFAULT) — but it stays an option for a reader
 * who wants the whole sheet. A strip is not an edge case — the tablet app writes a lecture note as one
 * 850 × 2976 pt page, where "fit page" lands at 27 % and turns a 12 pt hand into three pixels a line,
 * with two thirds of the window left as black desk. The rule keys on the **page**, not on the window:
 * a short window would push the fitted zoom below any threshold, and shrinking the window is not a
 * request to reflow the document.
 *
 * [PAGE] stays explicit and literal: `Ctrl + 0` means see the whole sheet, however small that makes it.
 */
enum class FitMode {
    NONE,
    AUTO,
    WIDTH,
    PAGE,
    ;

    /** The concrete mode this one stands for: [AUTO] picks a fit from the page's shape, others stand. */
    fun resolve(pageW: Float, pageH: Float): FitMode = when {
        this != AUTO -> this
        pageW > 0f && pageH > pageW * STRIP_PAGE_RATIO -> WIDTH
        else -> PAGE
    }

    /** The zoom this mode implies, or null when the user's own zoom applies. */
    fun zoomFor(pageW: Float, pageH: Float, viewW: Float, viewH: Float): Float? =
        when (resolve(pageW, pageH)) {
            NONE -> null
            WIDTH -> Viewport.fitWidthZoom(pageW, viewW)
            PAGE -> Viewport.fitZoom(pageW, pageH, viewW, viewH)
            // Unreachable: resolve() never answers AUTO.
            AUTO -> null
        }
}

/**
 * Height/width above which a page is a **strip** rather than a sheet, and is fitted to its width.
 *
 * A4 portrait is 1.41 and letter is 1.29, so both stay whole-page; the threshold sits well clear of
 * them and below the strips the app really writes (a page of lecture notes runs 3.5 or more).
 */
const val STRIP_PAGE_RATIO = 1.8

/** The page margin the desktop leaves around a fitted page, in dp. */
const val PAGE_MARGIN_DP = 32f

/**
 * How much room a revealed box keeps from the window's edge, in dp — the shared reveal margin
 * ([Viewport.showing] and the tablet's centred-image reveal): enough that the box is not flush against
 * the edge, small enough that a page of short lines still moves.
 */
const val REVEAL_MARGIN_DP = ViewportReveal.MARGIN_DP

/** Zooms a percentage label wants, e.g. `150%`. */
internal fun Float.asPercent(): Int = (this * 100f).roundToInt()

/**
 * A zoom as the reader's percentage, where **100 % is the page's width filling the window** — the scale a
 * phone opens a sheet at, and the one the desktop opens at too (`FitOnOpen.DEFAULT`).
 *
 * [widthFitZoom] is that reference, measured in the same room the canvas frames the page in
 * ([Viewport.fitWidthZoom]); the zoom itself stays the ordinary absolute scale (`pageW * zoom` dp), so no
 * arithmetic anywhere else changes sign of meaning. A reference of 0 means the canvas has not measured a
 * page yet, and the absolute scale is then the only honest answer.
 */
internal fun zoomPercentOfWidthFit(zoom: Float, widthFitZoom: Float): Int =
    if (widthFitZoom <= 0f) (zoom * 100f).roundToInt() else (zoom / widthFitZoom * 100f).roundToInt()
