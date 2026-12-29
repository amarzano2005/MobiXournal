package com.mobixournal.desktop.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import com.mobixournal.desktop.ink.TabletArea
import com.mobixournal.desktop.shell.TARGET_HZ
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.ShapeRecognizer
import com.mobixournal.render.StrokePrecision
import java.util.Locale
import kotlin.math.roundToInt

private data class SearchEntry(
    val section: DesktopSettingSection,
    val title: String,
    val keywords: String,
    val content: @Composable (DesktopSettingsState, DesktopTablet?) -> Unit,
)

private fun entryHaystack(entry: SearchEntry): String =
    "${entry.section.title} ${entry.section.area.title} ${entry.title} ${entry.keywords}".lowercase()

private val SEARCH_ENTRIES: List<SearchEntry> = listOf(
    SearchEntry(DesktopSettingSection.STYLUS, "Pressure sensitivity", "pen width uniform stylus pressure curve preset") { p, _ ->
        SettingsCheckRow("Pressure sensitivity", "Vary line width by pen pressure.", p.pressureEnabled, onChange = p::choosePressureEnabled)
    },
    SearchEntry(DesktopSettingSection.STYLUS, "Minimum pressure", "minimum floor light stroke curve preset") { p, _ ->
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
        SettingsSegmentedRow("Pen stream", "Choose the pen input driver.", PenStream.entries, p.penStream, { if (it == PenStream.AUTOMATIC) "Auto" else it.label }, p::choosePenStream)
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
        SettingsSegmentedRow("Zoom anchor", "Point kept still while zooming.", DialZoomAnchor.entries, p.dial.zoomAnchor, { if (it == DialZoomAnchor.CURSOR) "Cursor" else "Center" }, p.dial::chooseZoomAnchor)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Sensitivity", "wheel dial speed rotation multiplier") { p, _ ->
        SettingsFullSliderRow("Sensitivity", "Rotation speed multiplier across dial tools.", p.dial.sensitivity,
            DesktopDialStore.SENSITIVITY_MIN..DesktopDialStore.SENSITIVITY_MAX, DesktopDialStore.SENSITIVITY_STEP,
            { String.format(Locale.ROOT, "%.1f×", it) }, p.dial::chooseSensitivity)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Invert rotation", "reverse clockwise dial wheel") { p, _ ->
        SettingsCheckRow("Invert rotation", "Reverse clockwise and counter-clockwise direction.", p.dial.invertRotation, onChange = p.dial::chooseInvertRotation)
    },
    SearchEntry(DesktopSettingSection.DIAL, "Haptic detents", "tactile tick notch surface dial") { p, _ ->
        SettingsCheckRow("Haptic detents", "Tactile clicks on stepped tools.", p.dial.hapticDetents, onChange = p.dial::chooseHapticDetents)
    },
    SearchEntry(DesktopSettingSection.PALETTE_RING, "Color palettes", "colour color swatch pen highlighter favourite favorite hex") { _, _ ->
        SettingsReadout("Color palettes", "Open section to reorder or edit swatches")
    },
    SearchEntry(DesktopSettingSection.PALETTE_RING, "Pen-tip ring", "radial hud ring shortcut slots") { p, _ ->
        SettingsReadout("Pen-tip ring", "${p.ring.slots.size} slots configured")
    },
    SearchEntry(DesktopSettingSection.PAGE, "Default paper format & ruling", "page paper a4 a5 letter legal ruling graph ruled dotted plain tint orientation spacing") { p, _ ->
        SettingsReadout("Default sheet", "${p.pageDefaults.style.replaceFirstChar { it.uppercase() }} · ${String.format(Locale.ROOT, "%.1f", p.pageDefaults.rulingMm)} mm")
    },
    SearchEntry(DesktopSettingSection.PAGE, "Measurement unit", "page size unit mm cm in pt") { p, _ ->
        SettingsSegmentedRow("Measurement unit", "Display unit for page sizes.", PageSizeUnit.entries, p.pageSizeUnit, { it.label }, p::pickPageSizeUnit)
    },
    SearchEntry(DesktopSettingSection.PAGE, "Quick-size step", "page resizing increment width height step") { p, _ ->
        SettingsReadout("Quick-size step", "${p.pageDefaults.stepMm.roundToInt()} mm")
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Shape recognition", "snap when hold lift straighten ellipse polygon") { p, _ ->
        SettingsSegmentedRow("Snap when", "Straighten freehand shapes.", ShapeRecognition.entries.toList(), p.figures.recognition, { it.label }, p.figures::chooseRecognition)
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Recognition sensitivity & calibration", "sensitivity calibration strict balanced shape") { p, _ ->
        SettingsFullSliderRow("Recognition sensitivity", "Lower is stricter; 1.0× is balanced.", p.figures.recognitionSensitivity,
            ShapeRecognizer.MIN_SENSITIVITY..ShapeRecognizer.MAX_SENSITIVITY, 0.1f,
            { "${String.format(Locale.ROOT, "%.1f", it)}×" }, p.figures::chooseRecognitionSensitivity,
            enabled = p.figures.recognition != ShapeRecognition.OFF)
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Geometry defaults", "snap grid triangle trapezoid scalene angle proportion aspect lock figures") { p, _ ->
        SettingsCheckRow("Snap to grid", "Align figure endpoints to the page grid.", p.figures.shape.snapToGrid) {
            p.figures.chooseShape(p.figures.shape.copy(snapToGrid = it))
        }
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Zoom on open", "fit page width free automatic zoom step wheel keyboard") { p, _ ->
        SettingsChoiceRow("Zoom on open", "Initial framing when opening a notebook.", FitOnOpen.entries, p.fitOnOpen, { it.label }, p::chooseFitOnOpen)
    },
    SearchEntry(DesktopSettingSection.SHAPES_NAVIGATION, "Smooth scrolling", "wheel scroll glide fluidity distance") { p, _ ->
        SettingsCheckRow("Smooth scrolling", "Smooth out wheel and keyboard scrolling.", p.navigation.smoothScroll, onChange = p.navigation::chooseSmoothScroll)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Theme", "dark light system classic gtk colors") { p, _ ->
        SettingsSegmentedRow("Theme", "Application color scheme.", DesktopThemeMode.entries, p.appearance.theme, { it.label }, p.appearance::chooseTheme)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Toolbar layout", "2-row 1-row classic compact") { p, _ ->
        SettingsSegmentedRow("Toolbar layout", "Classic two-row or compact single-row.", ToolbarLayout.entries, p.toolbarLayout, { it.label }, p::chooseToolbarLayout)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Focus deck & toolbar customization", "focus deck customize bars toolbar items hud dock reorder divider") { p, _ ->
        SettingsCheckRow("Enter full screen automatically", "Switch to full screen in Focus mode.", p.focus.autoFullScreen, onChange = p.focus::chooseAutoFullScreen)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Pages sidebar", "sidebar visibility automatic always never") { p, _ ->
        SettingsSegmentedRow("Pages sidebar", "When the page list appears.", SidebarPolicy.entries, p.sidebarPolicy, { if (it == SidebarPolicy.AUTOMATIC) "Auto" else it.label }, p::chooseSidebarPolicy)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Inspector panel", "properties pane auto never side panel") { p, _ ->
        SettingsSegmentedRow("Inspector panel", "Show properties pane while editing.", InspectorPolicy.entries, p.inspectorPolicy, {
            if (it == InspectorPolicy.AUTOMATIC) "Auto" else "Never"
        }, p::chooseInspectorPolicy)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Full-screen target rate", "hz refresh monitor 60 120 144 fps") { p, _ ->
        SettingsChoiceRow("Full-screen target rate", "Requested refresh rate in full screen.", TARGET_HZ, p.targetHz, { "$it Hz" }, p::chooseTargetHz)
    },
    SearchEntry(DesktopSettingSection.APPEARANCE, "Frame time", "status bar paint ms fps latency diagnostics") { p, _ ->
        SettingsCheckRow("Show frame time in status bar", "Display average paint time per frame.", p.frameTime, onChange = p::chooseFrameTime)
    },
    SearchEntry(DesktopSettingSection.FILES, "Default document format", "mobix xopp format save new") { p, _ ->
        SettingsSegmentedRow("Default format", "Format used for new notebooks.", DesktopNewDocumentFormat.NEW_DOCUMENT_OPTIONS, p.newDocumentFormat, { it.extension }, p::chooseNewDocumentFormat)
    },
    SearchEntry(DesktopSettingSection.FILES, "Embed PDF backgrounds", "embed pdf portable background") { p, _ ->
        SettingsCheckRow("Embed PDF backgrounds", "Store imported PDFs inside saved files.", p.embedPdfBackgrounds, onChange = p::chooseEmbedPdfBackgrounds)
    },
    SearchEntry(DesktopSettingSection.FILES, "Save automatically", "auto save write disk") { p, _ ->
        SettingsCheckRow("Save automatically", "Writes changes after a brief pause.", p.autoSave, onChange = p::pickAutoSave)
    },
    SearchEntry(DesktopSettingSection.FILES, "Export & import settings", "backup export import properties transfer") { p, _ ->
        SettingsRow("Settings backup", "Save or restore desktop preferences.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesktopButton(
                    "Export settings…",
                    { p.pickBackupFile?.invoke(true) { file -> file?.let(p::exportBackup) } },
                    DesktopButtonVariant.Secondary,
                )
                DesktopButton(
                    "Import settings…",
                    { p.pickBackupFile?.invoke(false) { file -> file?.let(p::importBackup) } },
                    DesktopButtonVariant.Secondary,
                )
            }
        }
    },
    SearchEntry(DesktopSettingSection.FILES, "Reset all settings", "reset restore factory defaults") { p, _ ->
        SettingsRow("Reset all settings", "Restore every desktop preference to defaults.") {
            DesktopButton("Reset all settings…", { p.confirmingSettingsReset = true }, DesktopButtonVariant.DestructiveOutline)
        }
    },
    SearchEntry(DesktopSettingSection.AUDIO, "Microphone & output", "mic speaker headphones output device wav record test level") { p, _ ->
        SettingsSelect("Microphone", "Device used for recordings.", listOf("") + p.audio.devices.inputs, p.audio.input, { it.ifEmpty { "System default" } }, p.audio::chooseInput)
    },
    SearchEntry(DesktopSettingSection.AUDIO, "Save separate audio", "external wav copy export folder") { p, _ ->
        SettingsCheckRow("Save separate audio", "Export standalone WAV copies.", p.audio.saveExternally, onChange = p.audio::chooseSaveExternally)
    },
    SearchEntry(DesktopSettingSection.ABOUT, "Check for updates & diagnostics", "about version update latest github license gpl nexopp xournalpp diagnostics copy") { _, _ ->
        SettingsRow("MobiXournal Desktop v$DESKTOP_VERSION", "Check for updates or copy diagnostics.") {
            DesktopButton("Check for updates", { DesktopUpdates.offerOrCheck() }, DesktopButtonVariant.Secondary)
        }
    },
)

