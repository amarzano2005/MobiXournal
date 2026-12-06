package com.mobixournal.desktop.settings

import androidx.compose.runtime.Composable
import java.util.Locale
import kotlin.math.roundToInt

/** **Navigation**: document open fit, page sidebar, zoom stepping and smooth scrolling. */
@Composable
internal fun NavigationSettings(policy: DesktopSettingsState) {
    val nav = policy.navigation
    SettingsGroup("Opening a document") {
        SettingsSegmentedRow(
            label = "Zoom",
            note = "Initial zoom fit. Fit width fills the window; Automatic adapts to portrait or landscape.",
            options = FitOnOpen.entries,
            selected = policy.fitOnOpen,
            optionLabel = { it.label },
            onSelect = policy::chooseFitOnOpen,
        )
    }
    SettingsGroup("Page list") {
        SettingsSegmentedRow(
            label = "Sidebar visibility",
            note = "Automatic displays sidebar when the document has multiple pages.",
            options = SidebarPolicy.entries,
            selected = policy.sidebarPolicy,
            optionLabel = { it.label },
            onSelect = policy::chooseSidebarPolicy,
        )
    }
    SettingsGroup("Zoom steps & scrolling") {
        SettingsFullSliderRow(
            label = "Wheel & dial rate",
            note = "Rate per mouse wheel notch (Ctrl + wheel) or dial notch. Default: 12%.",
            value = nav.zoomStepWheel,
            range = DesktopNavigationStore.ZOOM_WHEEL_MIN..DesktopNavigationStore.ZOOM_WHEEL_MAX,
            step = DesktopNavigationStore.ZOOM_WHEEL_STEP,
            format = { String.format(Locale.ROOT, "%d%%", (it * 100).roundToInt()) },
            onValue = nav::chooseZoomStepWheel,
        )
        SettingsFullSliderRow(
            label = "Keyboard shortcut step",
            note = "Step size for Ctrl + and Ctrl - shortcuts. Default: 25%.",
            value = nav.zoomStepKeyboard,
            range = DesktopNavigationStore.ZOOM_KEYBOARD_MIN..DesktopNavigationStore.ZOOM_KEYBOARD_MAX,
            step = DesktopNavigationStore.ZOOM_KEYBOARD_STEP,
            format = { String.format(Locale.ROOT, "+%d%%", ((it - 1f) * 100).roundToInt()) },
            onValue = nav::chooseZoomStepKeyboard,
        )
        SettingsRow(
            label = "Smooth scrolling",
            note = "Glide smoothly between wheel notches and after a hand pan, instead of stopping dead.",
            checked = nav.smoothScroll,
            onClick = { nav.chooseSmoothScroll(!nav.smoothScroll) },
        ) {
            SettingsSwitch(nav.smoothScroll)
        }
        SettingsFullSliderRow(
            label = "Scroll distance",
            note = "Distance scrolled per mouse notch, per dp of a hand pan, and per dp of the pen. Default: 64 dp.",
            value = nav.scrollStepDp,
            range = DesktopNavigationStore.SCROLL_STEP_MIN..DesktopNavigationStore.SCROLL_STEP_MAX,
            step = DesktopNavigationStore.SCROLL_STEP_STEP,
            format = { String.format(Locale.ROOT, "%d dp", it.roundToInt()) },
            onValue = nav::chooseScrollStepDp,
        )
        if (nav.smoothScroll) {
            SettingsFullSliderRow(
                label = "Scroll fluidity",
                note = "Deceleration response of the glide after a notch or a pan: crisp at lower values, soft glide at higher.",
                value = nav.scrollFluidity,
                range = DesktopNavigationStore.FLUIDITY_MIN..DesktopNavigationStore.FLUIDITY_MAX,
                step = DesktopNavigationStore.FLUIDITY_STEP,
                format = { String.format(Locale.ROOT, "%d%%", (it * 100).roundToInt()) },
                onValue = nav::chooseScrollFluidity,
            )
        }

        SettingsResetFooter(
            enabled = nav.zoomStepWheel != DesktopNavigationStore.DEFAULT_ZOOM_STEP_WHEEL ||
                nav.zoomStepKeyboard != DesktopNavigationStore.DEFAULT_ZOOM_STEP_KEYBOARD ||
                nav.smoothScroll != DesktopNavigationStore.DEFAULT_SMOOTH_SCROLL ||
                nav.scrollStepDp != DesktopNavigationStore.DEFAULT_SCROLL_STEP_DP ||
                nav.scrollFluidity != DesktopNavigationStore.DEFAULT_SCROLL_FLUIDITY,
            onReset = nav::resetToDefaults,
        )
    }
}
