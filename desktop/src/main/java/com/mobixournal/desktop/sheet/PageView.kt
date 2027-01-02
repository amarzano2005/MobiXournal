package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.StrokePathCache
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopImageCache
import com.mobixournal.desktop.audio.DesktopKaraoke
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopRichText
import com.mobixournal.desktop.math.drawTexImage
import com.mobixournal.desktop.tools.textFace

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke as InkStroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import com.mobixournal.format.model.isLivingEntity
import com.mobixournal.render.InkGeometry
import com.mobixournal.render.InkTokens
import com.mobixournal.render.KaraokeStrokeAnimator
import com.mobixournal.render.LivingInk
import com.mobixournal.render.RichTextLayout
import com.mobixournal.render.TextWidth

/**
 * One page of a document, painted on a Compose/Skia canvas at [scale] (1.0 = page points as dp).
 *
 * The canvas is the *only* thing this preview renders with — there is no `SurfaceView` and no
 * bitmap cache yet — but it draws from the same [Page] model the Android editor draws from, so the
 * content is the document, not a screenshot of it.
 */
@Composable
fun PageView(
    page: Page,
    scale: Float,
    modifier: Modifier = Modifier,
    backdrop: PageBackdrop? = null,
    hiddenLayers: Set<Int> = emptySet(),
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.size((page.width * scale).dp, (page.height * scale).dp)) {
        // The box is sized in dp, so the painter must convert page points to device pixels with the
        // display density: without it a HiDPI screen would draw the ink at 1:1 inside a larger box.
        drawPageContent(
            page,
            pxPerPt = scale * density,
            textMeasurer = measurer,
            backdrop = backdrop,
            hiddenLayers = hiddenLayers,
        )
    }
}

/**
 * Paints the sheet, its picture, then every layer's elements in document order (first = bottom, last =
 * top).
 *
 * The picture (a pixmap or an annotated PDF page) goes **between** the paper and the ink: it is what
 * the page is written on, so a highlighter multiplies into it and a stroke covers it, exactly as on the
 * tablet.
 */
internal fun DrawScope.drawPageContent(
    page: Page,
    pxPerPt: Float,
    textMeasurer: TextMeasurer,
    backdrop: PageBackdrop? = null,
    hiddenLayers: Set<Int> = emptySet(),
    /** The one element not to paint — the text box the in-place field is retyping, if any. */
    skip: Element? = null,
    karaoke: KaraokeStrokeAnimator.State? = null,
    asyncBackdrop: Boolean = false,
    skipPdfUnderlay: Boolean = false,
    skipRefs: Set<com.mobixournal.render.ElementRef> = emptySet(),
    cachePaths: Boolean = true,
) {
    // The sheet is the *page's* box, not the canvas': a zoomed page is drawn inside a clip that is the
    // window, so `size` here would paint the paper across the whole viewport.
    val sheet = Size((page.width * pxPerPt).toFloat(), (page.height * pxPerPt).toFloat())
    if (!(skipPdfUnderlay && page.background is com.mobixournal.format.model.Background.Pdf)) {
        drawSheetUnderlay(page, pxPerPt, sheet, backdrop, asyncBackdrop)
    }
    // A hidden layer is skipped like an empty one: the page keeps its elements, the window just does
    // not paint them (the same view state that hides it in the sidebar's list).
    for ((index, layer) in page.layers.withIndex()) {
        if (index in hiddenLayers) continue
        val skipInLayer = if (skipRefs.isEmpty()) emptySet()
        else skipRefs.mapNotNullTo(HashSet()) { if (it.layerIndex == index) it.elementIndex else null }
        drawElements(layer.elements, pxPerPt, textMeasurer, skip, karaoke, skipInLayer, cachePaths)
    }
}

/**
 * Everything under the ink: the sheet's shadow, its paper and backdrop, and nothing else.
 *
 * Split out because a **second** picture needs to paint exactly this: a live vertical-space drag keeps the
 * block that stays above the line in one picture and the block that follows it in another, and only the
 * first of the two carries the paper — the gap the block opens has to show what the page is made of, not
 * the ink that used to be there (`ShiftPictures`).
 */
