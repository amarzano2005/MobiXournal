package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces the unified user-palette contract across both shells:
 * inspectors, dialogs, SelectionBars, and text formatting flyouts must read the user's live
 * palette via `MobixColorPopoverContent` / `InspectorColorSlot` / `InspectorPalettePopover`
 * rather than spelling hardcoded colour lists or falling back to `PenPalette.COLORS`.
 */
class PaletteContractGuardTest {

    private val allowedPenPaletteColorsFiles = setOf(
        // Android
        "app/src/main/java/com/mobixournal/ui/ToolbarColorPopup.kt",
        "app/src/main/java/com/mobixournal/ui/LatexPalette.kt", // default parameter only; callers pass settings.penColors
        // Desktop
        "desktop/src/main/java/com/mobixournal/desktop/ink/DesktopInk.kt",
        "desktop/src/main/java/com/mobixournal/desktop/ink/DesktopInkState.kt",
        "desktop/src/main/java/com/mobixournal/desktop/settings/ColourSettingsPage.kt",
        "desktop/src/main/java/com/mobixournal/desktop/settings/PaletteActions.kt",
        "desktop/src/main/java/com/mobixournal/desktop/tools/InspectorColours.kt",
        "desktop/src/main/java/com/mobixournal/desktop/tools/ToolStrips.kt",
    )

    private val forbiddenSymbols = listOf(
        "PRESET_COLORS",
        "INK_MATRIX",
        "HIGHLIGHT_COLORS",
    )

    @Test
    fun `living editors and bars do not hardcode factory or ad-hoc colour arrays`() {
        val root = repoRoot()
        val offenders = mutableListOf<String>()
        val scanDirs = listOf(
            File(root, "app/src/main/java/com/mobixournal/ui"),
            File(root, "desktop/src/main/java/com/mobixournal/desktop"),
        )
        for (dir in scanDirs) {
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val rel = file.relativeTo(root).invariantSeparatorsPath
                val text = file.readText()
                for (symbol in forbiddenSymbols) {
                    if (Regex("""\b$symbol\b""").containsMatchIn(text)) {
                        offenders += "$rel references forbidden hardcoded palette symbol '$symbol'"
                    }
                }
                if (rel !in allowedPenPaletteColorsFiles && Regex("""\bPenPalette\.COLORS\b""").containsMatchIn(text)) {
                    offenders += "$rel reads PenPalette.COLORS directly instead of the user's live palette"
                }
            }
        }
        assertTrue(
            "Hardcoded palette references found outside allowlist:\n  " + offenders.joinToString("\n  "),
            offenders.isEmpty(),
        )
    }

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("Repository root not found above ${File(".").absolutePath}")
    }
}
