package com.mobixournal.ui

import android.content.SharedPreferences
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.setDefaultPageBackground
import com.mobixournal.render.setDefaultPageSize
import kotlin.math.roundToInt

internal const val DEFAULT_PAGE_STYLE = PageSetupSpecs.DEFAULT_STYLE
internal const val DEFAULT_PAGE_RULING_MM = PageSetupSpecs.DEFAULT_RULING_MM
internal const val DEFAULT_PAGE_COLOR = PageSetupSpecs.DEFAULT_COLOR
internal const val DEFAULT_RULED_MARGIN_ARGB = 0xFFE06C75.toInt()

internal val PAGE_RULING_SPACINGS_MM = PageSetupSpecs.RULING_SPACINGS_MM
internal val QUICK_RESIZE_STEPS_MM = PageSetupSpecs.QUICK_RESIZE_STEPS_MM

/** Curated paper tint option for solid new-page backgrounds. */
internal typealias PageTint = com.mobixournal.render.PageTint

internal val DEFAULT_PAGE_TINTS = PageSetupSpecs.TINTS

internal fun sanitizeDefaultPageStyle(style: String?): String =
    PageSetupSpecs.sanitizeStyle(style)

internal fun sanitizeDefaultPageRulingMm(mm: Double): Double =
    PageSetupSpecs.sanitizeRulingMm(mm)

/** Convert stored `.xopp` `r1` points back to mm rounded to 0.1 mm (avoids `4.999...` for 5 mm). */
internal fun rulingMmFromPt(pt: Double): Double =
    PageSetupSpecs.rulingMmFromPt(pt)

/** Format a `.xopp`-compatible `r1=<pt>` ruling config string, or `null` for plain sheets. */
internal fun defaultPageRulingConfig(style: String, rulingMm: Double): String? =
    PageSetupSpecs.rulingConfig(style, rulingMm)

internal fun pageTintForColor(argb: Int): PageTint =
    PageSetupSpecs.tintForColor(argb)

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