internal fun DrawScope.drawSheetUnderlay(
    page: Page,
    pxPerPt: Float,
    sheet: Size,
    backdrop: PageBackdrop?,
    asyncBackdrop: Boolean = false,
) {
    // No halo here: the shadow is **screen-space chrome**, drawn by the canvas around the sheet's on-screen
    // rectangle (`drawPageShadow`). Inside this painter it was clipped away by every surface that is exactly
    // the page — the thumbnail raster and both exports — and it is re-recorded with the page and replayed
    // through the viewport's scale, so a zoom scaled the falloff with it.
    drawPaper(page.background, page.width, page.height, pxPerPt, sheet)
    val picture = if (asyncBackdrop) backdrop?.imageOrPrefetch(page.background) else backdrop?.image(page.background)
    picture?.let {
        drawImage(
            it,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(sheet.width.roundToInt(), sheet.height.roundToInt()),
        )
    }
}

/**
 * Paint the zoom-aware, viewport-tiled PDF page directly at screen pixels beneath the GPU-recorded
 * ink [PagePicture]. Reading [PageBackdrop.version] subscribes Compose to sharp-tile arrivals without
 * ever re-recording vector ink.
 */
internal fun DrawScope.drawInteractivePdfUnderlay(
    page: Page,
    backdrop: PageBackdrop,
    viewport: Viewport,
    zoom: Float,
    density: Float,
    measurer: TextMeasurer,
) {
    val bg = page.background as? com.mobixournal.format.model.Background.Pdf ?: return
    @Suppress("UNUSED_VARIABLE")
    val tick = backdrop.version
    val ox = viewport.offsetX * density
    val oy = viewport.offsetY * density
    val pxPerPt = zoom * density
    val wPx = (page.width * pxPerPt).toFloat()
    val hPx = (page.height * pxPerPt).toFloat()
    if (wPx <= 0f || hPx <= 0f) return
    withTransform({ translate(ox, oy) }) {
        drawPaper(bg, page.width, page.height, pxPerPt, Size(wPx, hPx))
    }
    val visL = ((0f - ox) / wPx).coerceIn(0f, 1f)
    val visT = ((0f - oy) / hPx).coerceIn(0f, 1f)
    val visR = ((size.width - ox) / wPx).coerceIn(0f, 1f)
    val visB = ((size.height - oy) / hPx).coerceIn(0f, 1f)
    val frame = backdrop.pdfFrame(
        bg, page.width, page.height, pxPerPt, visL, visT, visR, visB,
        deferNewWork = backdrop.isZoomBurstActive(),
    )
    frame.base?.let { bmp ->
        drawImage(
            bmp,
            dstOffset = IntOffset(kotlin.math.floor(ox).toInt(), kotlin.math.floor(oy).toInt()),
            dstSize = IntSize(kotlin.math.ceil(wPx).toInt().coerceAtLeast(1), kotlin.math.ceil(hPx).toInt().coerceAtLeast(1)),
        )
    }
    for (tile in frame.tiles) {
        val l = kotlin.math.floor(ox + tile.left * wPx).toInt()
        val t = kotlin.math.floor(oy + tile.top * hPx).toInt()
        val r = kotlin.math.ceil(ox + tile.right * wPx).toInt()
        val b = kotlin.math.ceil(oy + tile.bottom * hPx).toInt()
        if (r > l && b > t) {
            drawImage(
                tile.bitmap,
                dstOffset = IntOffset(l, t),
                dstSize = IntSize(r - l, b - t),
            )
        }
    }
    if (frame.unavailable) {
        val label = measurer.measure(
            text = "PDF background unavailable",
            style = TextStyle(color = DesktopTheme.inkSecondary),
        )
        drawText(
            textLayoutResult = label,
            topLeft = Offset(ox + (wPx - label.size.width) * 0.5f, oy + (hPx - label.size.height) * 0.5f),
        )
    }
}

