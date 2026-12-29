package com.mobixournal.design

import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.TableElement

/** Canonical living element families shared across both shells and guard tests. */
enum class LivingElementFamily {
    TABLE,
    PLOT,
    SHAPE,
    CIRCUIT,
    MATH,
    SPLINE,
}

/** Declarative metadata describing how a living element integrates with inspectors and studios. */
data class LivingElementDescriptor(
    val family: LivingElementFamily,
    val title: String,
    val hasDirectGrips: Boolean,
    val supportsExpandedStudio: Boolean,
    val colorSlotNames: List<String>,
)

/** Single authoritative registry of every `Element.isLivingEntity` subtype. */
object LivingElementRegistry {

    private val TABLE = LivingElementDescriptor(
        family = LivingElementFamily.TABLE,
        title = "Table",
        hasDirectGrips = true,
        supportsExpandedStudio = true,
        colorSlotNames = listOf("borderColor", "cellFillColor"),
    )
    private val PLOT = LivingElementDescriptor(
        family = LivingElementFamily.PLOT,
        title = "Plot",
        hasDirectGrips = false,
        supportsExpandedStudio = true,
        colorSlotNames = listOf("curveColor", "axisColor"),
    )
    private val SHAPE = LivingElementDescriptor(
        family = LivingElementFamily.SHAPE,
        title = "Shape",
        hasDirectGrips = true,
        supportsExpandedStudio = false,
        colorSlotNames = listOf("strokeColor", "fillColor"),
    )
    private val CIRCUIT = LivingElementDescriptor(
        family = LivingElementFamily.CIRCUIT,
        title = "Circuit",
        hasDirectGrips = false,
        supportsExpandedStudio = false,
        colorSlotNames = listOf("strokeColor"),
    )
    private val MATH = LivingElementDescriptor(
        family = LivingElementFamily.MATH,
        title = "Formula",
        hasDirectGrips = false,
        supportsExpandedStudio = true,
        colorSlotNames = listOf("color"),
    )
    private val SPLINE = LivingElementDescriptor(
        family = LivingElementFamily.SPLINE,
        title = "Spline",
        hasDirectGrips = true,
        supportsExpandedStudio = false,
        colorSlotNames = listOf("color"),
    )

    private val ALL: List<LivingElementDescriptor> = listOf(TABLE, PLOT, SHAPE, CIRCUIT, MATH, SPLINE)

    /** Returns the descriptor for [element], or `null` for non-living elements. */
    fun of(element: Element): LivingElementDescriptor? = when (element) {
        is TableElement -> TABLE
        is PlotElement -> PLOT
        is ParametricShapeElement -> SHAPE
        is CircuitElement -> CIRCUIT
        is MathBlockElement -> MATH
        is SplineElement -> SPLINE
        else -> null
    }

    /** Returns every registered living element descriptor in canonical order. */
    fun all(): List<LivingElementDescriptor> = ALL
}
