package com.mobixournal.desktop.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.ink.DesktopPenPreset
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import com.mobixournal.desktop.ink.TabletArea
import com.mobixournal.desktop.shell.TARGET_HZ
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.StrokePrecision
import com.mobixournal.settings.SharedSettings
import java.util.Locale
import kotlin.math.roundToInt

/** Count how many desktop settings currently differ from factory defaults. */
internal fun customizedCount(policy: DesktopSettingsState): Int {
    val factoryPreset = DesktopPenPreset.factoryDefault()
    val nav = policy.navigation
    val dial = policy.dial
    val shape = policy.figures.shape
    val defaultRecog = when {
        !SharedSettings.bool("figure.recognizeShapes") -> ShapeRecognition.OFF
        SharedSettings.bool("figure.recognizeOnHold") -> ShapeRecognition.ON_HOLD
        else -> ShapeRecognition.ON_LIFT
    }
    var count = 0
    if (!policy.pressureEnabled) count++
    if (policy.minimumPressure != factoryPreset.minimumPressure) count++
    if (policy.pressureMultiplier != factoryPreset.pressureMultiplier) count++
    if (policy.penStream != PenStream.DEFAULT) count++
    if (policy.strokePrecision != StrokePrecision.DEFAULT) count++
    if (policy.activeArea != TabletArea.FULL) count++
    if (dial.defaultMode != DialMode.ZOOM) count++
    if (dial.clickAction != DialClickAction.FIT_PAGE) count++
    if (dial.zoomAnchor != DialZoomAnchor.CURSOR) count++
    if (dial.invertRotation) count++
    if (dial.sensitivity != DesktopDialStore.DEFAULT_SENSITIVITY) count++
    if (!dial.hapticDetents) count++
    if (policy.figures.recognition != defaultRecog) count++
    if (shape.snapToGrid) count++
    if (!policy.figures.defaultAspectLock) count++
    if (policy.fitOnOpen != FitOnOpen.DEFAULT) count++
    if (nav.zoomStepWheel != DesktopNavigationStore.DEFAULT_ZOOM_STEP_WHEEL) count++
    if (nav.zoomStepKeyboard != DesktopNavigationStore.DEFAULT_ZOOM_STEP_KEYBOARD) count++
    if (nav.smoothScroll != DesktopNavigationStore.DEFAULT_SMOOTH_SCROLL) count++
    if (nav.scrollStepDp != DesktopNavigationStore.DEFAULT_SCROLL_STEP_DP) count++
    if (nav.scrollFluidity != DesktopNavigationStore.DEFAULT_SCROLL_FLUIDITY) count++
    if (policy.appearance.theme != DesktopThemeMode.SYSTEM) count++
    if (policy.toolbarLayout != ToolbarLayout.DEFAULT) count++
    if (policy.sidebarPolicy != SidebarPolicy.DEFAULT) count++
    if (policy.inspectorPolicy != InspectorPolicy.DEFAULT) count++
    if (policy.frameTime) count++
    if (policy.newDocumentFormat != DesktopNewDocumentFormat.DEFAULT) count++
    if (!policy.embedPdfBackgrounds) count++
    if (policy.autoSave) count++
    if (policy.audio.input.isNotEmpty()) count++
    if (policy.audio.output.isNotEmpty()) count++
    if (policy.audio.saveExternally) count++
    count += policy.shortcuts.size
    return count
}

private data class SearchEntry(
    val section: DesktopSettingSection,
    val title: String,
    val keywords: String,
    val content: @Composable (DesktopSettingsState, DesktopTablet?) -> Unit,
)