internal fun DrawScope.paintRecordedSheetBody(
    sheetPicture: PagePicture,
    page: Page,
    viewport: Viewport,
    zoom: Float,
    density: Float,
    backdrop: PageBackdrop?,
    hiddenLayers: Set<Int>,
    measurer: TextMeasurer,
    skip: Element?,
    karaokeState: KaraokeStrokeAnimator.State?,
    skipRefs: Set<com.mobixournal.render.ElementRef> = emptySet(),
) {
    val isPdf = page.background is com.mobixournal.format.model.Background.Pdf && backdrop != null
    if (karaokeState == null) {
        val pdfVersion = if (isPdf) backdrop!!.version else 0
        sheetPicture.draw(
            this, page, viewport, zoom, density, backdrop, hiddenLayers, measurer, skip,
            skipPdfUnderlay = isPdf,
            skipRefs = skipRefs,
            externalUnderlay = if (isPdf) {
                { drawInteractivePdfUnderlay(page, backdrop!!, viewport, zoom, density, measurer) }
            } else null,
            externalUnderlayVersion = pdfVersion,
        )
        return
    }
    if (isPdf) {
        drawInteractivePdfUnderlay(page, backdrop!!, viewport, zoom, density, measurer)
    }
    withTransform({
        translate(viewport.offsetX * density, viewport.offsetY * density)
        scale(zoom, zoom, pivot = Offset.Zero)
    }) {
        drawPageContent(
            page = page,
            pxPerPt = density,
            textMeasurer = measurer,
            backdrop = backdrop,
            hiddenLayers = hiddenLayers,
            skip = skip,
            karaoke = karaokeState,
            skipPdfUnderlay = isPdf,
            skipRefs = skipRefs,
        )
    }
}

/**
 * A page's elements in document order — the one loop that paints ink, and the one a *partial* record
 * reuses when only the strokes added since the last one are new (`PagePicture`).
 *
 * Shared rather than duplicated: a tail picture that painted its strokes with a second rule would let the
 * freshly drawn ink and the ink recorded before it drift apart at a seam. Hidden layers are the caller's
 * filter, so this is exactly the elements it was handed.
 */
internal fun DrawScope.drawElements(
    elements: List<Element>,
    pxPerPt: Float,
    textMeasurer: TextMeasurer,
    /** The element the live field has taken over, or null to paint them all. */
    skip: Element? = null,
    /** The clip sounding over the page, or null when every stroke is drawn as finished. */
    karaoke: KaraokeStrokeAnimator.State? = null,
    skipIndices: Set<Int> = emptySet(),
    cachePaths: Boolean = true,
) {
    for (index in elements.indices) {
        if (index in skipIndices) continue
        val element = elements[index]
        // Identity: the field holds the very element the page holds, so "the box being retyped" is one
        // reference, not a search for an element that looks the same.
        if (element === skip) continue
        drawElement(element, pxPerPt, textMeasurer, karaoke, cachePaths)
    }
}

/**
 * The window's one shadow, under the sheet.
 *
 * On a true-black desk a shadow cannot be darker than the desk, so this is drawn as the few units
 * *above* black that a soft falloff would leave: a faint halo hugging the paper, fading out within
 * `pageShadowDp`. Without it a page on `#000000` reads as a hole cut in the window rather than a sheet
 * lying on a desk — which is why the halo is the one place the desk is not literally black.
 */
