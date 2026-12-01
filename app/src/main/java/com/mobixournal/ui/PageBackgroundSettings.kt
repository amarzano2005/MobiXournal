package com.mobixournal.ui

import android.content.SharedPreferences
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.setDefaultPageBackground
import com.mobixournal.render.setDefaultPageSize
import kotlin.math.roundToInt

internal const val DEFAULT_PAGE_STYLE = "graph"
internal const val DEFAULT_PAGE_RULING_MM = 5.0
internal const val DEFAULT_PAGE_COLOR = 0xFFFFFFFF.toInt()
internal const val DEFAULT_RULED_MARGIN_ARGB = 0xFFE06C75.toInt()

internal val PAGE_RULING_SPACINGS_MM = listOf(2.0, 3.0, 5.0, 7.0, 10.0)
internal val QUICK_RESIZE_STEPS_MM = listOf(25.0, 50.0, 100.0)

/** Curated paper tint option for solid new-page backgrounds. */
internal data class PageTint(
    val id: String,
    val label: String,
    val argb: Int,
    val lineArgb: Int,
)

internal val DEFAULT_PAGE_TINTS = listOf(
    PageTint("white", "White", 0xFFFFFFFF.toInt(), 0xFFB9C6D8.toInt()),
    PageTint("cream", "Cream", 0xFFFAF6EE.toInt(), 0xFFC9BFA8.toInt()),
    PageTint("sepia", "Sepia", 0xFFF2E8D0.toInt(), 0xFFC4B392.toInt()),
    PageTint("slate", "Slate", 0xFF1E242E.toInt(), 0xFF394558.toInt()),
    PageTint("midnight", "Midnight", 0xFF12151C.toInt(), 0xFF2C3444.toInt()),
)

internal fun sanitizeDefaultPageStyle(style: String?): String =
    if (style != null && BACKGROUND_STYLES.any { it.first == style }) style else DEFAULT_PAGE_STYLE

internal fun sanitizeDefaultPageRulingMm(mm: Double): Double =
    if (mm.isFinite()) mm.coerceIn(1.0, 20.0) else DEFAULT_PAGE_RULING_MM

/** Convert stored `.xopp` `r1` points back to mm rounded to 0.1 mm (avoids `4.999...` for 5 mm). */
internal fun rulingMmFromPt(pt: Double): Double =
    sanitizeDefaultPageRulingMm(((pt * 25.4 / 72.0) * 10.0).roundToInt() / 10.0)

/** Format a `.xopp`-compatible `r1=<pt>` ruling config string, or `null` for plain sheets. */
internal fun defaultPageRulingConfig(style: String, rulingMm: Double): String? {
    if (style == "plain") return null
    val pt = sanitizeDefaultPageRulingMm(rulingMm) * 72.0 / 25.4
    return BackgroundRuling.parse(null).withPt(BackgroundRuling.KEY_SPACING, pt).text()
}

internal fun pageTintForColor(argb: Int): PageTint =
    DEFAULT_PAGE_TINTS.firstOrNull { it.argb == argb } ?: DEFAULT_PAGE_TINTS.first()

internal fun formatPageDimensionSummary(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
): String {
    val preset = PAGE_PRESETS.firstOrNull { matchesPageSize(widthPt, heightPt, it.widthPt, it.heightPt) }
    val name = preset?.name ?: "Custom"
    val orientation = if (widthPt <= heightPt) "Portrait" else "Landscape"
    return "$name · $orientation · ${unit.print(widthPt)} × ${unit.print(heightPt)} ${unit.label}"
}

internal fun formatPageBackgroundSummary(
    style: String,
    rulingMm: Double,
    colorArgb: Int,
): String {
    val styleLabel = paperStyleLabel(style) ?: "Graph"
    val tintLabel = DEFAULT_PAGE_TINTS.firstOrNull { it.argb == colorArgb }?.label ?: "Custom tint"
    if (style == "plain") return "$styleLabel · $tintLabel"
    val rounded = (rulingMm * 10.0).roundToInt() / 10.0
    val spacingText = if (rounded == rounded.toLong().toDouble()) {
        "${rounded.toLong()} mm"
    } else {
        "$rounded mm"
    }
    return "$styleLabel · $spacingText · $tintLabel"
}

/** SharedPreferences reader/writer for default page background settings. */
internal object PageBackgroundPrefs {
    const val KEY_STYLE = "default_page_style"
    const val KEY_RULING_MM = "default_page_ruling_mm"
    const val KEY_COLOR = "default_page_color"

    fun readStyle(prefs: SharedPreferences): String =
        sanitizeDefaultPageStyle(prefs.getString(KEY_STYLE, DEFAULT_PAGE_STYLE))

    fun readRulingMm(prefs: SharedPreferences): Double =
        sanitizeDefaultPageRulingMm(prefs.getFloat(KEY_RULING_MM, DEFAULT_PAGE_RULING_MM.toFloat()).toDouble())

    fun readColor(prefs: SharedPreferences): Int =
        prefs.getInt(KEY_COLOR, DEFAULT_PAGE_COLOR)

    fun write(editor: SharedPreferences.Editor, s: AppSettings): SharedPreferences.Editor =
        editor
            .putString(KEY_STYLE, s.defaultPageStyle)
            .putFloat(KEY_RULING_MM, s.defaultPageRulingMm.toFloat())
            .putInt(KEY_COLOR, s.defaultPageColor)
}

internal fun applyDefaultPageConfig(settings: AppSettings) {
    setDefaultPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt)
    setDefaultPageBackground(
        settings.defaultPageStyle,
        settings.defaultPageColor,
        defaultPageRulingConfig(settings.defaultPageStyle, settings.defaultPageRulingMm),
    )
}
