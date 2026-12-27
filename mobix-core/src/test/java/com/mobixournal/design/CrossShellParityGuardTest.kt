package com.mobixournal.design

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prevents silent settings and capability drift between Android (`app/`) and Desktop (`desktop/`).
 *
 * - Every `SettingsSection` added to one shell must exist in the other or be explicitly declared in
 *   [declaredPlatformOnlySections].
 * - Every `EditorTool` / `DesktopTool` added to one shell must be mapped in [sharedToolEquivalents] or
 *   declared in [declaredPlatformOnlyTools] / [legacyUnmappedTools].
 */
class CrossShellParityGuardTest {

    private val root = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }

    private val declaredPlatformOnlySections = setOf(
        "EDITOR",
        "GESTURES",
        "STORAGE",
        // Android area/subsection identifiers in SettingsScreen.kt
        "INPUT",
        "DRAWING",
        "INTERFACE",
        "APP",
        // The tablet's focus bar is a touch gesture on a phone or a tablet: the window has no such
        // bar, so it has no section for it either (docs/chrome.md, Focus mode).
        "FOCUS_MODE",
        // The window's Audio section lists this machine's microphone and output devices by name
        // through javax.sound.sampled; the tablet records to a SAF folder and has no device picker
        // (docs/desktop-settings.md, Audio).
        "AUDIO",
        // The window's Wheel & Dial section configures Windows Radial / Gaomon hardware dials
        // (docs/desktop-tablet.md); Android has no equivalent controller settings.
        "DIAL",
    )

    /**
     * Sections that were unmapped and are now classified: `FOCUS_MODE` (tablet only) and `AUDIO` /
     * `DIAL` (window only) sit in [declaredPlatformOnlySections] with the reason written beside each. The
     * set stays here, empty, so a new unmapped section cannot hide in a renamed list.
     */
    /**
     * Maps each Android `SettingsSection` to its Desktop `DesktopSettingSection` equivalent(s),
     * mirroring [sharedToolEquivalents] where Desktop groups related subsections into fewer panes.
     */
    private val sharedSectionEquivalents: Map<String, Set<String>> = mapOf(
        "STYLUS" to setOf("STYLUS"),
        "NAVIGATION" to setOf("SHAPES_NAVIGATION"),
        "FIGURES" to setOf("SHAPES_NAVIGATION"),
        "COLORS" to setOf("PALETTE_RING"),
        "RING" to setOf("PALETTE_RING"),
        "TOOLBAR" to setOf("APPEARANCE"),
        "APPEARANCE" to setOf("APPEARANCE"),
        "SHORTCUTS" to setOf("SHORTCUTS"),
        "DOCUMENTS" to setOf("FILES", "PAGE"),
        "BACKUP" to setOf("FILES"),
        "ABOUT" to setOf("ABOUT"),
    )

    private val legacyUnmappedSections = emptySet<String>()

    private val sharedToolEquivalents: Map<String, Set<String>> = mapOf(
        "PEN" to setOf("PEN"),
        "HIGHLIGHTER" to setOf("HIGHLIGHTER"),
        "ERASER" to setOf("ERASER"),
        "ERASER_WHOLE" to setOf("ERASER_WHOLE"),
        "HAND" to setOf("HAND"),
        "SELECT" to setOf("MARQUEE"),
        "LASSO_SELECT" to setOf("LASSO"),
        "TEXT_SELECT" to setOf("PDF_TEXT_SELECT"),
        "TEXT" to setOf("TEXT"),
        "TEXIMAGE" to setOf("MATH"),
        "PLOT" to setOf("PLOT"),
        "LINE" to setOf("LINE"),
        "SPLINE" to setOf("SPLINE"),
        "ARROW" to setOf("ARROW"),
        "DOUBLE_ARROW" to setOf("DOUBLE_ARROW"),
        "COORDINATE_AXIS" to setOf("AXES"),
        "RECTANGLE" to setOf("RECTANGLE"),
        "ELLIPSE" to setOf("ELLIPSE"),
        "VERTICAL_SPACE" to setOf("VERTICAL_SPACE"),
        "PLAY_OBJECT" to setOf("AUDIO"),
        "TRIANGLE" to setOf("TRIANGLE"),
        "TRAPEZOID" to setOf("TRAPEZOID"),
        "POLYGON" to setOf("POLYGON"),
        "TABLE" to setOf("TABLE"),
        "RESISTOR" to setOf("CIRCUIT"),
        "CAPACITOR" to setOf("CIRCUIT"),
        "INDUCTOR" to setOf("CIRCUIT"),
        "GROUND" to setOf("CIRCUIT"),
        "DIODE" to setOf("CIRCUIT_ACTIVE"),
        "LED" to setOf("CIRCUIT_ACTIVE"),
        "ZENER_DIODE" to setOf("CIRCUIT_ACTIVE"),
        "OPAMP" to setOf("CIRCUIT_ACTIVE"),
        "BJT_NPN" to setOf("CIRCUIT_ACTIVE"),
        "BJT_PNP" to setOf("CIRCUIT_ACTIVE"),
        "DC_SOURCE" to setOf("CIRCUIT_ACTIVE"),
        "CURRENT_SOURCE" to setOf("CIRCUIT_ACTIVE"),
        "SWITCH_OPEN" to setOf("CIRCUIT"),
        "SWITCH_CLOSED" to setOf("CIRCUIT"),
        "TRANSFORMER" to setOf("CIRCUIT"),
        "JUNCTION" to setOf("CIRCUIT"),
        "AND_GATE" to setOf("CIRCUIT_LOGIC"),
        "OR_GATE" to setOf("CIRCUIT_LOGIC"),
        "NOT_GATE" to setOf("CIRCUIT_LOGIC"),
        "NAND_GATE" to setOf("CIRCUIT_LOGIC"),
        "NOR_GATE" to setOf("CIRCUIT_LOGIC"),
        "XOR_GATE" to setOf("CIRCUIT_LOGIC"),
        "XNOR_GATE" to setOf("CIRCUIT_LOGIC"),
        "BUFFER_GATE" to setOf("CIRCUIT_LOGIC"),
    )

    private val declaredPlatformOnlyTools = setOf(
        // Retired/legacy entries kept on Android for backwards compatibility
        "SQUARE",
        // Desktop-only drawing guides
        "SETSQUARE", "COMPASS",
    )

    /**
     * Android tools the window does **not** have as a tool, each with the reason — and, where the
     * capability exists anyway, where the window keeps it.
     *
     * A tool mode is one way to reach a capability, not the capability: the window inserts an image with a
     * strip command instead of a mode, so `IMAGE` is a carrier difference and not a missing feature. The
     * other two are genuinely absent from the window, so the reason says so rather than leaving a reader to
     * guess. `docs/guide-limitations.md` carries the user-facing half of both.
     */
    private val declaredToolGaps: Map<String, String> = mapOf(
        "IMAGE" to "the window inserts an image with the **Insert image** strip command (`StripItems.kt`), not a tool mode",
        "DIMENSION" to "no dimension arrow on the window: `ShapeKind.DIMENSION` is shared core geometry, but the window has no tool that places one",
        "BG_SELECT" to "selecting a PDF or image background to flatten is a tablet mode; the window's marquee picks elements, not a background",
    )

    /**
     * Kept, and empty, so a tool that is neither mapped nor declared has one place to surface: the guard
     * fails on it instead of the list quietly growing back.
     */
    private val legacyUnmappedTools = emptySet<String>()

    @Test
    fun settingsSectionsDoNotDriftSilently() {
        val androidSections = parseSectionNames("app/src/main/java/com/mobixournal/ui/SettingsScreen.kt")
        val desktopSections = parseSectionNames("desktop/src/main/java/com/mobixournal/desktop/settings/SettingsSections.kt")

        assertTrue("Failed to parse Android sections", androidSections.size >= 7)
        assertTrue("Failed to parse Desktop sections", desktopSections.size >= 7)

        val mappedDesktop = sharedSectionEquivalents.values.flatten().toSet()
        val unmappedAndroid = androidSections - sharedSectionEquivalents.keys - declaredPlatformOnlySections - legacyUnmappedSections
        val unmappedDesktop = desktopSections - mappedDesktop - declaredPlatformOnlySections - legacyUnmappedSections

        assertTrue(
            "Android SettingsSection(s) missing on Desktop and not declared platform-only: $unmappedAndroid",
            unmappedAndroid.isEmpty(),
        )
        assertTrue(
            "Desktop SettingsSection(s) missing on Android and not declared platform-only: $unmappedDesktop",
            unmappedDesktop.isEmpty(),
        )
    }

    @Test
    fun editorToolsDoNotDriftSilently() {
        val androidTools = parseEnumEntries("app/src/main/java/com/mobixournal/ui/EditorTool.kt", "EditorTool")
        val desktopTools = parseEnumEntries("desktop/src/main/java/com/mobixournal/desktop/tools/ToolSelection.kt", "DesktopTool")

        assertTrue("Failed to parse EditorTool", androidTools.size >= 30)
        assertTrue("Failed to parse DesktopTool", desktopTools.size >= 20)

        val mappedDesktopTools = sharedToolEquivalents.values.flatten().toSet()
        val unmappedAndroid = androidTools - sharedToolEquivalents.keys - declaredPlatformOnlyTools -
            declaredToolGaps.keys - legacyUnmappedTools
        val unmappedDesktop = desktopTools - mappedDesktopTools - declaredPlatformOnlyTools

        assertTrue(
            "New EditorTool(s) not mapped to Desktop or declared platform-only: $unmappedAndroid",
            unmappedAndroid.isEmpty(),
        )
        assertTrue(
            "New DesktopTool(s) not mapped to Android or declared platform-only: $unmappedDesktop",
            unmappedDesktop.isEmpty(),
        )
    }

    private fun parseSectionNames(path: String): Set<String> =
        File(root, path).readLines()
            .mapNotNull { Regex("""^ {4}([A-Z][A-Z0-9_]*)\($""").find(it)?.groupValues?.get(1) }
            .toSet()

    private fun parseEnumEntries(path: String, enumName: String): Set<String> {
        val text = File(root, path).readText()
        val start = text.indexOf("enum class $enumName")
        val openBrace = text.indexOf('{', start)
        var depth = 0
        var end = openBrace
        for (i in openBrace until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = i
                        break
                    }
                }
            }
        }
        val body = text.substring(openBrace + 1, end)
            .replace(Regex("""//.*"""), "")
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .replace(Regex(""""[^"]*""""), "\"\"")
            .replace(Regex("""\([^)]*\)"""), "")
        return Regex("""\b([A-Z][A-Z0-9_]*)\b""")
            .findAll(body)
            .map { it.groupValues[1] }
            .toSet()
    }
}