internal fun DrawScope.drawPageShadow(sheet: Rect) {
    val radius = DesktopTheme.pageShadow.toPx()
    if (radius <= 0f) return
    val base = DesktopTheme.pageShadowColor
    val outlineAlpha = if (DesktopTheme.isLight) 0.35f else 0.45f
    val outline = base.copy(alpha = outlineAlpha)
    val px = 1f
    // Crisp 1 px ambient contact edge hugging all four sides of the paper sheet.
    drawRect(outline, topLeft = Offset(sheet.left - px, sheet.top - px), size = Size(sheet.width + px * 2f, px))
    drawRect(outline, topLeft = Offset(sheet.left - px, sheet.bottom), size = Size(sheet.width + px * 2f, px))
    drawRect(outline, topLeft = Offset(sheet.left - px, sheet.top), size = Size(px, sheet.height))
    drawRect(outline, topLeft = Offset(sheet.right, sheet.top), size = Size(px, sheet.height))

    val steps = 8
    val peakAlpha = if (DesktopTheme.isLight) 0.22f else 0.30f
    // Four non-overlapping tiled rects per step (zero overdraw beneath the paper, scale-independent).
    // Downward-biased falloff gives a realistic desk elevation shadow.
    var prevTop = 0f
    var prevSide = 0f
    var prevBottom = 0f
    for (step in 1..steps) {
        val fraction = step.toFloat() / steps
        val spread = radius * fraction
        val topSpread = spread * 0.6f
        val sideSpread = spread * 0.85f
        val bottomSpread = spread * 1.15f
        val t = (step - 1f) / steps
        val colour = base.copy(alpha = peakAlpha * (1f - t) * (1f - t))
        val across = sheet.width + sideSpread * 2f
        drawRect(colour, topLeft = Offset(sheet.left - sideSpread, sheet.top - topSpread), size = Size(across, topSpread - prevTop))
        drawRect(colour, topLeft = Offset(sheet.left - sideSpread, sheet.bottom + prevBottom), size = Size(across, bottomSpread - prevBottom))
        drawRect(colour, topLeft = Offset(sheet.left - sideSpread, sheet.top - prevTop), size = Size(sideSpread - prevSide, sheet.height + prevTop + prevBottom))
        drawRect(colour, topLeft = Offset(sheet.right + prevSide, sheet.top - prevTop), size = Size(sideSpread - prevSide, sheet.height + prevTop + prevBottom))
        prevTop = topSpread
        prevSide = sideSpread
        prevBottom = bottomSpread
    }
}

private fun DrawScope.drawElement(
    element: Element,
    scale: Float,
    textMeasurer: TextMeasurer,
    karaoke: KaraokeStrokeAnimator.State? = null,
    cachePaths: Boolean = true,
) {
    when (element) {
        is InkStroke -> drawKaraokeInk(element, scale, karaoke, cachePaths)
        is TextElement -> drawTextBox(element, scale, textMeasurer)
        // A formula: a `<teximage>` read from a `.xopp`, and the one a living math block compiles to
        // (`LivingInk`). Typeset from its source through the shared layout, never left blank.
        is TexImageElement -> drawTexImage(element, scale, textMeasurer)
        is ImageElement -> drawImageElement(element, scale)
        // A living entity is a *recipe*, and `LivingInk` is the one place that compiles it into ink —
        // the same dispatch the Android canvas, `XoppSynthesis`, PDF and SVG export use. Drawing its
        // result here is what keeps a table or a graph identical on both shells without a second
        // renderer to drift: this shell only knows how to paint strokes and text, which is all a
        // compiled entity is.
        else -> if (element.isLivingEntity) {
            // A table's cells are the one family whose ink depends on the font engine: the compiled
            // text carries its own x, so a centred cell has to be placed on what this shell actually
            // draws (`livingTextWidth`), not on the per-character estimate an export falls back to.
            val ink = LivingInk.of(element, livingTextWidth(textMeasurer, scale, this))
            for (item in ink.elements) drawElement(item, scale, textMeasurer, karaoke, cachePaths)
        }
    }
}

/**
 * One stroke at [scale] — shared with the canvas's **live preview** in `PageCanvas`, so the ink being
 * drawn and the ink the lift commits are painted by the same rule (highlighter band, taper, dash).
 */
internal fun DrawScope.drawInkStroke(stroke: InkStroke, scale: Float, cachePaths: Boolean = true) {
    val needsPolyline = stroke.fill != null
    val shapes = if (cachePaths) {
        StrokePathCache.of(stroke, scale, needsPolyline = needsPolyline)
    } else {
        StrokePathCache.uncached(stroke, scale, needsPolyline = needsPolyline)
    }
    drawStrokeShapes(stroke, shapes, scale)
}

