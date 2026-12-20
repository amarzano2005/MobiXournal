package com.mobixournal.ui

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider

internal class ToolbarPopupPositionProvider(
    private val density: Density,
    private val verticalGap: Dp = 0.dp,
    private val onPositionCalculated: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    private val verticalMargin = with(density) { 48.dp.roundToPx() }
    private val verticalGapPx = with(density) { verticalGap.roundToPx() }
    private var lastPlacement: Placement? = null
    private var retainedPlacement: Placement? = null

    val retainedWidth: Int? get() = retainedPlacement?.width

    fun retainPlacement() {
        retainedPlacement = lastPlacement
    }

    fun clearRetainedPlacement() {
        retainedPlacement = null
    }

    private data class Placement(val offset: IntOffset, val width: Int, val windowSize: IntSize)

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val startToAnchorStart = if (layoutDirection == LayoutDirection.Ltr) {
            anchorBounds.left
        } else {
            anchorBounds.right - popupContentSize.width
        }
        val endToAnchorEnd = if (layoutDirection == LayoutDirection.Ltr) {
            anchorBounds.right - popupContentSize.width
        } else {
            anchorBounds.left
        }
        val windowBoundaryX = if (anchorBounds.center.x < windowSize.width / 2) {
            0
        } else {
            windowSize.width - popupContentSize.width
        }

        val xCandidates = listOf(startToAnchorStart, endToAnchorEnd, windowBoundaryX)
        val x = xCandidates.firstOrNull { candidate ->
            candidate in 0..(windowSize.width - popupContentSize.width)
        } ?: windowBoundaryX

        val topToAnchorBottom = anchorBounds.bottom + verticalGapPx
        val bottomToAnchorTop = anchorBounds.top - popupContentSize.height - verticalGapPx
        val centerToAnchorTop = anchorBounds.top - popupContentSize.height / 2
        val windowBoundaryY = if (anchorBounds.center.y < windowSize.height / 2) {
            verticalMargin
        } else {
            windowSize.height - verticalMargin - popupContentSize.height
        }

        val yCandidates = listOf(topToAnchorBottom, bottomToAnchorTop, centerToAnchorTop, windowBoundaryY)
        val y = yCandidates.firstOrNull { candidate ->
            candidate in verticalMargin..(windowSize.height - verticalMargin - popupContentSize.height)
        } ?: yCandidates.firstOrNull { candidate ->
            candidate in 0..(windowSize.height - popupContentSize.height)
        } ?: windowBoundaryY

        val retained = retainedPlacement?.takeIf { it.windowSize == windowSize }?.offset
        val finalX = (retained?.x ?: x).coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width))
        val finalY = (retained?.y ?: y).coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height))
        val menuOffset = IntOffset(finalX, finalY)
        lastPlacement = Placement(menuOffset, popupContentSize.width, windowSize)
        val menuBounds = IntRect(offset = menuOffset, size = popupContentSize)

        val pivotX = when {
            menuBounds.left >= anchorBounds.right -> 0f
            menuBounds.right <= anchorBounds.left -> 1f
            menuBounds.width == 0 -> 0f
            else -> {
                val intersectionCenter = (maxOf(anchorBounds.left, menuBounds.left) + minOf(anchorBounds.right, menuBounds.right)) / 2
                ((intersectionCenter - menuBounds.left).toFloat() / menuBounds.width).coerceIn(0f, 1f)
            }
        }
        val pivotY = when {
            menuBounds.top >= anchorBounds.bottom -> 0f
            menuBounds.bottom <= anchorBounds.top -> 1f
            menuBounds.height == 0 -> 0f
            else -> {
                val intersectionCenter = (maxOf(anchorBounds.top, menuBounds.top) + minOf(anchorBounds.bottom, menuBounds.bottom)) / 2
                ((intersectionCenter - menuBounds.top).toFloat() / menuBounds.height).coerceIn(0f, 1f)
            }
        }

        onPositionCalculated(TransformOrigin(pivotX, pivotY))
        return menuOffset
    }
}