/** Which sections have at least one search hit for [query]. */
internal fun matchingSections(policy: DesktopSettingsState, query: String): Set<DesktopSettingSection> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return DesktopSettingSection.ORDERED.toSet()
    val hits = mutableSetOf<DesktopSettingSection>()
    for (entry in SEARCH_ENTRIES) {
        val hay = entryHaystack(entry)
        if (terms.all { it in hay }) hits += entry.section
    }
    if (ShortcutTable.entries.any { ShortcutFamilies.matches(it, query, ShortcutTable.key(policy.shortcutTable, it.id)) }) {
        hits += DesktopSettingSection.SHORTCUTS
    }
    return hits
}

@Composable
private fun OpenSectionLink(onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        DesktopTextAction(
            label = "Open section",
            onClick = onClick,
            tone = DesktopTheme.accent,
            style = DesktopTheme.label,
            minHeight = 22.dp,
            chip = false,
            showUnderline = false,
        )
        Canvas(Modifier.size(11.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_RIGHT, DesktopTheme.accent)
        }
    }
}

/** Live cross-section search results with inline controls and jump links. */
@Composable
internal fun SettingsSearchResults(
    policy: DesktopSettingsState,
    tablet: DesktopTablet?,
) {
    val query = policy.query.trim()
    val terms = remember(query) { query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val matchedEntries = remember(query) {
        SEARCH_ENTRIES.filter { entry ->
            val hay = entryHaystack(entry)
            terms.all { it in hay }
        }
    }
    val allShortcuts = remember(query, policy.shortcuts) {
        ShortcutTable.entries.filter {
            ShortcutFamilies.matches(it, query, ShortcutTable.key(policy.shortcutTable, it.id))
        }
    }
    val matchedShortcuts = remember(allShortcuts) { allShortcuts.take(6) }
    val extraShortcuts = (allShortcuts.size - matchedShortcuts.size).coerceAtLeast(0)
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
            trailing = { OpenSectionLink { policy.search(""); policy.show(section) } },
        ) {
            items.forEach { it.content(policy, tablet) }
        }
    }
    if (matchedShortcuts.isNotEmpty()) {
        SettingsGroup(
            title = "Shortcuts",
            trailing = { OpenSectionLink { policy.search(""); policy.show(DesktopSettingSection.SHORTCUTS) } },
        ) {
            for (entry in matchedShortcuts) {
                val key = ShortcutTable.key(policy.shortcutTable, entry.id)
                SettingsRow(label = entry.label, note = "Shortcut") {
                    if (key.isEmpty()) Text("Unassigned", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    else ShortcutKeyChip(key)
                }
            }
            if (extraShortcuts > 0) {
                SettingsRow(label = "+$extraShortcuts more in Shortcuts", note = "Open Shortcuts to view and edit all matches.") {
                    OpenSectionLink { policy.search(""); policy.show(DesktopSettingSection.SHORTCUTS) }
                }
            }
        }
    }
}
