package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.PdfAnnotationEditBar
import com.mobixournal.desktop.io.PdfAnnotationEditUi
import com.mobixournal.desktop.io.PdfTextCopyBar
import com.mobixournal.desktop.io.PdfTextCopyUi
import com.mobixournal.desktop.io.PdfTextHandlesOverlay
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.TextBoxHost
import com.mobixournal.desktop.tools.TextBoxUi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.mobixournal.render.Bounds

/**
 * What is drawn **over** the sheet: the Text tool's field and the selection's bar, plus the line a page
 * that cannot be read shows.
 *
 * It lives apart from `PageCanvas` because the canvas is already the page's state, its gestures and its
 * painter, and because the two overlays share one mapping — page points to the canvas's pixels — that
 * must be computed once, from the sheet's own zoom and offsets, so the field and the bar cannot disagree
 * about where the page is (`SourceStructureTest` keeps both files inside the budget).
 */
@Composable
internal fun SheetOverlays(
    text: TextBoxUi,
    zoom: Float,
    density: Float,
    offsetX: Float,
    offsetY: Float,
    selectionBounds: Bounds?,
    selectionBar: SelectionBarUi,
    /** The canvas as it was measured, in pixels — zero before its first layout pass. */
    canvas: Size,
    viewW: Float,
    viewH: Float,
    pageW: Float = 0f,
    pageH: Float = 0f,
    viewport: Viewport? = null,
    onViewport: (Viewport) -> Unit = {},
    /** The PDF text selection's own Copy bar, or null when nothing is selected on the page. */
    pdfText: PdfTextCopyUi? = null,
    /** Tapped existing PDF annotation editor, or null. */
    pdfAnnotationEdit: PdfAnnotationEditUi? = null,
    /** Reports the AWT cursor a handle drag holds, or null when the gesture ends. */
    onDragCursor: (Int?) -> Unit = {},
    /** Floating toolbar insets so selection overlays never sit behind chrome strips. */
    chrome: ChromeInset = ChromeInset.NONE,
) {
    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentViewport by rememberUpdatedState(viewport)
    val edgeScroll = remember(text.box?.tabKey, text.box?.page) { EdgeScroll() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { overlayCoords = it })
    TextBoxHost(
        box = text.box,
        zoom = zoom,
        density = density,
        offsetX = offsetX,
        offsetY = offsetY,
        onChange = text.onChange,
        textUi = text,
        onDragCursor = onDragCursor,
        onEdgeScroll = { winX, winY, dtMs ->
            stepTextEdgeScroll(
                edgeScroll, overlayCoords, currentViewport, winX, winY, dtMs,
                viewW, viewH, pageW, pageH, density, zoom, chrome, onViewport,
            )
        },
    )
    // One canvas size for the selection's chrome: the handles and the capsule must agree about the pane they
    // are clamped to, so neither computes its own fallback while the sheet has not been measured yet.
    val surface = if (canvas == Size.Zero) Size(viewW * density, viewH * density) else canvas
    pdfText?.let { copy ->
        // The dots first: they are the range's own controls, and the bar below stands clear of the one the reader
        // last touched.
        PdfTextHandlesOverlay(
            ui = copy,
            zoom = zoom,
            density = density,
            offsetX = offsetX,
            offsetY = offsetY,
            canvas = surface,
        )
        PdfTextCopyBar(
            ui = copy,
            zoom = zoom,
            density = density,
            offsetX = offsetX,
            offsetY = offsetY,
            canvas = surface,
            chrome = chrome,
        )
    }
    pdfAnnotationEdit?.let { edit ->
        PdfAnnotationEditBar(
            ui = edit,
            zoom = zoom,
            density = density,
            offsetX = offsetX,
            offsetY = offsetY,
            canvas = surface,
            chrome = chrome,
        )
    }
    // Both the selection bar and the paste-only stand-in own their own GlassPresence inside
    // SelectionBarHost so each plays its arrival/departure spring in place.
    SelectionBarHost(
        bar = selectionBar,
        selectionBounds = if (text.box != null) null else selectionBounds,
        zoom = zoom,
        density = density,
        offsetX = offsetX,
        offsetY = offsetY,
        canvas = surface,
        chrome = chrome,
    )
}

/**
 * What a page that cannot be read says — the same sentence in the same place, so a broken page is one
 * line about the page and not a stack of chrome around it.
 */
@Composable
internal fun BoxScope.PageReadFailure(reason: String?) {
    Text(
        text = "Could not read this page: ${reason ?: "no reason given"}",
        color = DesktopTheme.danger,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.align(Alignment.Center),
    )
}

private fun stepTextEdgeScroll(
    edgeScroll: EdgeScroll,
    coords: LayoutCoordinates?,
    vp: Viewport?,
    winX: Float,
    winY: Float,
    dtMs: Float,
    viewW: Float,
    viewH: Float,
    pageW: Float,
    pageH: Float,
    density: Float,
    zoom: Float,
    chrome: ChromeInset,
    onViewport: (Viewport) -> Unit,
): Pair<Double, Double> {
    if (coords == null || vp == null) return 0.0 to 0.0
    val local = coords.windowToLocal(Offset(winX, winY))
    if (dtMs <= 0f) {
        edgeScroll.begin(local.x, local.y, viewW, viewH, density, chrome)
        return 0.0 to 0.0
    }
    val (dxPx, dyPx) = edgeScroll.step(dtMs, local.x, local.y, viewW, viewH, density, chrome)
    if (dxPx == 0f && dyPx == 0f) return 0.0 to 0.0
    val next = vp.pannedBy(dxPx / density, dyPx / density, pageW, pageH, viewW, viewH, margin = PAGE_MARGIN_DP)
    val actualDxDp = next.offsetX - vp.offsetX
    val actualDyDp = next.offsetY - vp.offsetY
    edgeScroll.notifyClamped(kotlin.math.abs(actualDxDp) > 1e-4f, kotlin.math.abs(actualDyDp) > 1e-4f)
    if (actualDxDp == 0f && actualDyDp == 0f) return 0.0 to 0.0
    onViewport(next)
    return (-actualDxDp / zoom).toDouble() to (-actualDyDp / zoom).toDouble()
}
