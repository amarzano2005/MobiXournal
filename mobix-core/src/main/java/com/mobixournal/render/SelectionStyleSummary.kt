package com.mobixournal.render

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
import kotlin.math.abs

/**
 * Shared style properties across a selection, or null per field when absent or mixed.
 */
data class SelectionStyleSummary(
    val color: Int? = null,
    val widthPt: Double? = null,
    val lineStyle: LineStyle? = null,
) {
    companion object {
        val EMPTY = SelectionStyleSummary()

        private const val WIDTH_EPSILON = 0.05

        fun of(elements: List<Element>): SelectionStyleSummary {
            if (elements.isEmpty()) return EMPTY
            val colors = elements.mapNotNull(::colorOf)
            val widths = elements.mapNotNull(::widthOf)
            val styles = elements.mapNotNull(::lineStyleOf)
            return SelectionStyleSummary(
                color = commonExact(colors),
                widthPt = commonWidth(widths),
                lineStyle = commonExact(styles),
            )
        }

        private fun <T> commonExact(values: List<T>): T? {
            if (values.isEmpty()) return null
            val first = values.first()
            return if (values.all { it == first }) first else null
        }

        private fun commonWidth(values: List<Double>): Double? {
            if (values.isEmpty()) return null
            val first = values.first()
            return if (values.all { abs(it - first) <= WIDTH_EPSILON }) first else null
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

        private fun widthOf(element: Element): Double? = when (element) {
            is Stroke -> element.points.firstOrNull()?.width
            is CircuitElement -> element.strokeWidth
            is ParametricShapeElement -> element.strokeWidth
            is SplineElement -> element.width
            is TableElement -> element.borderWidth
            else -> null
        }

        private fun lineStyleOf(element: Element): LineStyle? = when (element) {
            is Stroke -> element.lineStyle
            is ParametricShapeElement -> element.lineStyle
            is SplineElement -> element.lineStyle
            else -> null
        }
    }
}
