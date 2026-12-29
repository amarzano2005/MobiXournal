package com.mobixournal.desktop.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialConfig
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import java.util.Properties

/**
 * Persisted Wheel & Dial preferences stored under `dial.*` in `desktop.properties`.
 *
 * Kept outside `DesktopSettings.kt` so that legacy file never grows past its ceiling.
 */
internal class DesktopDialStore(
    private val properties: Properties,
    private val save: () -> Unit,
) {
    var defaultMode: DialMode
        get() = DialMode.byName(properties.getProperty(KEY_DEFAULT_MODE))
        set(value) {
            properties.setProperty(KEY_DEFAULT_MODE, value.name)
            save()
        }

    var clickAction: DialClickAction
        get() = DialClickAction.byName(properties.getProperty(KEY_CLICK_ACTION))
        set(value) {
            properties.setProperty(KEY_CLICK_ACTION, value.name)
            save()
        }

    var zoomAnchor: DialZoomAnchor
        get() = DialZoomAnchor.byName(properties.getProperty(KEY_ZOOM_ANCHOR))
        set(value) {
            properties.setProperty(KEY_ZOOM_ANCHOR, value.name)
            save()
        }

    var invertRotation: Boolean
        get() = properties.getProperty(KEY_INVERT_ROTATION)?.toBooleanStrictOrNull() ?: DEFAULT_INVERT_ROTATION
        set(value) {
            properties.setProperty(KEY_INVERT_ROTATION, value.toString())
            save()
        }

    var sensitivity: Float
        get() = properties.getProperty(KEY_SENSITIVITY)?.toFloatOrNull()
            ?.takeIf { it.isFinite() }
            ?.coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)
            ?: DEFAULT_SENSITIVITY
        set(value) {
            val clamped = value.coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)
            properties.setProperty(KEY_SENSITIVITY, clamped.toString())
            save()
        }

    var hapticDetents: Boolean
        get() = properties.getProperty(KEY_HAPTIC_DETENTS)?.toBooleanStrictOrNull() ?: DEFAULT_HAPTIC_DETENTS
        set(value) {
            properties.setProperty(KEY_HAPTIC_DETENTS, value.toString())
            save()
        }

    fun resetBehaviorToDefaults() {
        properties.remove(KEY_CLICK_ACTION)
        properties.remove(KEY_ZOOM_ANCHOR)
        properties.remove(KEY_INVERT_ROTATION)
        properties.remove(KEY_SENSITIVITY)
        properties.remove(KEY_HAPTIC_DETENTS)
        save()
    }

    fun resetToDefaults() {
        properties.remove(KEY_DEFAULT_MODE)
        resetBehaviorToDefaults()
    }

    companion object {
        const val KEY_DEFAULT_MODE = "dial.defaultMode"
        const val KEY_CLICK_ACTION = "dial.clickAction"
        const val KEY_ZOOM_ANCHOR = "dial.zoomAnchor"
        const val KEY_INVERT_ROTATION = "dial.invertRotation"
        const val KEY_SENSITIVITY = "dial.sensitivity"
        const val KEY_HAPTIC_DETENTS = "dial.hapticDetents"

        const val DEFAULT_INVERT_ROTATION = false
        const val DEFAULT_SENSITIVITY = 1.0f
        const val DEFAULT_HAPTIC_DETENTS = true

        const val SENSITIVITY_MIN = 0.5f
        const val SENSITIVITY_MAX = 2.5f
        const val SENSITIVITY_STEP = 0.1f
    }
}

/** Reactive Compose state backing `Settings → Input → Wheel & Dial`. */
internal class DesktopDialState(private val store: DesktopDialStore) {
    constructor(settings: DesktopSettings) : this(DesktopDialStore(settings.properties, settings::save))

    var defaultMode by mutableStateOf(store.defaultMode)
        private set
    var clickAction by mutableStateOf(store.clickAction)
        private set
    var zoomAnchor by mutableStateOf(store.zoomAnchor)
        private set
    var invertRotation by mutableStateOf(store.invertRotation)
        private set
    var sensitivity by mutableStateOf(store.sensitivity)
        private set
    var hapticDetents by mutableStateOf(store.hapticDetents)
        private set

    val isBehaviorDefault: Boolean
        get() = clickAction == DialClickAction.FIT_PAGE &&
            zoomAnchor == DialZoomAnchor.CURSOR &&
            invertRotation == DesktopDialStore.DEFAULT_INVERT_ROTATION &&
            sensitivity == DesktopDialStore.DEFAULT_SENSITIVITY &&
            hapticDetents == DesktopDialStore.DEFAULT_HAPTIC_DETENTS

    val isDefault: Boolean
        get() = defaultMode == DialMode.ZOOM && isBehaviorDefault

    fun asConfig(): DialConfig = DialConfig(
        defaultMode = defaultMode,
        clickAction = clickAction,
        zoomAnchor = zoomAnchor,
        invertRotation = invertRotation,
        sensitivity = sensitivity,
        hapticDetents = hapticDetents,
    )

    fun chooseDefaultMode(value: DialMode) {
        defaultMode = value
        store.defaultMode = value
    }

    fun chooseClickAction(value: DialClickAction) {
        clickAction = value
        store.clickAction = value
    }

    fun chooseZoomAnchor(value: DialZoomAnchor) {
        zoomAnchor = value
        store.zoomAnchor = value
    }

    fun chooseInvertRotation(value: Boolean) {
        invertRotation = value
        store.invertRotation = value
    }

    fun chooseSensitivity(value: Float) {
        val clamped = value.coerceIn(DesktopDialStore.SENSITIVITY_MIN, DesktopDialStore.SENSITIVITY_MAX)
        sensitivity = clamped
        store.sensitivity = clamped
    }

    fun chooseHapticDetents(value: Boolean) {
        hapticDetents = value
        store.hapticDetents = value
    }

    fun resetBehaviorToDefaults() {
        store.resetBehaviorToDefaults()
        reload()
    }

    fun resetToDefaults() {
        store.resetToDefaults()
        reload()
    }

    fun reload() {
        defaultMode = store.defaultMode
        clickAction = store.clickAction
        zoomAnchor = store.zoomAnchor
        invertRotation = store.invertRotation
        sensitivity = store.sensitivity
        hapticDetents = store.hapticDetents
    }
}
