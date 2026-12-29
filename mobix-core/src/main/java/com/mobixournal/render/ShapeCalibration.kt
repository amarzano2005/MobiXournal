package com.mobixournal.render

import kotlin.math.max
import kotlin.math.tanh

/**
 * Local integer counters for one [FigureKind]: accepted snaps versus rejections (`"Keep ink"` or
 * immediate 2-step undo). Zero network or cloud state.
 */
data class ClassCalibrationCount(
    val accepted: Int = 0,
    val rejected: Int = 0,
) {
    val isZero: Boolean get() = accepted == 0 && rejected == 0
}

/**
 * Optional, deterministic local per-class shape recognition calibration.
 *
 * Rejections smoothly damp that class's tolerance multiplier toward [MIN_MULTIPLIER] (`0.75×`) so
 * repeated false positives (for example a large handwritten `C` snapping to an `ARC`) become rarer
 * without dulling lines, circles, or rectangles. Accepted snaps gently nudge a damped class back
 * toward `1.0×`. Resetting restores every class immediately to [EMPTY] (`1.0×`).
 */
data class ShapeCalibration(
    val counts: Map<FigureKind, ClassCalibrationCount> = emptyMap(),
) {
    fun multiplierFor(kind: FigureKind): Float {
        val c = counts[kind] ?: return 1.0f
        if (c.rejected <= 0) return 1.0f
        val effectivePressure = max(0.0, c.rejected * REJECT_WEIGHT - c.accepted * ACCEPT_WEIGHT)
        val raw = 1.0 - DAMPING_SPAN * tanh(effectivePressure)
        return raw.toFloat().coerceIn(MIN_MULTIPLIER, MAX_MULTIPLIER)
    }

    fun record(kind: FigureKind, accepted: Boolean): ShapeCalibration {
        val prev = counts[kind] ?: ClassCalibrationCount()
        val next = if (accepted) {
            prev.copy(accepted = prev.accepted + 1)
        } else {
            prev.copy(rejected = prev.rejected + 1)
        }
        return ShapeCalibration(counts + (kind to next))
    }

    fun reset(): ShapeCalibration = EMPTY

    fun isDefault(): Boolean = counts.values.all { it.isZero }

    /** Number of shape classes with at least one recorded rejection (damped from `1.0×`). */
    fun adaptedClassCount(): Int = counts.values.count { it.rejected > 0 }

    /** Compact deterministic serialization (`"ARC:2,4;LINE:5,0"`). */
    fun encode(): String = counts.entries
        .filter { !it.value.isZero }
        .sortedBy { it.key.name }
        .joinToString(";") { (kind, c) -> "${kind.name}:${c.accepted},${c.rejected}" }

    companion object {
        const val MIN_MULTIPLIER = 0.75f
        const val MAX_MULTIPLIER = 1.25f
        private const val REJECT_WEIGHT = 0.22
        private const val ACCEPT_WEIGHT = 0.06
        private const val DAMPING_SPAN = 0.25

        val EMPTY = ShapeCalibration(emptyMap())

        fun decode(raw: String?): ShapeCalibration {
            if (raw.isNullOrBlank()) return EMPTY
            val map = LinkedHashMap<FigureKind, ClassCalibrationCount>()
            for (entry in raw.split(';')) {
                val sep = entry.indexOf(':')
                if (sep <= 0) continue
                val kindName = entry.substring(0, sep).trim()
                val kind = FigureKind.entries.firstOrNull { it.name == kindName } ?: continue
                val parts = entry.substring(sep + 1).split(',')
                if (parts.size != 2) continue
                val accepted = parts[0].trim().toIntOrNull()?.coerceAtLeast(0) ?: continue
                val rejected = parts[1].trim().toIntOrNull()?.coerceAtLeast(0) ?: continue
                if (accepted == 0 && rejected == 0) continue
                map[kind] = ClassCalibrationCount(accepted, rejected)
            }
            return if (map.isEmpty()) EMPTY else ShapeCalibration(map)
        }
    }
}
