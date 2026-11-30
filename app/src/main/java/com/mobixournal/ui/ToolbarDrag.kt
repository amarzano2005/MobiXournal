package com.mobixournal.ui

import kotlin.math.roundToInt

/** Finger movement stays in window pixels. Row crossings include the page scroll since pickup. */
internal data class ToolbarDrag(
    val index: Int,
    val startY: Float,
    val pointerY: Float,
    val startScroll: Int,
) {
    fun offset(scroll: Int): Float = pointerY - startY + scroll - startScroll

    /** The nearest destination slot in a uniform stack. */
    fun nearestSlot(pitch: Int, lastIndex: Int, scroll: Int): Int =
        (index + (offset(scroll) / pitch).roundToInt()).coerceIn(0, lastIndex)

    /** Compare the lifted row's center with the actual centers of its stationary neighbors. */
    fun target(heights: List<Int>, scroll: Int): Int {
        if (index !in heights.indices || heights.any { it <= 0 }) return index
        val travel = offset(scroll)
        val direction = if (travel < 0) -1 else 1
        val distance = kotlin.math.abs(travel)
        var edge = heights[index] / 2f
        var target = index
        var neighbor = index + direction
        while (neighbor in heights.indices) {
            val height = heights[neighbor]
            if (distance < edge + height / 2f) break
            target = neighbor
            edge += height
            neighbor += direction
        }
        return target
    }
}
