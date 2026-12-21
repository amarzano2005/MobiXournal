package com.mobixournal.render

import kotlin.math.abs
import kotlin.math.roundToInt

/** A common paper size in points (portrait orientation). */
data class PagePreset(val name: String, val widthPt: Double, val heightPt: Double)

/** Curated paper tint option for solid page backgrounds. */
data class PageTint(
    val id: String,
    val label: String,
    val argb: Int,
    val lineArgb: Int,
)

/**
 * Shared page format, paper ruling, spacing, and tint definitions used by both Android and Desktop
 * shells so presets and defaults cannot drift.
 */
object PageSetupSpecs {
    const val DEFAULT_STYLE = "graph"
    const val DEFAULT_RULING_MM = 5.0
    const val DEFAULT_COLOR = 0xFFFFFFFF.toInt()
    const val MM_PT = 72.0 / 25.4

    val PRESETS: List<PagePreset> = listOf(
        PagePreset("A4", 595.276, 841.89),
        PagePreset("A5", 419.528, 595.276),
        PagePreset("Letter", 612.0, 792.0),
        PagePreset("Legal", 612.0, 1008.0),
    )

    val STYLES: List<Pair<String, String>> = listOf(
        "plain" to "Plain",
        "lined" to "Lined",
        "ruled" to "Ruled",
        "graph" to "Graph",
        "dotted" to "Dotted",
        "isograph" to "Isometric",
    )

    val RULING_SPACINGS_MM: List<Double> = listOf(1.0, 2.0, 3.0, 5.0, 7.0, 10.0)

    val QUICK_RESIZE_STEPS_MM: List<Double> = listOf(25.0, 50.0, 100.0)

    val TINTS: List<PageTint> = listOf(
        PageTint("white", "White", 0xFFFFFFFF.toInt(), 0xFFB9C6D8.toInt()),
        PageTint("cream", "Cream", 0xFFFAF6EE.toInt(), 0xFFC9BFA8.toInt()),
        PageTint("sepia", "Sepia", 0xFFF2E8D0.toInt(), 0xFFC4B392.toInt()),
        PageTint("slate", "Slate", 0xFF1E242E.toInt(), 0xFF394558.toInt()),
        PageTint("midnight", "Midnight", 0xFF12151C.toInt(), 0xFF2C3444.toInt()),
    )

    fun matchesSize(w1: Double, h1: Double, w2: Double, h2: Double): Boolean =
        (abs(w1 - w2) <= 1.0 && abs(h1 - h2) <= 1.0) ||
            (abs(w1 - h2) <= 1.0 && abs(h1 - w2) <= 1.0)

    fun presetFor(widthPt: Double, heightPt: Double): PagePreset? =
        PRESETS.firstOrNull { matchesSize(widthPt, heightPt, it.widthPt, it.heightPt) }

    fun styleLabel(style: String): String? =
        STYLES.firstOrNull { it.first == style }?.second

    fun sanitizeStyle(style: String?): String =
        if (style != null && STYLES.any { it.first == style }) style else DEFAULT_STYLE

    fun sanitizeRulingMm(mm: Double): Double =
        if (mm.isFinite()) mm.coerceIn(1.0, 20.0) else DEFAULT_RULING_MM

    fun rulingMmFromPt(pt: Double): Double =
        sanitizeRulingMm(((pt * 25.4 / 72.0) * 10.0).roundToInt() / 10.0)

    fun rulingConfig(style: String, rulingMm: Double, existingConfig: String? = null): String? {
        if (style == "plain") return null
        val pt = sanitizeRulingMm(rulingMm) * MM_PT
        return BackgroundRuling.parse(existingConfig).withPt(BackgroundRuling.KEY_SPACING, pt).text()
    }

    fun contrastingLineArgb(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val luminance = (r * 299 + g * 587 + b * 114) / 1000
        return if (luminance < 128) 0xFF394558.toInt() else 0xFFB0BECE.toInt()
    }

    fun tintForColor(argb: Int): PageTint {
        val opaque = argb or 0xFF000000.toInt()
        return TINTS.firstOrNull { it.argb == opaque }
            ?: PageTint("custom", "Custom", opaque, contrastingLineArgb(opaque))
    }
}
