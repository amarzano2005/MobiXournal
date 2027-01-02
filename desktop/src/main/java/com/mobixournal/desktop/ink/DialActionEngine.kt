package com.mobixournal.desktop.ink

import kotlin.math.abs
import kotlin.math.exp

/** Runtime configuration passed to [DialActionEngine] from `Settings → Input → Wheel & Dial`. */
internal data class DialConfig(
    val defaultMode: DialMode = DialMode.ZOOM,
    val clickAction: DialClickAction = DialClickAction.FIT_PAGE,
    val zoomAnchor: DialZoomAnchor = DialZoomAnchor.CURSOR,
    val invertRotation: Boolean = false,
    val sensitivity: Float = 1.0f,
    val hapticDetents: Boolean = true,
)

/** Transient pill reading displayed by `DialHudOverlay` only while a dial gesture is active. */
internal data class DialHudReading(
    val title: String,
    val detail: String? = null,
    val widthDotPt: Float? = null,
    val revision: Long = 0L,
)

/** Shell operations executed by [DialActionEngine], kept behind an interface for JVM tests. */
internal interface DialHost {
    fun zoomBy(factor: Float, anchorDp: Pair<Float, Float>?): String?
    fun scrollBy(dyDp: Float): String?
    fun stepWidth(direction: Int): Triple<Float, String, String>?
    fun cycleWidthPreset(): Triple<Float, String, String>?
    fun undoRedo(redo: Boolean): Boolean
    fun stepPage(delta: Int): String?
    fun cycleTool(direction: Int): String?
    fun fitPage()
    fun toggleEraser(): String?
}

/**
 * Unified command engine for both Windows `RadialController` (degrees + button click) and
 * Raw Input tablet wheels (fractional notches).
 *
 * - Continuous modes (`ZOOM`, `SCROLL`) apply degree deltas immediately with zero 10° stair-stepping.
 * - Discrete modes (`PEN_SIZE`, `UNDO_REDO`, `TOOL_CYCLE`, `PAGE_NAV`) accumulate against each
 *   mode's `resolutionDeg` detent and rate-limit Undo/Redo so fast spins cannot wipe dozens of strokes.
 */
