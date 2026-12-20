package com.mobixournal.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.mobixournal.format.model.Page
import com.mobixournal.render.Pane0StandInSnapshot
import com.mobixournal.render.renderSplitStandInPageBitmap
import com.mobixournal.ui.theme.rememberCanvasChromeColors

/**
 * Stand-in content rendered inside Split View's right overlay while the pane slides in/out or while
 * Pane 1's `DrawingSurfaceView` prepares its first live frame, preventing black-hole flashes.
 */
internal data class SplitStandInState(
    val page: Page? = null,
    val snapshot: Bitmap? = null,
    val tabId: String? = null,
)

/** Destination rectangle in workspace pixels for Pane 0's GPU stand-in blit. */
internal data class StandInDrawRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * Compute where Pane 0's captured stand-in bitmap lands at [liveUsableW] and [liveTopPx],
 * matching [ViewportState.updateChromeInsets] anchoring (top edge when unscrolled, centre when scrolled).
 */
internal fun computePane0StandInRect(
    capturedUsableW: Float,
    capturedUsableH: Float,
    extraTopPx: Float,
    extraBottomPx: Float,
    centerVerticalAnchor: Boolean,
    liveUsableW: Float,
    liveTopPx: Float,
    totalHeightPx: Float,
): StandInDrawRect {
    val s = (liveUsableW / capturedUsableW.coerceAtLeast(1f)).coerceAtLeast(0.01f)
    val totalBmpH = (capturedUsableH + extraTopPx + extraBottomPx) * s
    val dstTop = if (!centerVerticalAnchor) {
        liveTopPx - extraTopPx * s
    } else {
        val liveCenterY = liveTopPx + (totalHeightPx - liveTopPx).coerceAtLeast(1f) / 2f
        liveCenterY - (extraTopPx + capturedUsableH / 2f) * s
    }
    return StandInDrawRect(left = 0f, top = dstTop, right = liveUsableW, bottom = dstTop + totalBmpH)
}

/** Shared bridge between `MainActivityTabs`, `EditorPaneView`, and `SplitLayout` for split stand-ins. */
internal object SplitStandInBus {
    var state by mutableStateOf(SplitStandInState())
    var pane0 by mutableStateOf<Pane0StandInSnapshot?>(null)
    var pane1Ready by mutableStateOf(false)
}

private val standInBlitPaint = Paint(Paint.FILTER_BITMAP_FLAG)

@Composable
internal fun SplitPane0StandIn(
    standIn: Pane0StandInSnapshot,
    workspaceWidthPx: Float,
    overlaySpanPx: Float,
    splitProgressProvider: () -> Float,
    liveTopPxProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val chrome = rememberCanvasChromeColors()
    val dstRect = remember { RectF() }
    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        val snap = standIn.bitmap
        if (snap.isRecycled || size.width <= 0f || size.height <= 0f) return@Canvas
        val p = splitProgressProvider().coerceIn(0f, 1f)
        val liveW = (workspaceWidthPx - overlaySpanPx * p).coerceAtLeast(1f)
        val liveTop = liveTopPxProvider()
        val rect = computePane0StandInRect(
            capturedUsableW = standIn.capturedUsableWidthPx,
            capturedUsableH = standIn.capturedUsableHeightPx,
            extraTopPx = standIn.extraTopPx,
            extraBottomPx = standIn.extraBottomPx,
            centerVerticalAnchor = standIn.centerVerticalAnchor,
            liveUsableW = liveW,
            liveTopPx = liveTop,
            totalHeightPx = size.height,
        )
        clipRect(left = 0f, top = 0f, right = liveW, bottom = size.height) {
            drawRect(color = Color(chrome.backdrop))
            drawIntoCanvas { canvas ->
                dstRect.set(rect.left, rect.top, rect.right, rect.bottom)
                canvas.nativeCanvas.drawBitmap(snap, null, dstRect, standInBlitPaint)
            }
        }
    }
}

@Composable
internal fun SplitPaneStandIn(
    standIn: SplitStandInState,
    topInsetPx: Float,
    rightInsetPx: Float,
    modifier: Modifier = Modifier,
) {
    val chrome = rememberCanvasChromeColors()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val pageBitmap = remember(standIn.snapshot, standIn.page, canvasSize, topInsetPx, rightInsetPx, chrome) {
        if (standIn.snapshot != null && !standIn.snapshot.isRecycled) {
            null
        } else {
            val page = standIn.page ?: return@remember null
            if (canvasSize.width <= 0 || canvasSize.height <= 0) return@remember null
            renderSplitStandInPageBitmap(
                page = page,
                viewWidthPx = canvasSize.width,
                viewHeightPx = canvasSize.height,
                topInsetPx = topInsetPx,
                rightInsetPx = rightInsetPx,
                backdropColor = chrome.backdrop,
                outlineColor = chrome.pageOutline,
            )
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { canvasSize = it },
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        drawRect(color = Color(chrome.backdrop))
        val blit = standIn.snapshot?.takeUnless(Bitmap::isRecycled) ?: pageBitmap?.takeUnless(Bitmap::isRecycled)
            ?: return@Canvas
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawBitmap(blit, null, RectF(0f, 0f, size.width, size.height), standInBlitPaint)
        }
    }
}