/**
 * One stroke under the **karaoke** directive: whole, dimmed because the recording has not reached it,
 * or cut at the point being written.
 *
 * The in-progress stroke is drawn as its **prefix** through the draft cache (the recorded stroke is the
 * cache's identity, so each frame of the animation builds only the outline of the points that are new),
 * and its nib is marked with a glow the way the tablet's own tip painter does: a stroke that grew with no
 * head would read as the page moving rather than as writing.
 */
private fun DrawScope.drawImageElement(element: ImageElement, scale: Float) {
    val bitmap = DesktopImageCache.get(element) ?: return
    val x1 = minOf(element.left, element.right) * scale
    val y1 = minOf(element.top, element.bottom) * scale
    val x2 = maxOf(element.left, element.right) * scale
    val y2 = maxOf(element.top, element.bottom) * scale
    val width = (x2 - x1).roundToInt().coerceAtLeast(1)
    val height = (y2 - y1).roundToInt().coerceAtLeast(1)

    drawImage(
        image = bitmap,
        dstOffset = IntOffset(x1.roundToInt(), y1.roundToInt()),
        dstSize = IntSize(width, height),
    )
}

private fun DrawScope.drawKaraokeInk(
    stroke: InkStroke,
    scale: Float,
    karaoke: KaraokeStrokeAnimator.State?,
    cachePaths: Boolean = true,
) {
    if (karaoke == null) {
        drawInkStroke(stroke, scale, cachePaths)
        return
    }
    when (val directive = KaraokeStrokeAnimator.resolve(stroke, karaoke)) {
        KaraokeStrokeAnimator.RenderDirective.Normal -> drawInkStroke(stroke, scale, cachePaths)
        is KaraokeStrokeAnimator.RenderDirective.Dimmed ->
            drawStrokeShapes(stroke, StrokePathCache.of(stroke, scale, needsPolyline = stroke.fill != null), scale, Color(directive.colorArgb))
        is KaraokeStrokeAnimator.RenderDirective.Animating -> {
            val visible = directive.visiblePoints
            if (visible.size >= 2) {
                val shapes = StrokePathCache.draft(
                    identity = stroke,
                    tool = stroke.tool,
                    lineStyle = stroke.lineStyle,
                    points = visible,
                    scale = scale,
                    needsPolyline = stroke.fill != null,
                    capStyle = stroke.capStyle ?: "round",
                )
                drawStrokeShapes(stroke, shapes, scale, points = visible)
            }
            directive.activeTip?.let { drawWrittenTip(stroke, it, scale) }
        }
    }
}

/** The nib of the stroke being written: a soft halo and its own head, at the last point reached. */
private fun DrawScope.drawWrittenTip(stroke: InkStroke, tip: StrokePoint, scale: Float) {
    val colour = Color(InkGeometry.renderColor(stroke.tool, stroke.color))
    val at = Offset((tip.x * scale).toFloat(), (tip.y * scale).toFloat())
    val radius = (tip.width * scale).toFloat().coerceAtLeast(1f)
    drawCircle(colour.copy(alpha = 0.22f), radius = radius * 2f, center = at)
    drawCircle(colour, radius = radius * 0.55f, center = at)
}

/**
 * One stroke's cached geometry, painted — the half [drawInkStroke] and the live draft share.
 *
 * The paths come from [StrokePathCache], so a re-recorded page replays outlines it already built instead
 * of rebuilding a path per stroke per frame, and the draft being drawn is cached by its own length.
 */
