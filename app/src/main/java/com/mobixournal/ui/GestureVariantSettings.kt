package com.mobixournal.ui

import com.mobixournal.render.BarrelAction
import com.mobixournal.render.EraserMode
import com.mobixournal.render.QuickAction

enum class GestureTrigger { HELD, DOUBLE_CLICK, TWO_FINGERS, THREE_FINGERS }

data class GestureVariants(val wholeStroke: Boolean? = null, val lasso: Boolean? = null) {
    fun remember(action: QuickAction): GestureVariants = when (action) {
        QuickAction.TOGGLE_ERASER_PARTIAL -> copy(wholeStroke = false)
        QuickAction.TOGGLE_ERASER_WHOLE -> copy(wholeStroke = true)
        QuickAction.TOGGLE_SELECT_MARQUEE -> copy(lasso = false)
        QuickAction.TOGGLE_SELECT_LASSO -> copy(lasso = true)
        else -> this
    }

    fun actionFor(family: QuickAction): QuickAction = when (family) {
        QuickAction.TOGGLE_ERASER -> when (wholeStroke) {
            true -> QuickAction.TOGGLE_ERASER_WHOLE
            false -> QuickAction.TOGGLE_ERASER_PARTIAL
            null -> family
        }
        QuickAction.TOGGLE_SELECT -> when (lasso) {
            true -> QuickAction.TOGGLE_SELECT_LASSO
            false -> QuickAction.TOGGLE_SELECT_MARQUEE
            null -> family
        }
        else -> family
    }
}

internal fun QuickAction.gestureFamily(): QuickAction = when (this) {
    QuickAction.TOGGLE_ERASER_PARTIAL, QuickAction.TOGGLE_ERASER_WHOLE -> QuickAction.TOGGLE_ERASER
    QuickAction.TOGGLE_SELECT_MARQUEE, QuickAction.TOGGLE_SELECT_LASSO -> QuickAction.TOGGLE_SELECT
    else -> this
}

internal fun gestureActionOptions(allowRing: Boolean): List<QuickAction> =
    QuickAction.entries.filter { it.gestureFamily() == it && (allowRing || it != QuickAction.HUD) }

internal fun AppSettings.quickGestureAction(trigger: GestureTrigger): QuickAction = when (trigger) {
    GestureTrigger.DOUBLE_CLICK -> barrelDoubleAction
    GestureTrigger.TWO_FINGERS -> twoFingerTapAction
    GestureTrigger.THREE_FINGERS -> threeFingerTapAction
    GestureTrigger.HELD -> error("Held gestures use BarrelAction")
}

internal fun AppSettings.chooseQuickGesture(
    trigger: GestureTrigger,
    action: QuickAction,
): AppSettings {
    val variants = gestureVariants[trigger].orEmpty()
        .remember(quickGestureAction(trigger)).remember(action)
    val next = variants.actionFor(action)
    val updated = copy(gestureVariants = gestureVariants + (trigger to variants))
    return when (trigger) {
        GestureTrigger.DOUBLE_CLICK -> updated.copy(barrelDoubleAction = next)
        GestureTrigger.TWO_FINGERS -> updated.copy(twoFingerTapAction = next)
        GestureTrigger.THREE_FINGERS -> updated.copy(threeFingerTapAction = next)
        GestureTrigger.HELD -> error("Held gestures use BarrelAction")
    }
}

internal fun AppSettings.chooseHeldGesture(action: BarrelAction): AppSettings {
    val trigger = GestureTrigger.HELD
    val previous = gestureVariants[trigger].orEmpty()
    val lasso = when (barrelAction) {
        BarrelAction.SELECT_LASSO -> true
        BarrelAction.SELECT -> false
        else -> previous.lasso ?: false
    }
    val next = if (action == BarrelAction.SELECT && lasso) BarrelAction.SELECT_LASSO else action
    return copy(barrelAction = next, gestureVariants = gestureVariants + (trigger to previous.copy(lasso = lasso)))
}

internal fun AppSettings.chooseHeldSelection(lasso: Boolean): AppSettings = copy(
    barrelAction = if (lasso) BarrelAction.SELECT_LASSO else BarrelAction.SELECT,
    gestureVariants = gestureVariants + (GestureTrigger.HELD to GestureVariants(lasso = lasso)),
)

internal fun AppSettings.gestureAlternate(action: QuickAction): Boolean = when (action) {
    QuickAction.TOGGLE_ERASER -> toggleEraserMode == EraserMode.WHOLE_STROKE
    QuickAction.TOGGLE_SELECT -> toggleSelectionTool == EditorTool.LASSO_SELECT
    QuickAction.TOGGLE_ERASER_WHOLE, QuickAction.TOGGLE_SELECT_LASSO -> true
    else -> false
}

internal fun gestureVariant(family: QuickAction, alternate: Boolean): QuickAction = when (family) {
    QuickAction.TOGGLE_ERASER -> if (alternate) QuickAction.TOGGLE_ERASER_WHOLE else QuickAction.TOGGLE_ERASER_PARTIAL
    QuickAction.TOGGLE_SELECT -> if (alternate) QuickAction.TOGGLE_SELECT_LASSO else QuickAction.TOGGLE_SELECT_MARQUEE
    else -> family
}

private fun GestureVariants?.orEmpty() = this ?: GestureVariants()

internal const val GESTURE_VARIANTS_KEY = "gesture_variants"

internal fun encodeGestureVariants(variants: Map<GestureTrigger, GestureVariants>): String =
    GestureTrigger.entries.mapNotNull { trigger ->
        variants[trigger]?.takeUnless { it == GestureVariants() }?.let {
            "${trigger.name}:${it.wholeStroke ?: ""}:${it.lasso ?: ""}"
        }
    }.joinToString(",")

internal fun decodeGestureVariants(raw: String): Map<GestureTrigger, GestureVariants> =
    raw.split(',').mapNotNull { item ->
        val fields = item.split(':')
        if (fields.size != 3) return@mapNotNull null
        val trigger = GestureTrigger.entries.firstOrNull { it.name == fields[0] } ?: return@mapNotNull null
        trigger to GestureVariants(fields[1].toBooleanStrictOrNull(), fields[2].toBooleanStrictOrNull())
    }.toMap()
