package com.mobixournal.desktop.settings

import com.mobixournal.design.BuildVersions
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.audio.DesktopAudioStore
import com.mobixournal.desktop.audio.DesktopMicMonitor
import com.mobixournal.desktop.glyphs.DesktopSettingsGlyph
import com.mobixournal.desktop.glyphs.appIcon
import com.mobixournal.desktop.glyphs.xournalppIcon
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.FrameMeter
import com.mobixournal.desktop.shell.TARGET_HZ
import com.mobixournal.desktop.shell.displayRefreshHz
import com.mobixournal.desktop.shell.frameLabel
import com.mobixournal.desktop.shell.refreshLabel
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.FiguresSettings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import java.io.File

/** Three desktop-native Preferences areas in visible navigation order. */
enum class DesktopSettingArea(val title: String) {
    INPUT("Input"),
    WORKSPACE("Workspace"),
    SYSTEM("System"),
}

/**
 * The ten desktop-native **Preferences** sections.
 *
 * Enum entries keep 4-space indentation with the display title on the next line so
 * `DocClaimsTest` can verify `docs/desktop-settings.md` directly against this list.
 */
enum class DesktopSettingSection(
    val title: String,
    val summary: String,
    val keywords: String,
    internal val glyph: DesktopSettingsGlyph,
) {
    STYLUS(
        "Stylus & Tablet",
        "Pressure curve, presets, pen driver stream, and mapped surface.",
        "input stylus pen tablet wintab windows ink pressure stream driver sensitivity multiplier " +
            "minimum curve active area preset presets name save profile hover precision",
        DesktopSettingsGlyph.STYLUS,
    ),
    DIAL(
        "Wheel & Dial",
        "Windows radial menu tools, launch default, button action, and feel.",
        "wheel dial knob rotary haptic radial menu invert anchor sensitivity click pages zoom",
        DesktopSettingsGlyph.DIAL,
    ),
    PALETTE_RING(
        "Palette & Ring",
        "Pen and highlighter color swatches plus the pen-tip radial ring.",
        "palette ring radial hud pen-tip colour color swatch favourites favorites add remove delete " +
            "redefine restore reset width thickness line style shortcut summon key",
        DesktopSettingsGlyph.RING,
    ),
    PAGE(
        "Page & Paper",
        "Default format, orientation, ruling pattern, tint, and spacing.",
        "page paper format a4 a5 letter legal ruling graph ruled dotted plain tint orientation " +
            "spacing quick size unit mm cm in pt",
        DesktopSettingsGlyph.PAGE,
    ),
    SHAPES_NAVIGATION(
        "Shapes & Navigation",
        "Shape recognition, geometry defaults, zoom steps, and scrolling.",
        "shapes figures geometry triangle trapezoid scalene angle recognition snap grid proportion " +
            "lock momentum panning navigation zoom fit scrolling smooth scroll distance wheel notch",
        DesktopSettingsGlyph.FIGURES,
    ),
    APPEARANCE(
        "Appearance & Layout",
        "Theme, toolbar layout, side panels, refresh rate, and frame time.",
        "workspace appearance theme dark light system classic gtk full screen status bar frame time " +
            "painting refresh display hz toolbar layout 2-row 1-row sidebar inspector panel",
        DesktopSettingsGlyph.APPEARANCE,
    ),
    SHORTCUTS(
        "Shortcuts",
        "View, remap, reset, or clear keyboard bindings.",
        "shortcuts workspace keys keyboard binding remap conflict reset clear eraser selection",
        DesktopSettingsGlyph.SHORTCUTS,
    ),
    FILES(
        "Files & Backup",
        "Default document format, auto-save, backup export, and global reset.",
        "files documents format mobix xopp new embed pdf auto save destination backup restore " +
            "settings export import reset factory defaults",
        DesktopSettingsGlyph.DOCUMENTS,
    ),
    AUDIO(
        "Audio",
        "Input and output devices, live mic test, and external audio export.",
        "audio microphone mic test input output device speaker headphones level meter record " +
            "playback wav export folder separate",
        DesktopSettingsGlyph.AUDIO,
    ),
    ABOUT(
        "About",
        "Version, updates, diagnostics, feedback links, and license.",
        "about version build formats licence license independent unofficial credits update latest " +
            "github diagnostics",
        DesktopSettingsGlyph.ABOUT,
    ),
    ;

    val area: DesktopSettingArea
        get() = when (this) {
            STYLUS, DIAL, PALETTE_RING -> DesktopSettingArea.INPUT
            PAGE, SHAPES_NAVIGATION, APPEARANCE, SHORTCUTS -> DesktopSettingArea.WORKSPACE
            FILES, AUDIO, ABOUT -> DesktopSettingArea.SYSTEM
        }

    fun matches(needle: String): Boolean {
        if (needle.isBlank()) return true
        val haystack = "$title $summary $keywords ${area.title}".lowercase()
        return needle.trim().lowercase().split(Regex("\\s+")).all { term ->
            term in haystack || (this == SHORTCUTS && ShortcutTable.entries.any { ShortcutFamilies.matches(it, term) })
        }
    }

    companion object {
        val ORDERED: List<DesktopSettingSection> = listOf(
            STYLUS, DIAL, PALETTE_RING,
            PAGE, SHAPES_NAVIGATION, APPEARANCE, SHORTCUTS,
            FILES, AUDIO, ABOUT,
        )

        val DEFAULT: DesktopSettingSection = STYLUS

        fun search(query: String): List<DesktopSettingSection> = ORDERED.filter { it.matches(query) }
    }
}