internal fun DrawScope.drawStrokeShapes(
    stroke: InkStroke,
    shapes: StrokePathCache.Shapes,
    scale: Float,
    /** A colour the stroke is drawn in instead of its own — the karaoke dimming. */
    colour: Color? = null,
    /** The points [shapes] were built from, when they are a **prefix** of the stroke's own. */
    points: List<StrokePoint> = stroke.points,
) {
    val pts = points
    if (pts.size < 2) return
    val color = colour ?: Color(InkGeometry.renderColor(stroke.tool, stroke.color))

    stroke.fill?.let { fillAlpha ->
        val fillPath = shapes.polyline ?: PageInk.polyline(pts, scale)
        drawPath(
            path = fillPath,
            color = color.copy(alpha = fillAlpha.coerceIn(0, 255) / 255f),
            blendMode = if (stroke.tool == Tool.HIGHLIGHTER) BlendMode.Multiply else BlendMode.SrcOver,
        )
    }

    val cap = when (stroke.capStyle) {
        "butt" -> StrokeCap.Butt
        "square" -> StrokeCap.Square
        else -> StrokeCap.Round
    }

    if (stroke.tool == Tool.HIGHLIGHTER) {
        // One translucent band filled as CCW convex primitives and multiplied into the paper,
        // bypassing Skia Ganesh D3D12 stroke-tessellator spikes while preserving uniform alpha.
        if (InkGeometry.isZeroLength(pts)) {
            drawCircle(
                color = color,
                radius = ((shapes.bandWidthPx ?: 1f) / 2f).coerceAtLeast(0.5f),
                center = Offset((pts[0].x * scale).toFloat(), (pts[0].y * scale).toFloat()),
                blendMode = BlendMode.Multiply,
            )
            return
        }
        val fillBand = shapes.bandFill
            ?: PageInk.bandPath(pts, InkGeometry.bandWidth(pts), scale, stroke.capStyle ?: "round")
        drawPath(
            path = fillBand,
            color = color,
            blendMode = BlendMode.Multiply,
        )
        return
    }

    val chunks = shapes.taperChunks
    if (chunks != null) {
        if (color.alpha >= 0.999f) {
            for (chunk in chunks) drawPath(chunk, color)
        } else {
            // Translucent pressure drafts cannot stack overlapping seam discs; draw one unified outline.
            drawPath(PageInk.taperPath(pts, scale), color)
        }
        return
    }

    if (shapes.taper == null) {
        val widthPt = pts.first().width
        if (InkGeometry.isZeroLength(pts)) {
            drawCircle(
                color = color,
                radius = ((widthPt * scale) / 2.0).toFloat().coerceAtLeast(0.5f),
                center = Offset((pts[0].x * scale).toFloat(), (pts[0].y * scale).toFloat()),
            )
            return
        }
        drawPath(
            shapes.polyline ?: PageInk.polyline(pts, scale),
            color,
            style = Stroke(
                width = (widthPt * scale).toFloat().coerceAtLeast(0.5f),
                cap = cap,
                join = StrokeJoin.Round,
                pathEffect = PageInk.dashEffect(stroke.lineStyle, widthPt, scale),
            ),
        )
    } else {
        // A pressure stroke keeps its taper by filling one variable-width outline.
        drawPath(shapes.taper, color)
    }
}

