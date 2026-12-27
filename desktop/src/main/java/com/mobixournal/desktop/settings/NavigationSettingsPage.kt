package com.mobixournal.desktop.settings

import androidx.compose.runtime.Composable
import java.util.Locale
import kotlin.math.roundToInt

/** **Zoom & scrolling** group inside Settings ▸ Shapes & Navigation. */
@Composable
internal fun NavigationSettings(policy: DesktopSettingsState) {
    val nav = policy.navigation
    val isDirty = policy.fitOnOpen != FitOnOpen.DEFAULT ||
        nav.zoomStepWheel != DesktopNavigationStore.DEFAULT_ZOOM_STEP_WHEEL ||
        nav.zoomStepKeyboard != DesktopNavigationStore.DEFAULT_ZOOM_STEP_KEYBOARD ||
        nav.smoothScroll != DesktopNavigationStore.DEFAULT_SMOOTH_SCROLL ||
        nav.scrollStepDp != DesktopNavigationStore.DEFAULT_SCROLL_STEP_DP ||
        nav.scrollFluidity != DesktopNavigationStore.DEFAULT_SCROLL_FLUIDITY
    SettingsGroup(
        title = "Zoom & scrolling",
        onReset = {
            policy.chooseFitOnOpen(FitOnOpen.DEFAULT)
            nav.resetToDefaults()
            policy.noteChange("Zoom and scrolling restored")
        },
        resetEnabled = isDirty,
    ) {
        SettingsChoiceRow(
            label = "Zoom on open",
            note = "Initial framing applied whenever a notebook is opened.",
            options = FitOnOpen.entries,
            selected = policy.fitOnOpen,
            optionLabel = { it.label },
            onSelect = policy::chooseFitOnOpen,
        )
        SettingsFullSliderRow(
            label = "Wheel & dial zoom step",
            note = "Rate per Ctrl+wheel notch or dial detent. Default: 12%.",
            value = nav.zoomStepWheel,
            range = DesktopNavigationStore.ZOOM_WHEEL_MIN..DesktopNavigationStore.ZOOM_WHEEL_MAX,
            step = DesktopNavigationStore.ZOOM_WHEEL_STEP,
            format = { String.format(Locale.ROOT, "%d%%", (it * 100).roundToInt()) },
            onValue = nav::chooseZoomStepWheel,
        )
        SettingsFullSliderRow(
            label = "Keyboard zoom step",
            note = "Step size for Ctrl++ and Ctrl+- shortcuts. Default: 25%.",
            value = nav.zoomStepKeyboard,
            range = DesktopNavigationStore.ZOOM_KEYBOARD_MIN..DesktopNavigationStore.ZOOM_KEYBOARD_MAX,
            step = DesktopNavigationStore.ZOOM_KEYBOARD_STEP,
            format = { String.format(Locale.ROOT, "+%d%%", ((it - 1f) * 100).roundToInt()) },
            onValue = nav::chooseZoomStepKeyboard,
        )
        SettingsCheckRow(
            label = "Smooth scrolling",
            note = "Interpolate wheel and key scroll jumps with gentle damping.",
            checked = nav.smoothScroll,
            onChange = nav::chooseSmoothScroll,
        )
        SettingsFullSliderRow(
            label = "Scroll distance",
            note = "Vertical distance scrolled per mouse wheel notch. Default: 64 dp.",
            value = nav.scrollStepDp,
            range = DesktopNavigationStore.SCROLL_STEP_MIN..DesktopNavigationStore.SCROLL_STEP_MAX,
            step = DesktopNavigationStore.SCROLL_STEP_STEP,
            format = { String.format(Locale.ROOT, "%d dp", it.roundToInt()) },
            onValue = nav::chooseScrollStepDp,
        )
        if (nav.smoothScroll) {
            SettingsFullSliderRow(
                label = "Scroll fluidity",
                note = "Higher values glide further before settling.",
                value = nav.scrollFluidity,
                range = DesktopNavigationStore.FLUIDITY_MIN..DesktopNavigationStore.FLUIDITY_MAX,
                step = DesktopNavigationStore.FLUIDITY_STEP,
                format = { String.format(Locale.ROOT, "%d%%", (it * 100).roundToInt()) },
                onValue = nav::chooseScrollFluidity,
            )
        }
    }
}
