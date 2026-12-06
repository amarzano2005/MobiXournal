package com.mobixournal.ui

import com.mobixournal.design.ReorderMath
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
    fun target(heights: List<Int>, scroll: Int): Int =
        ReorderMath.centerCrossTarget(index, offset(scroll), heights)
}