private fun DrawScope.drawTextBox(box: TextElement, scale: Float, textMeasurer: TextMeasurer) {
    val plain = box.plainText
    if (plain.isBlank()) return
    val face = textFace(box.font)
    if (!box.isRichOrWrapped) {
        val layout = textMeasurer.measure(
            text = box.content,
            style = TextStyle(
                color = Color(box.color),
                fontSize = (box.size * scale).toFloat().toSp(),
                fontFamily = face.family,
                fontWeight = face.weight,
                fontStyle = face.style,
                lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Top, trim = LineHeightStyle.Trim.None),
            ),
        )
        drawText(layout, topLeft = Offset((box.x * scale).toFloat(), (box.y * scale).toFloat()))
        return
    }
    val baseAnnotated = DesktopRichText.toAnnotatedString(
        runs = box.runs,
        fallbackText = plain,
        defaultFont = box.font,
        defaultSize = box.size,
        defaultColor = box.color,
        scaleForToSp = scale,
        useToSp = true,
        density = density,
        fontScale = fontScale,
    )
    val (annotated, _) = DesktopRichText.toListVisualAnnotatedString(
        annotated = baseAnnotated,
        rawText = plain,
        listKind = box.listKind,
        defaultSize = box.size,
        defaultColor = box.color,
        scaleForToSp = scale,
        useToSp = true,
        density = density,
        fontScale = fontScale,
    )
    val composeAlign = when (box.align) {
        com.mobixournal.format.model.TextAlign.LEFT -> TextAlign.Start
        com.mobixournal.format.model.TextAlign.CENTER -> TextAlign.Center
        com.mobixournal.format.model.TextAlign.RIGHT -> TextAlign.End
        com.mobixournal.format.model.TextAlign.JUSTIFY -> TextAlign.Justify
    }
    val textConstraints = box.widthPt?.let {
        Constraints.fixedWidth((it * scale).roundToInt().coerceAtLeast(1))
    } ?: Constraints()
    val richLineHeight = if (box.lineSpacing == 1.0) {
        TextUnit.Unspecified
    } else {
        (box.size * scale * RichTextLayout.naturalLineHeightRatio(box.font) * box.lineSpacing).toFloat().toSp()
    }
    val layout = textMeasurer.measure(
        text = annotated,
        style = TextStyle(
            color = Color(box.color),
            fontSize = (box.size * scale).toFloat().toSp(),
            fontFamily = face.family,
            fontWeight = face.weight,
            fontStyle = face.style,
            textAlign = composeAlign,
            lineHeight = richLineHeight,
            lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Top, trim = LineHeightStyle.Trim.None),
        ),
        constraints = textConstraints,
    )
    drawText(layout, topLeft = Offset((box.x * scale).toFloat(), (box.y * scale).toFloat()))
}

/**
 * The window's font engine, handed to a living table ([TextWidth]).
 *
 * A cell's text is compiled into ink that carries its own `x`, and centring it needs the string's
 * real advance — a narrow column shows the estimate's error as text sitting left of its midline. The
 * tablet has handed its `Paint` to `TableInk` since the tables were fixed there; this is the window's
 * half of the same answer, so a table on the sheet is placed identically on both shells.
 *
 * It measures with the very style [drawTextBox] draws a cell with: the same face resolved from
 * [InkTokens.FIGURE_LABEL_FONT] (`textFace`), the same pt→px size, and the same density-folding
 * `toSp`. The width comes back in **page points**, because that is the unit a compiled cell is placed
 * in. Exports pass no measurer at all (`.xopp`, PDF and SVG have no glyphs to ask), which is why they
 * keep the estimate, now [com.mobixournal.render.TextAdvance]'s measured per-glyph one.
 */
internal fun livingTextWidth(measurer: TextMeasurer, pxPerPt: Float, density: Density): TextWidth {
    val face = textFace(InkTokens.FIGURE_LABEL_FONT)
    fun styleFor(sizePt: Double, bold: Boolean): TextStyle = with(density) {
        TextStyle(
            fontSize = (sizePt * pxPerPt).toFloat().toSp(),
            fontFamily = face.family,
            fontWeight = if (bold) FontWeight.Bold else face.weight,
            fontStyle = face.style,
        )
    }
    return object : TextWidth {
        override fun of(text: String, sizePt: Double, bold: Boolean): Double =
            measurer.measure(text = text, style = styleFor(sizePt, bold)).multiParagraph.width.toDouble() / pxPerPt

        /** Two lines of the same style, so their baselines state the leading the cell is drawn with. */
        override fun lineHeightOf(sizePt: Double, bold: Boolean): Double {
            val layout = measurer.measure(text = "Ag\nAg", style = styleFor(sizePt, bold))
            if (layout.lineCount < 2) return sizePt * InkTokens.FIGURE_LABEL_LINE_H
            return (layout.getLineBaseline(1) - layout.getLineBaseline(0)).toDouble() / pxPerPt
        }
    }
}