private val SEARCH_ENTRIES: List<SearchEntry> = listOf(
    SearchEntry(DesktopSettingSection.STYLUS, "Pressure sensitivity", "pen width uniform stylus pressure") { p, _ ->
        SettingsCheckRow("Pressure sensitivity", "Vary line width by pen pressure.", p.pressureEnabled, onChange = p::choosePressureEnabled)
    },
    SearchEntry(DesktopSettingSection.STYLUS, "Minimum pressure", "floor light stroke curve preset") { p, _ ->
        SettingsFullSliderRow("Minimum pressure", "Thinnest stroke under light contact.", p.minimumPressure,
            PressureCurve.MINIMUM_PRESSURE_MIN..PressureCurve.MINIMUM_PRESSURE_MAX, 0.01f,
            { String.format(Locale.ROOT, "%.2f×", it) }, p::chooseMinimumPressure, snapToStep = false, enabled = p.pressureEnabled)
    },
    SearchEntry(DesktopSettingSection.STYLUS, "Pressure multiplier", "gain sensitivity curve preset") { p, _ ->
        SettingsFullSliderRow("Pressure multiplier", "Scales pressure before changing width.", p.pressureMultiplier,
            PressureCurve.MULTIPLIER_MIN..PressureCurve.MULTIPLIER_MAX, 0.01f,
            { String.format(Locale.ROOT, "%.2f×", it) }, p::choosePressureMultiplier, snapToStep = false, enabled = p.pressureEnabled)
    },
    SearchEntry(DesktopSettingSection.STYLUS, "Pen stream", "wintab windows ink driver tablet packet") { p, _ ->
        SettingsSegmentedRow("Pen stream", "Choose the pen input driver.", PenStream.entries, p.penStream, { it.label }, p::choosePenStream)
    },
    SearchEntry(DesktopSettingSection.STYLUS, "Stroke precision", "smoothing detail economy balanced high maximum") { p, _ ->
        SettingsChoiceRow("Stroke precision", "How much detail freehand strokes keep.", StrokePrecision.entries, p.strokePrecision, { it.label }, p::chooseStrokePrecision)
    },
    SearchEntry(DesktopSettingSection.STYLUS, "Mapped surface", "active area tablet crop aspect ratio width height") { p, _ ->
        SettingsSegmentedRow("Mapped surface", "Full surface or centered portion.", TabletArea.entries, p.activeArea, { it.label }, p::chooseActiveArea)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Default mode (on launch)", "wheel dial radial zoom scroll undo pages tools") { p, _ ->
        SettingsChoiceRow("Default mode (on launch)", "Tool selected on app start.", DialMode.entries, p.dial.defaultMode, { it.label }, p.dial::chooseDefaultMode)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Button click", "wheel dial press cycle fit page undo eraser") { p, _ ->
        SettingsChoiceRow("Button click", "Action for a short press.", DialClickAction.entries, p.dial.clickAction, { it.label }, p.dial::chooseClickAction)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Zoom anchor", "cursor center wheel dial") { p, _ ->
        SettingsSegmentedRow("Zoom anchor", "Point kept still while zooming.", DialZoomAnchor.entries, p.dial.zoomAnchor, { it.label }, p.dial::chooseZoomAnchor)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Invert rotation", "reverse clockwise dial wheel") { p, _ ->
        SettingsCheckRow("Invert rotation", "Reverse clockwise and counter-clockwise direction.", p.dial.invertRotation, onChange = p.dial::chooseInvertRotation)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Haptic detents", "tactile tick notch surface dial") { p, _ ->
        SettingsCheckRow("Haptic detents", "Tactile clicks on stepped tools.", p.dial.hapticDetents, onChange = p.dial::chooseHapticDetents)
    },
    SearchEntry(DesktopSettingSection.PALETTE_RING, "Color palettes", "colour swatch pen highlighter favourite hex") { p, _ ->
        SettingsReadout("Color palettes", "Pen & highlighter swatches (click Open section to edit)")
    },
    SearchEntry(DesktopSettingSection.PALETTE_RING, "Pen-tip ring", "radial hud ring shortcut slots") { p, _ ->
        SettingsReadout("Pen-tip ring", "${p.ring.slots.size} slots configured")
    },
    SearchEntry(DesktopSettingSection.PAGE, "Default sheet & paper", "a4 a5 letter legal ruling graph ruled dotted plain tint orientation mm cm in pt") { p, _ ->
        SettingsSegmentedRow("Measurement unit", "Display unit for page sizes.", com.mobixournal.render.PageSizeUnit.entries, p.pageSizeUnit, { it.label }, p::pickPageSizeUnit)
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Shape recognition", "snap when hold lift straighten ellipse polygon") { p, _ ->
        SettingsSegmentedRow("Snap when", "Straighten freehand shapes.", ShapeRecognition.entries.toList(), p.figures.recognition, { it.label }, p.figures::chooseRecognition)
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Snap to grid", "figures triangle trapezoid scalene angle align") { p, _ ->
        SettingsCheckRow("Snap to grid", "Align figure endpoints to the page grid.", p.figures.shape.snapToGrid) {
            p.figures.chooseShape(p.figures.shape.copy(snapToGrid = it))
        }
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Zoom on open", "fit page width free automatic") { p, _ ->
        SettingsChoiceRow("Zoom on open", "Initial framing when opening a notebook.", FitOnOpen.entries, p.fitOnOpen, { it.label }, p::chooseFitOnOpen)
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Smooth scrolling", "wheel scroll glide fluidity distance") { p, _ ->
        SettingsCheckRow("Smooth scrolling", "Glide smoothly between scroll notches.", p.navigation.smoothScroll, onChange = p.navigation::chooseSmoothScroll)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Theme", "dark light system classic gtk colors") { p, _ ->
        SettingsSegmentedRow("Theme", "Application color scheme.", DesktopThemeMode.entries, p.appearance.theme, { it.label }, p.appearance::chooseTheme)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Toolbar layout", "2-row 1-row classic compact") { p, _ ->
        SettingsSegmentedRow("Toolbar layout", "Classic two-row or compact single-row.", ToolbarLayout.entries, p.toolbarLayout, { it.label }, p::chooseToolbarLayout)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Pages sidebar", "sidebar visibility automatic always never") { p, _ ->
        SettingsSegmentedRow("Pages sidebar", "When the page list appears.", SidebarPolicy.entries, p.sidebarPolicy, { it.label }, p::chooseSidebarPolicy)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Inspector panel", "properties pane auto never side panel") { p, _ ->
        SettingsSegmentedRow("Inspector panel", "Show properties pane while editing.", InspectorPolicy.entries, p.inspectorPolicy, {
            if (it == InspectorPolicy.AUTOMATIC) "Auto" else "Never"
        }, p::chooseInspectorPolicy)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Full-screen target rate", "hz refresh monitor 60 120 144 fps") { p, _ ->
        SettingsChoiceRow("Full-screen target rate", "Requested refresh rate in full screen.", TARGET_HZ, p.targetHz, { "$it Hz" }, p::chooseTargetHz)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Frame time", "status bar paint ms fps latency") { p, _ ->
        SettingsCheckRow("Show frame time in status bar", "Display average paint time per frame.", p.frameTime, onChange = p::chooseFrameTime)
    },
    SearchEntry(DesktopSettingSection.FILES, "Default document format", "mobix xopp container save") { p, _ ->
        SettingsSegmentedRow("Default format", "Container used for new notebooks.", DesktopNewDocumentFormat.NEW_DOCUMENT_OPTIONS, p.newDocumentFormat, { it.extension }, p::chooseNewDocumentFormat)
    },
    SearchEntry(DesktopSettingSection.FILES, "Save automatically", "auto save write disk") { p, _ ->
        SettingsCheckRow("Save automatically", "Writes changes after a brief pause.", p.autoSave, onChange = p::pickAutoSave)
    },
    SearchEntry(DesktopSettingSection.FILES, "Backup & global reset", "export import properties restore factory defaults") { p, _ ->
        SettingsRow("Reset all settings", "Restore every desktop preference to defaults.") {
            DesktopButton("Reset all settings…", { p.confirmingSettingsReset = true }, DesktopButtonVariant.DestructiveOutline)
        }
    },
    SearchEntry(DesktopSettingSection.AUDIO, "Microphone & output", "mic speaker wav record test level export folder") { p, _ ->
        SettingsSelect("Microphone", "Device used for recordings.", listOf("") + p.audio.devices.inputs, p.audio.input, { it.ifEmpty { "System default" } }, p.audio::chooseInput)
    },
    SearchEntry(DesktopSettingSection.AUDIO, "Save separate audio", "external wav copy export folder") { p, _ ->
        SettingsCheckRow("Save separate audio", "Export standalone WAV copies.", p.audio.saveExternally, onChange = p.audio::chooseSaveExternally)
    },
    SearchEntry(DesktopSettingSection.ABOUT, "Version & updates", "about github license gpl nexopp xournalpp diagnostics") { _, _ ->
        SettingsReadout("MobiXournal Desktop", "v$DESKTOP_VERSION · GNU GPL v2 or later")
    },
)