@Composable
internal fun DesktopSettingPage(
    policy: DesktopSettingsState,
    palette: PaletteActions,
    highlighterPalette: PaletteActions = PaletteActions(palette = { PenPalette.HIGHLIGHTER_COLORS }),
    section: DesktopSettingSection?,
    tablet: DesktopTablet? = null,
) {
    if (section == null) {
        Text(
            "No settings found. Try pressure, dial, theme, paper, or audio.",
            color = DesktopTheme.inkSecondary,
            style = DesktopTheme.body,
        )
        return
    }
    when (section) {
        DesktopSettingSection.STYLUS -> StylusSettingsPage(policy, tablet)
        DesktopSettingSection.DIAL -> WheelDialSettings(policy, tablet)
        DesktopSettingSection.PALETTE_RING -> {
            ColorsSettings(palette, highlighterPalette)
            RingSettings(policy)
        }
        DesktopSettingSection.PAGE -> DefaultSheetSettingsStudio(policy)
        DesktopSettingSection.SHAPES_NAVIGATION -> {
            FiguresSettings(policy)
            NavigationSettings(policy)
        }
        DesktopSettingSection.APPEARANCE -> AppearanceLayoutSettings(policy)
        DesktopSettingSection.SHORTCUTS -> ShortcutsSettings(policy)
        DesktopSettingSection.FILES -> {
            FilesSettings(policy)
            BackupSettings(policy)
        }
        DesktopSettingSection.AUDIO -> AudioSettings(policy)
        DesktopSettingSection.ABOUT -> AboutSettings()
    }
}

/** **Appearance & Layout**: theme cards, toolbar layout cards, sidebar/inspector policies, display rate. */
@Composable
private fun AppearanceLayoutSettings(policy: DesktopSettingsState) {
    AppearanceThemeGroup(policy)
    AppearanceToolbarGroup(policy)
    AppearanceDisplayGroup(policy)
}

