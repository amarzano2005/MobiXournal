package com.mobixournal.desktop.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.ink.pagePointOf
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Page
import com.mobixournal.render.Bounds
import com.mobixournal.render.PageSelection
import com.mobixournal.render.SelectionEdit
import com.mobixournal.render.SelectionRegion
import com.mobixournal.render.SelectionTester
import com.mobixournal.render.rectRegion
import org.jetbrains.skia.Surface
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Windows desktop implementation of **Select background (flatten)** (`DesktopTool.BG_SELECT`).
 *
 * Clips a marquee rectangle to page bounds, renders the cropped sheet region (background + ruling +
 * visible layers) into a PNG-backed [ImageElement] capped at [MAX_SIDE_PX], and puts it on the
 * shell clipboard — mirroring Android's `BackgroundSelection.kt` / `PageRegionRenderer.kt`.
 */
internal object DesktopBackgroundSelection {
    const val MAX_SIDE_PX = 2048
    const val MIN_SIDE_PT = 2.0

    /** Clip [raw] to `[0..page.width, 0..page.height]`, or return null if degenerate. */
    fun clipToPage(page: Page, raw: SelectionRegion): SelectionRegion.Rect? {
        val b = raw.bounds
        val left = b.left.coerceIn(0.0, page.width)
        val top = b.top.coerceIn(0.0, page.height)
        val right = b.right.coerceIn(0.0, page.width)
        val bottom = b.bottom.coerceIn(0.0, page.height)
        if (right - left < MIN_SIDE_PT || bottom - top < MIN_SIDE_PT) return null
        return rectRegion(left, top, right, bottom)
    }

    /** Rasterise [region] of [page] into PNG bytes, capped at [MAX_SIDE_PX] per side. */
    fun renderRegionPng(
        page: Page,
        region: Bounds,
        scale: Float = 2f,
        hiddenLayers: Set<Int> = emptySet(),
        backdrop: PageBackdrop? = null,
    ): ByteArray? {
        val rw = region.right - region.left
        val rh = region.bottom - region.top
        if (rw <= 0.0 || rh <= 0.0) return null
        val capScale = minOf(
            scale.toDouble().coerceAtLeast(1.0),
            MAX_SIDE_PX / max(rw, rh),
        ).toFloat()
        val w = (rw * capScale).roundToInt().coerceAtLeast(1)
        val h = (rh * capScale).roundToInt().coerceAtLeast(1)
        val density = Density(1f)
        val measurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(),
            defaultDensity = density,
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        val surface = Surface.makeRasterN32Premul(w, h)
        return try {
            CanvasDrawScope().draw(
                density = density,
                layoutDirection = LayoutDirection.Ltr,
                canvas = surface.canvas.asComposeCanvas(),
                size = Size(w.toFloat(), h.toFloat()),
            ) {
                translate(
                    left = -(region.left * capScale).toFloat(),
                    top = -(region.top * capScale).toFloat(),
                ) {
                    drawPageContent(
                        page = page,
                        pxPerPt = capScale,
                        textMeasurer = measurer,
                        backdrop = backdrop,
                        hiddenLayers = hiddenLayers,
                        cachePaths = false,
                    )
                }
            }
            val bitmap = surface.makeImageSnapshot().toComposeImageBitmap()
            val out = ByteArrayOutputStream()
            if (!ImageIO.write(bitmap.toAwtImage(), "png", out)) return null
            out.toByteArray()
        } finally {
            surface.close()
        }
    }

    /** Flatten the active background region onto [clipboard] as a single [ImageElement]. */
    fun capture(
        tab: DesktopTab,
        clipboard: DesktopClipboard,
        backdrop: PageBackdrop? = null,
        scale: Float = 2f,
    ): Boolean {
        val region = tab.backgroundRegion ?: return false
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
        val png = renderRegionPng(page, region.bounds, scale, tab.hiddenOn(tab.page), backdrop) ?: return false
        val b = region.bounds
        clipboard.put(listOf(ImageElement(b.left, b.top, b.right, b.bottom, png)))
        return true
    }

    /** Flatten onto [clipboard], then delete elements wholly inside the region on the active layer. */
    fun cut(
        tab: DesktopTab,
        clipboard: DesktopClipboard,
        backdrop: PageBackdrop? = null,
        scale: Float = 2f,
        onEdited: (Int) -> Unit = {},
    ): Boolean {
        val region = tab.backgroundRegion ?: return false
        if (!capture(tab, clipboard, backdrop, scale)) return false
        val index = tab.page
        val page = runCatching { tab.document.page(index) }.getOrNull() ?: return false
        val refs = SelectionTester.inRect(page, region.bounds, onlyLayer = tab.inkLayer(page))
        if (refs.isNotEmpty()) {
            val before = tab.document.snapshot()
            val deleted = SelectionEdit.delete(page, PageSelection(region, refs))
            if (tab.document.editPage(index) { deleted } != null) {
                tab.record(before)
                onEdited(index)
            }
        }
        tab.backgroundRegion = null
        return true
    }
}

/** Rect-only drag for **Select background (flatten)** (`DesktopTool.BG_SELECT`). */
internal suspend fun AwaitPointerEventScope.backgroundSelectPress(
    down: PointerInputChange,
    tool: DesktopTool,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    previewRegion: MutableState<SelectionRegion?>?,
    onLiveDrag: ((() -> Unit)?) -> Unit,
): Boolean {
    if (tool != DesktopTool.BG_SELECT) return false
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return true
    tab.selection = null; tab.pdfTextSelection = null; tab.backgroundRegion = null
    val (x0, y0) = pagePointOf(down.position.x, down.position.y, density, view.current())
    var cancelled = false
    var currentRect: SelectionRegion.Rect? = null
    onLiveDrag { cancelled = true; previewRegion?.value = null; view.endDrag() }
    view.beginDrag(down.position.x, down.position.y) { px, py ->
        if (cancelled) return@beginDrag
        val (x1, y1) = pagePointOf(px, py, density, view.current())
        currentRect = DesktopBackgroundSelection.clipToPage(page, rectRegion(x0, y0, x1, y1))
        previewRegion?.value = currentRect
    }
    try {
        while (!cancelled) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: continue
            if (cancelled) break
            val (x1, y1) = pagePointOf(change.position.x, change.position.y, density, view.current())
            currentRect = DesktopBackgroundSelection.clipToPage(page, rectRegion(x0, y0, x1, y1))
            previewRegion?.value = currentRect
            view.moved(change.position.x, change.position.y)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                tab.backgroundRegion = currentRect
                break
            }
            change.consume()
        }
    } finally {
        view.endDrag(); previewRegion?.value = null; onLiveDrag(null)
    }
    return true
}

/** Floating action capsule shown while a **Select background (flatten)** region is held. */
@Composable
internal fun DesktopBackgroundRegionBar(
    visible: Boolean,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .padding(bottom = 14.dp)
            .clip(shape)
            .background(DesktopTheme.glass)
            .border(1.dp, DesktopTheme.hairline, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Background region", color = DesktopTheme.inkMuted, style = DesktopTheme.label, modifier = Modifier.padding(start = 6.dp, end = 4.dp))
        DesktopTextAction("Copy", onCopy, minHeight = 30.dp)
        DesktopTextAction("Cut", onCut, minHeight = 30.dp)
        DesktopTextAction("Cancel", onClear, minHeight = 30.dp)
    }
}
