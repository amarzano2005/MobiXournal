package com.mobixournal.desktop.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeStep

/**
 * Persistence helpers for desktop's default page background and quick-size step, stored alongside
 * `page.width`, `page.height`, and `page.unit` in `desktop.properties`.
 */
internal object DesktopPagePrefs {
    const val KEY_STYLE = "page.defaultStyle"
    const val KEY_RULING_MM = "page.defaultRulingMm"
    const val KEY_COLOR = "page.defaultColor"
    const val KEY_STEP_MM = "page.quickSizeStepMm"

    fun readStyle(store: DesktopSettings): String =
        PageSetupSpecs.sanitizeStyle(store.readProp(KEY_STYLE))

    fun readRulingMm(store: DesktopSettings): Double {
        val raw = store.readProp(KEY_RULING_MM)?.toDoubleOrNull()
            ?: return PageSetupSpecs.DEFAULT_RULING_MM
        return PageSetupSpecs.sanitizeRulingMm(raw)
    }

    fun readColor(store: DesktopSettings): Int {
        val raw = store.readProp(KEY_COLOR)?.trim()?.removePrefix("#") ?: return PageSetupSpecs.DEFAULT_COLOR
        val parsed = raw.toLongOrNull(16) ?: return PageSetupSpecs.DEFAULT_COLOR
        return if (raw.length <= 6) (0xFF000000L or parsed).toInt() else parsed.toInt()
    }

    fun readStepMm(store: DesktopSettings): Double {
        val raw = store.readProp(KEY_STEP_MM)?.toDoubleOrNull() ?: return PageSizeStep.DEFAULT_MM
        return if (raw.isFinite() && raw > 0.0) raw else PageSizeStep.DEFAULT_MM
    }

    fun writeBackground(store: DesktopSettings, style: String, rulingMm: Double, colorArgb: Int) {
        store.writeProps(
            KEY_STYLE to PageSetupSpecs.sanitizeStyle(style),
            KEY_RULING_MM to PageSetupSpecs.sanitizeRulingMm(rulingMm).toString(),
            KEY_COLOR to String.format("%08X", colorArgb),
        )
    }

    fun writeStepMm(store: DesktopSettings, stepMm: Double) {
        if (!stepMm.isFinite() || stepMm <= 0.0) return
        store.writeProps(KEY_STEP_MM to stepMm.toString())
    }
}

/** Reactive Compose state for default sheet size, background, and quick-size step. */
class DesktopPageDefaultsState(private val store: DesktopSettings) {
    var widthPt by mutableDoubleStateOf(store.pageWidthPt)
        private set
    var heightPt by mutableDoubleStateOf(store.pageHeightPt)
        private set
    var style by mutableStateOf(DesktopPagePrefs.readStyle(store))
        private set
    var rulingMm by mutableDoubleStateOf(DesktopPagePrefs.readRulingMm(store))
        private set
    var colorArgb by mutableIntStateOf(DesktopPagePrefs.readColor(store))
        private set
    var stepMm by mutableDoubleStateOf(DesktopPagePrefs.readStepMm(store))
        private set

    fun setSize(widthPt: Double, heightPt: Double) {
        if (!(widthPt > 0.0) || !(heightPt > 0.0)) return
        store.setDefaultPageSize(widthPt, heightPt)
        this.widthPt = store.pageWidthPt
        this.heightPt = store.pageHeightPt
    }

    fun setBackground(style: String, rulingMm: Double, colorArgb: Int) {
        DesktopPagePrefs.writeBackground(store, style, rulingMm, colorArgb)
        this.style = DesktopPagePrefs.readStyle(store)
        this.rulingMm = DesktopPagePrefs.readRulingMm(store)
        this.colorArgb = DesktopPagePrefs.readColor(store)
    }

    fun setAll(widthPt: Double, heightPt: Double, style: String, rulingMm: Double, colorArgb: Int) {
        setSize(widthPt, heightPt)
        setBackground(style, rulingMm, colorArgb)
    }

    fun pickStepMm(stepMm: Double) {
        DesktopPagePrefs.writeStepMm(store, stepMm)
        this.stepMm = DesktopPagePrefs.readStepMm(store)
    }

    fun reset() {
        setAll(
            PageSetupSpecs.PRESETS.first().widthPt,
            PageSetupSpecs.PRESETS.first().heightPt,
            PageSetupSpecs.DEFAULT_STYLE,
            PageSetupSpecs.DEFAULT_RULING_MM,
            PageSetupSpecs.DEFAULT_COLOR,
        )
        pickStepMm(PageSizeStep.DEFAULT_MM)
    }

    fun reload() {
        widthPt = store.pageWidthPt
        heightPt = store.pageHeightPt
        style = DesktopPagePrefs.readStyle(store)
        rulingMm = DesktopPagePrefs.readRulingMm(store)
        colorArgb = DesktopPagePrefs.readColor(store)
        stepMm = DesktopPagePrefs.readStepMm(store)
    }
}