@Composable
private fun AppearanceThemeGroup(policy: DesktopSettingsState) {
    SettingsGroup(
        title = "Theme",
        onReset = {
            policy.appearance.chooseTheme(DesktopThemeMode.SYSTEM)
            policy.noteChange("Theme restored to default")
        },
        resetEnabled = policy.appearance.theme != DesktopThemeMode.SYSTEM,
    ) {
        Box(Modifier.padding(vertical = 8.dp)) {
            SettingsAdaptiveGrid(itemCount = DesktopThemeMode.entries.size, columns = 3, spacing = 10.dp) { idx ->
                val mode = DesktopThemeMode.entries[idx]
                val selected = policy.appearance.theme == mode
                SettingsSchematicTile(
                    selected = selected,
                    onClick = {
                        policy.appearance.chooseTheme(mode)
                        policy.noteChange("Theme set to ${mode.label}")
                    },
                ) {
                    ThemePreviewBar(mode)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (mode) {
                            DesktopThemeMode.DARK -> "Classic Dark"
                            DesktopThemeMode.LIGHT -> "Classic Light"
                            DesktopThemeMode.SYSTEM -> "System"
                        },
                        color = if (selected) DesktopTheme.accent else DesktopTheme.ink,
                        style = DesktopTheme.heading,
                    )
                    Text(
                        when (mode) {
                            DesktopThemeMode.DARK -> "Low glare"
                            DesktopThemeMode.LIGHT -> "Crisp daylight"
                            DesktopThemeMode.SYSTEM -> "Match Windows"
                        },
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.label,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppearanceToolbarGroup(policy: DesktopSettingsState) {
    val layoutDirty = policy.toolbarLayout != ToolbarLayout.DEFAULT ||
        policy.sidebarPolicy != SidebarPolicy.DEFAULT ||
        policy.inspectorPolicy != InspectorPolicy.DEFAULT
    SettingsGroup(
        title = "Toolbar & panels",
        onReset = {
            policy.chooseToolbarLayout(ToolbarLayout.DEFAULT)
            policy.chooseSidebarPolicy(SidebarPolicy.DEFAULT)
            policy.chooseInspectorPolicy(InspectorPolicy.DEFAULT)
            policy.noteChange("Toolbar and panels restored to defaults")
        },
        resetEnabled = layoutDirty,
    ) {
        Box(Modifier.padding(vertical = 8.dp)) {
            SettingsAdaptiveGrid(itemCount = ToolbarLayout.entries.size, columns = 2, spacing = 10.dp) { idx ->
                val layout = ToolbarLayout.entries[idx]
                val selected = policy.toolbarLayout == layout
                SettingsSchematicTile(
                    selected = selected,
                    onClick = {
                        policy.chooseToolbarLayout(layout)
                        policy.noteChange("Toolbar layout set to ${layout.label}")
                    },
                    modifier = Modifier.height(108.dp),
                ) {
                    ToolbarLayoutPreview(layout == ToolbarLayout.TWO_ROW)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (layout == ToolbarLayout.TWO_ROW) "2-row Classic" else "1-row Compact",
                        color = if (selected) DesktopTheme.accent else DesktopTheme.ink,
                        style = DesktopTheme.heading,
                    )
                    Text(
                        if (layout == ToolbarLayout.TWO_ROW) {
                            "File actions above, drafting tools below."
                        } else {
                            "Essential tools merged into one bar."
                        },
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.label,
                        maxLines = 2,
                    )
                }
            }
        }
        SettingsSegmentedRow(
            label = "Pages sidebar",
            note = "Show automatically when a notebook has more than one page.",
            options = SidebarPolicy.entries,
            selected = policy.sidebarPolicy,
            optionLabel = { if (it == SidebarPolicy.AUTOMATIC) "Auto" else it.label },
            onSelect = {
                policy.chooseSidebarPolicy(it)
                policy.noteChange("Pages sidebar set to ${it.label}")
            },
        )
        SettingsSegmentedRow(
            label = "Inspector panel",
            note = "Open the right-hand properties pane when editing plots, tables, or shapes.",
            options = InspectorPolicy.entries,
            selected = policy.inspectorPolicy,
            optionLabel = { if (it == InspectorPolicy.AUTOMATIC) "Auto" else "Never" },
            onSelect = {
                policy.chooseInspectorPolicy(it)
                policy.noteChange("Inspector panel updated")
            },
        )
    }
}

@Composable
private fun AppearanceDisplayGroup(policy: DesktopSettingsState) {
    SettingsGroup(
        title = "Display & diagnostics",
        onReset = {
            policy.chooseFrameTime(false)
            policy.noteChange("Display diagnostics restored")
        },
        resetEnabled = policy.frameTime,
    ) {
        SettingsCheckRow(
            label = "Focus mode",
            note = "Hide menu bar, toolbar, tabs, sidebar, and status bar (Ctrl+Shift+F or Esc to exit).",
            checked = policy.focusMode,
            onChange = {
                policy.chooseFocusMode(it)
                policy.noteChange(if (it) "Focus mode enabled" else "Focus mode disabled")
            },
        )
        SettingsChoiceRow(
            label = "Full-screen target rate",
            note = "Requested refresh rate in full screen (F11). Current display: ${refreshLabel(displayRefreshHz())}.",
            options = TARGET_HZ,
            selected = policy.targetHz,
            optionLabel = { "$it Hz" },
            onSelect = {
                policy.chooseTargetHz(it)
                policy.noteChange("Full-screen target rate set to $it Hz")
            },
        )
        SettingsCheckRow(
            label = "Show frame time in status bar",
            note = "Display average render time per frame beside pen stream and refresh rate.",
            checked = policy.frameTime,
            onChange = policy::chooseFrameTime,
        )
        frameLabel(FrameMeter.averageMs, policy.frameTime)?.let { SettingsReadout("Current paint time", it) }
    }
}

@Composable
private fun ThemePreviewBar(mode: DesktopThemeMode) {
    val darkDesk = DesktopTheme.tokenColour(com.mobixournal.design.DesignTokens.DESKTOP_DESK_DARK_RGB)
    val darkBar = DesktopTheme.tokenColour(com.mobixournal.design.DesignTokens.DESKTOP_BAND_ALT_DARK_RGB)
    val lightDesk = DesktopTheme.tokenColour(com.mobixournal.design.DesignTokens.DESKTOP_BAND_LIGHT_RGB)
    val lightBar = DesktopTheme.tokenColour(com.mobixournal.design.DesignTokens.DESKTOP_BAND_ALT_LIGHT_RGB)
    val bg = when (mode) {
        DesktopThemeMode.DARK -> darkDesk
        DesktopThemeMode.LIGHT -> lightDesk
        DesktopThemeMode.SYSTEM -> lightDesk
    }
    val topBar = when (mode) {
        DesktopThemeMode.DARK -> darkBar
        DesktopThemeMode.LIGHT -> lightBar
        DesktopThemeMode.SYSTEM -> lightBar
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(DesktopTheme.controlShape)
            .background(bg)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape),
    ) {
        Box(Modifier.fillMaxWidth().height(10.dp).background(topBar))
        if (mode == DesktopThemeMode.SYSTEM) {
            Box(Modifier.fillMaxWidth(0.5f).height(42.dp).background(darkDesk))
            Box(Modifier.fillMaxWidth(0.5f).height(10.dp).background(darkBar))
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.66f)
                .height(24.dp)
                .background(DesktopTheme.previewPaper)
                .border(1.dp, DesktopTheme.borderSubtle),
        )
    }
}

@Composable
private fun ToolbarLayoutPreview(twoRow: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (twoRow) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(DesktopTheme.control, DesktopTheme.controlShape))
            Box(
                Modifier
                    .fillMaxWidth(0.84f)
                    .height(8.dp)
                    .background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape),
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape),
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(DesktopTheme.previewPaper))
    }
}