/** Which sections have at least one search hit for [query]. */
internal fun matchingSections(policy: DesktopSettingsState, query: String): Set<DesktopSettingSection> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return DesktopSettingSection.ORDERED.toSet()
    val hits = mutableSetOf<DesktopSettingSection>()
    for (entry in SEARCH_ENTRIES) {
        val hay = "${entry.section.title} ${entry.title} ${entry.keywords}".lowercase()
        if (terms.all { it in hay }) hits += entry.section
    }
    if (ShortcutTable.entries.any { ShortcutFamilies.matches(it, query, ShortcutTable.key(policy.shortcutTable, it.id)) }) {
        hits += DesktopSettingSection.SHORTCUTS
    }
    return hits
}

/** Live cross-section search results with inline controls and jump links. */
@Composable
internal fun SettingsSearchResults(
    policy: DesktopSettingsState,
    palette: PaletteActions,
    highlighterPalette: PaletteActions,
    tablet: DesktopTablet?,
) {
    val query = policy.query.trim()
    val terms = remember(query) { query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val matchedEntries = remember(query) {
        SEARCH_ENTRIES.filter { entry ->
            val hay = "${entry.section.title} ${entry.section.area.title} ${entry.title} ${entry.keywords}".lowercase()
            terms.all { it in hay }
        }
    }
    val matchedShortcuts = remember(query, policy.shortcuts) {
        ShortcutTable.entries.filter {
            ShortcutFamilies.matches(it, query, ShortcutTable.key(policy.shortcutTable, it.id))
        }.take(6)
    }
    if (matchedEntries.isEmpty() && matchedShortcuts.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("No settings match “$query”", color = DesktopTheme.ink, style = DesktopTheme.heading)
            Text("Try pressure, dial, theme, inspector, paper, or audio.", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            Spacer(Modifier.height(4.dp))
            DesktopButton("Clear search", { policy.search("") }, DesktopButtonVariant.Secondary)
        }
        return
    }
    val grouped = matchedEntries.groupBy { it.section }
    for (section in DesktopSettingSection.ORDERED) {
        val items = grouped[section] ?: continue
        SettingsGroup(
            title = section.title,
            trailing = {
                DesktopTextAction(
                    label = "Open section →",
                    onClick = { policy.search(""); policy.show(section) },
                    tone = DesktopTheme.accent,
                    style = DesktopTheme.label,
                    minHeight = 22.dp,
                    chip = false,
                    showUnderline = false,
                )
            },
        ) {
            items.forEach { it.content(policy, tablet) }
        }
    }
    if (matchedShortcuts.isNotEmpty()) {
        SettingsGroup(
            title = "Shortcuts",
            trailing = {
                DesktopTextAction(
                    label = "Open section →",
                    onClick = { policy.search(""); policy.show(DesktopSettingSection.SHORTCUTS) },
                    tone = DesktopTheme.accent,
                    style = DesktopTheme.label,
                    minHeight = 22.dp,
                    chip = false,
                    showUnderline = false,
                )
            },
        ) {
            for (entry in matchedShortcuts) {
                val key = ShortcutTable.key(policy.shortcutTable, entry.id)
                SettingsRow(label = entry.label, note = "Shortcut") {
                    if (key.isEmpty()) Text("Unassigned", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    else ShortcutKeyChip(key)
                }
            }
        }
    }
}