internal class DialActionEngine(
    private val clockNanos: () -> Long = System::nanoTime,
    initialMode: DialMode = DialMode.ZOOM,
) {
    var activeMode: DialMode = initialMode
        private set

    private var detentRemainder = 0.0
    private var lastUndoNanos = 0L
    private var hudRevision = 0L

    fun selectMode(mode: DialMode): DialHudReading {
        activeMode = mode
        detentRemainder = 0.0
        return reading("Dial: ${mode.label}")
    }

    fun syncDefaultMode(mode: DialMode) {
        if (activeMode != mode) {
            activeMode = mode
            detentRemainder = 0.0
        }
    }

    fun reset() {
        detentRemainder = 0.0
    }

    fun onRawWheelNotches(
        rawNotches: Float,
        config: DialConfig,
        anchorDp: Pair<Float, Float>?,
        zoomStepWheel: Float,
        scrollStepDp: Float,
        host: DialHost,
    ): DialHudReading? {
        if (rawNotches == 0f || !rawNotches.isFinite()) return null
        return onRadialDegrees(
            rawDegrees = rawNotches.toDouble() * DEGREES_PER_NOTCH,
            config = config,
            anchorDp = anchorDp,
            zoomStepWheel = zoomStepWheel,
            scrollStepDp = scrollStepDp,
            host = host,
        )
    }

    fun onRadialDegrees(
        rawDegrees: Double,
        config: DialConfig,
        anchorDp: Pair<Float, Float>?,
        zoomStepWheel: Float,
        scrollStepDp: Float,
        host: DialHost,
    ): DialHudReading? {
        if (rawDegrees == 0.0 || !rawDegrees.isFinite()) return null
        val signed = if (config.invertRotation) -rawDegrees else rawDegrees
        val effectiveDeg = signed * config.sensitivity.coerceIn(0.5f, 2.5f)
        return when (activeMode) {
            DialMode.ZOOM -> applyZoom(effectiveDeg, config, anchorDp, zoomStepWheel, host)
            DialMode.SCROLL -> applyScroll(effectiveDeg, scrollStepDp, host)
            DialMode.PEN_SIZE -> applyDiscrete(effectiveDeg, DialMode.PEN_SIZE.resolutionDeg) { dir ->
                val result = host.stepWidth(dir) ?: return@applyDiscrete null
                reading(result.third, result.second, widthDotPt = result.first)
            }
            DialMode.UNDO_REDO -> applyUndoRedo(effectiveDeg, host)
            DialMode.PAGE_NAV -> applyDiscrete(effectiveDeg, DialMode.PAGE_NAV.resolutionDeg) { dir ->
                val label = host.stepPage(dir) ?: return@applyDiscrete null
                reading(label)
            }
            DialMode.TOOL_CYCLE -> applyDiscrete(effectiveDeg, DialMode.TOOL_CYCLE.resolutionDeg) { dir ->
                val label = host.cycleTool(dir) ?: return@applyDiscrete null
                reading("Tool", label)
            }
        }
    }

    fun onClick(config: DialConfig, host: DialHost): DialHudReading? {
        detentRemainder = 0.0
        return when (config.clickAction) {
            DialClickAction.FIT_PAGE -> {
                host.fitPage()
                reading("Fit page")
            }
            DialClickAction.CYCLE_MODE -> {
                val modes = DialMode.RADIAL_MENU_MODES
                val nextIndex = (modes.indexOf(activeMode) + 1) % modes.size
                selectMode(modes[nextIndex])
            }
            DialClickAction.TOGGLE_ERASER -> {
                val label = host.toggleEraser() ?: return null
                reading("Tool", label)
            }
            DialClickAction.UNDO -> {
                val ok = host.undoRedo(redo = false)
                if (ok) reading("Undo") else reading("Nothing to undo")
            }
        }
    }

    private fun applyZoom(
        effectiveDeg: Double,
        config: DialConfig,
        anchorDp: Pair<Float, Float>?,
        zoomStepWheel: Float,
        host: DialHost,
    ): DialHudReading? {
        val notches = effectiveDeg / DEGREES_PER_NOTCH
        val factor = exp(notches * zoomStepWheel).toFloat().coerceIn(0.5f, 2f)
        val anchor = if (config.zoomAnchor == DialZoomAnchor.CURSOR) anchorDp else null
        val label = host.zoomBy(factor, anchor) ?: return null
        return reading("Zoom", label)
    }

    private fun applyScroll(
        effectiveDeg: Double,
        scrollStepDp: Float,
        host: DialHost,
    ): DialHudReading? {
        val dyDp = (-effectiveDeg / DEGREES_PER_NOTCH * scrollStepDp).toFloat()
        host.scrollBy(dyDp) ?: return null
        return reading("Scroll")
    }

    private fun applyUndoRedo(effectiveDeg: Double, host: DialHost): DialHudReading? {
        val steps = consumeDetents(effectiveDeg, DialMode.UNDO_REDO.resolutionDeg)
        if (steps == 0) return null
        val now = clockNanos()
        if (lastUndoNanos != 0L && now - lastUndoNanos < MIN_UNDO_INTERVAL_NANOS) {
            return null
        }
        lastUndoNanos = now
        val redo = steps > 0
        val ok = host.undoRedo(redo)
        return when {
            ok && redo -> reading("Redo")
            ok -> reading("Undo")
            redo -> reading("Nothing to redo")
            else -> reading("Nothing to undo")
        }
    }

    private fun applyDiscrete(
        effectiveDeg: Double,
        detentDeg: Double,
        step: (direction: Int) -> DialHudReading?,
    ): DialHudReading? {
        val steps = consumeDetents(effectiveDeg, detentDeg)
        if (steps == 0) return null
        val direction = if (steps > 0) 1 else -1
        val capped = abs(steps).coerceAtMost(MAX_STEPS_PER_BURST)
        var last: DialHudReading? = null
        repeat(capped) {
            step(direction)?.let { last = it }
        }
        return last
    }

    private fun consumeDetents(degrees: Double, detentDeg: Double): Int {
        if (degrees == 0.0) return 0
        if (degrees * detentRemainder < 0.0) detentRemainder = 0.0
        detentRemainder += degrees
        val steps = (detentRemainder / detentDeg).toInt()
        detentRemainder -= steps * detentDeg
        return steps
    }

    private fun reading(title: String, detail: String? = null, widthDotPt: Float? = null): DialHudReading =
        DialHudReading(title = title, detail = detail, widthDotPt = widthDotPt, revision = ++hudRevision)

    companion object {
        const val DEGREES_PER_NOTCH = 10.0
        const val MIN_UNDO_INTERVAL_NANOS = 70_000_000L
        private const val MAX_STEPS_PER_BURST = 4
    }
}