/** **Files**: default document container, auto-save, PDF embedding, and default location. */
@Composable
private fun FilesSettings(policy: DesktopSettingsState) {
    val mobixPainter = remember { appIcon() }
    val xoppPainter = remember { xournalppIcon() }
    val formats = DesktopNewDocumentFormat.NEW_DOCUMENT_OPTIONS
    val defaultDir = remember { File(System.getProperty("user.home"), "Documents${File.separator}MobiXournal").path }
    SettingsGroup(
        title = "New documents",
        summary = "Used for new notebooks. Opened files keep their format until Save As.",
        onReset = {
            policy.chooseNewDocumentFormat(DesktopNewDocumentFormat.DEFAULT)
            policy.chooseEmbedPdfBackgrounds(true)
            policy.pickAutoSave(false)
            policy.noteChange("New document defaults restored")
        },
        resetEnabled = policy.newDocumentFormat != DesktopNewDocumentFormat.DEFAULT || !policy.embedPdfBackgrounds || policy.autoSave,
    ) {
        Box(Modifier.padding(vertical = 8.dp)) {
            SettingsAdaptiveGrid(itemCount = formats.size, columns = 2, spacing = 10.dp) { idx ->
                val format = formats[idx]
                val selected = policy.newDocumentFormat == format
                val cardTitle = if (format == DesktopNewDocumentFormat.MOBIX) ".mobix" else ".xopp"
                val cardDescription = if (format == DesktopNewDocumentFormat.MOBIX) {
                    "Native format preserving live plots, tables, shapes, and audio."
                } else {
                    "Standard Xournal++ format for universal cross-app compatibility."
                }
                val iconPainter = if (format == DesktopNewDocumentFormat.MOBIX) mobixPainter else xoppPainter
                SettingsSchematicTile(
                    selected = selected,
                    onClick = {
                        policy.chooseNewDocumentFormat(format)
                        policy.noteChange("Default format set to $cardTitle")
                    },
                    modifier = Modifier.height(84.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (iconPainter != null) {
                            Image(
                                painter = iconPainter,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp).clip(DesktopTheme.controlShape),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(cardTitle, color = if (selected) DesktopTheme.accent else DesktopTheme.ink, style = DesktopTheme.subtitle)
                        if (format == DesktopNewDocumentFormat.MOBIX) {
                            Spacer(Modifier.width(8.dp))
                            Text("Recommended", color = DesktopTheme.accent, style = DesktopTheme.eyebrow)
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(cardDescription, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                }
            }
        }
        SettingsCheckRow(
            label = "Embed PDF backgrounds",
            note = "Store imported PDFs inside saved files so notebooks stay portable.",
            checked = policy.embedPdfBackgrounds,
            onChange = policy::chooseEmbedPdfBackgrounds,
        )
        SettingsCheckRow(
            label = "Save automatically",
            note = "Writes changes after a brief pause for notebooks that already have a file on disk.",
            checked = policy.autoSave,
            onChange = policy::pickAutoSave,
        )
        SettingsReadout("Default location", defaultDir)
    }
}

/** Dedicated **Audio** page with devices, live mic level test, and conditional external export. */
@Composable
private fun AudioSettings(policy: DesktopSettingsState) {
    LaunchedEffect(policy) { policy.audio.refresh() }
    val audio = policy.audio
    val monitor = remember { DesktopMicMonitor() }
    DisposableEffect(Unit) {
        onDispose { monitor.stop() }
    }
    SettingsGroup(
        title = "Devices",
        onReset = {
            audio.chooseInput("")
            audio.chooseOutput("")
            policy.noteChange("Audio devices reset to system default")
        },
        resetEnabled = audio.input.isNotEmpty() || audio.output.isNotEmpty(),
    ) {
        SettingsSelect(
            label = "Microphone",
            note = deviceNote(audio.input, audio.inputFellBackFrom, "Previously selected microphone is unavailable; using system default."),
            options = listOf("") + audio.devices.inputs,
            picked = audio.input,
            optionLabel = ::deviceLabel,
            onPick = {
                if (monitor.active) monitor.stop()
                audio.chooseInput(it)
            },
        )
        SettingsSelect(
            label = "Output",
            note = deviceNote(audio.output, audio.outputFellBackFrom, "Previously selected output is unavailable; using system default."),
            options = listOf("") + audio.devices.outputs,
            picked = audio.output,
            optionLabel = ::deviceLabel,
            onPick = audio::chooseOutput,
        )
    }
    SettingsGroup("Recording & test") {
        val activeLevel = when {
            DesktopAudioSession.recording -> DesktopAudioSession.level
            monitor.active -> monitor.level
            else -> 0f
        }
        SettingsRow(
            label = "Input level",
            note = when {
                monitor.error != null -> monitor.error
                DesktopAudioSession.recording -> "Monitoring active notebook recording."
                monitor.active -> "Monitoring live microphone preview."
                else -> "Test your microphone before recording inside a notebook."
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillLevelMeter(activeLevel)
                DesktopButton(
                    label = if (monitor.active) "Stop test" else "Test mic",
                    variant = if (monitor.active) DesktopButtonVariant.Primary else DesktopButtonVariant.Secondary,
                    enabled = !DesktopAudioSession.recording,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = {
                        if (monitor.active) monitor.stop()
                        else monitor.start(audio.input)
                    },
                )
            }
        }
        SettingsReadout("Recording format", "44.1 kHz · mono · 16-bit WAV")
        SettingsReadout("Recordings folder", DesktopAudioStore.defaultFolder().absolutePath)
    }
    AudioExportGroup(policy, audio)
}

@Composable
private fun AudioExportGroup(policy: DesktopSettingsState, audio: com.mobixournal.desktop.audio.DesktopAudioSettings) {
    SettingsGroup(
        title = "External export",
        onReset = {
            audio.chooseSaveExternally(false)
            policy.noteChange("External audio export disabled")
        },
        resetEnabled = audio.saveExternally,
    ) {
        SettingsCheckRow(
            label = "Save separate audio",
            note = "Export standalone WAV copies outside the notebook store after each take.",
            checked = audio.saveExternally,
            onChange = audio::chooseSaveExternally,
        )
        if (audio.saveExternally) {
            SettingsRow(
                label = "Export folder",
                note = audio.exportFolder.ifBlank { "Choose a destination folder for standalone WAV copies." },
            ) {
                DesktopButton(
                    label = if (audio.exportFolder.isBlank()) "Choose folder…" else "Change folder…",
                    variant = DesktopButtonVariant.Secondary,
                    enabled = audio.pickAudioFolder != null,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = { audio.pickAudioFolder?.invoke() },
                )
            }
        }
    }
}

private fun deviceLabel(name: String): String = name.ifEmpty { "System default" }

private fun deviceNote(picked: String, fellBackFrom: String?, missing: String): String = when {
    fellBackFrom != null -> missing
    picked.isEmpty() -> "System default device."
    else -> "Active device for recordings and playback."
}

@Composable
private fun PillLevelMeter(level: Float) {
    Box(
        Modifier
            .width(128.dp)
            .height(8.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape),
    ) {
        Box(
            Modifier
                .width((128f * level.coerceIn(0f, 1f)).dp)
                .height(8.dp)
                .background(if (level > 0.85f) DesktopTheme.danger else DesktopTheme.accent),
        )
    }
}

internal const val DESKTOP_VERSION = BuildVersions.DESKTOP
