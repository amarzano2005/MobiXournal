package com.mobixournal.render

import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.isLivingEntity
import kotlin.math.abs

/**
 * Shared style properties and quick-style capabilities across a selection.
 *
 * Under the unified Option 1 contract, selecting a **single living element** disables quick
 * Recolour / Width / LineStyle buttons on the floating SelectionBar so all rich styling lives
 * unambiguously in its Inspector (via **Edit**). Strokes, text, and multi-element selections
 * keep quick style controls enabled.
 */
data class SelectionStyleSummary(
    val color: Int? = null,
    val widthPt: Double? = null,
    val lineStyle: LineStyle? = null,
    val uniformWidth: Boolean = true,
    val isSingleLivingElement: Boolean = false,
    val supportsRecolor: Boolean = false,
    val supportsWidth: Boolean = false,
    val supportsLineStyle: Boolean = false,
) {
    /**
     * Returns the slot in [widthSlots] matching [widthPt]: exact (within [WIDTH_EPSILON]) for
     * uniform-width elements, or the nearest slot for pressure-sensitive strokes whose raw
     * per-vertex widths taper around the nominal pen width.
     */
    fun matchWidthSlot(widthSlots: List<Float>): Float? {
        val target = widthPt?.toFloat() ?: return null
        if (widthSlots.isEmpty()) return null
        return if (uniformWidth) {
            widthSlots.firstOrNull { abs(it - target) <= WIDTH_EPSILON_FLOAT }
        } else {
            widthSlots[PenPalette.widthSlot(target, widthSlots)]
        }
    }

    companion object {
        val EMPTY = SelectionStyleSummary()

        private const val WIDTH_EPSILON = 0.05
        private const val WIDTH_EPSILON_FLOAT = 0.05f

        fun of(elements: List<Element>): SelectionStyleSummary {
            if (elements.isEmpty()) return EMPTY
            val colors = elements.mapNotNull(::colorOf)
            val widthEntries = elements.mapNotNull(::widthEntryOf)
            val styles = elements.mapNotNull(::lineStyleOf)
            val allUniform = widthEntries.all { it.second }
            val common = commonWidth(widthEntries.map { it.first }, allUniform)
            val singleLiving = elements.size == 1 && elements[0].isLivingEntity
            return SelectionStyleSummary(
                color = commonExact(colors),
                widthPt = common,
                lineStyle = commonExact(styles),
                uniformWidth = allUniform,
                isSingleLivingElement = singleLiving,
                supportsRecolor = !singleLiving && colors.isNotEmpty(),
                supportsWidth = !singleLiving && widthEntries.isNotEmpty(),
                supportsLineStyle = !singleLiving && styles.isNotEmpty(),
            )
        }

        private fun <T> commonExact(values: List<T>): T? {
            if (values.isEmpty()) return null
            val first = values.first()
            return if (values.all { it == first }) first else null
        }

        private fun commonWidth(values: List<Double>, uniform: Boolean): Double? {
            if (values.isEmpty()) return null
            val first = values.first()
            val tolerance = if (uniform) WIDTH_EPSILON else maxOf(WIDTH_EPSILON, first * 0.25)
            return if (values.all { abs(it - first) <= tolerance }) first else null
        }

        private fun colorOf(element: Element): Int? = when (element) {
            is Stroke -> element.color
            is TextElement -> element.color
            is TexImageElement -> element.color
            is MathBlockElement -> element.color
            is CircuitElement -> element.strokeColor
            is ParametricShapeElement -> element.strokeColor
            is SplineElement -> element.color
            is TableElement -> element.borderColor
            else -> null
        }

        private fun widthEntryOf(element: Element): Pair<Double, Boolean>? = when (element) {
            is Stroke -> strokeWidth(element)?.let { it to element.uniformWidth }
            is CircuitElement -> element.strokeWidth to true
            is ParametricShapeElement -> element.strokeWidth to true
            is SplineElement -> element.width to true
            is TableElement -> element.borderWidth to true
            else -> null
        }

        /**
         * For uniform strokes every point carries the exact width; for pressure-sensitive strokes
         * the first point is a light pen-down taper, so use the 90th-percentile width instead.
         */
        private fun strokeWidth(stroke: Stroke): Double? {
            if (stroke.points.isEmpty()) return null
            if (stroke.uniformWidth || stroke.points.size == 1) return stroke.points.first().width
            val sorted = stroke.points.map { it.width }.sorted()
            val idx = ((sorted.size - 1) * 0.9).toInt().coerceIn(0, sorted.lastIndex)
            return sorted[idx]
        }

        private fun lineStyleOf(element: Element): LineStyle? = when (element) {
            is Stroke -> element.lineStyle
            is ParametricShapeElement -> element.lineStyle
            is SplineElement -> element.lineStyle
            else -> null
        }
    }
}
