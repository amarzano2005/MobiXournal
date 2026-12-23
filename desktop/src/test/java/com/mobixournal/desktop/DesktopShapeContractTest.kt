package com.mobixournal.desktop

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces the flat-workstation corner and shape rules in `docs/interface-contract.md`:
 * - No literal `RoundedCornerShape(...)` outside `DesktopTheme.kt` and `GlassEdge.kt`.
 * - No `capsuleShape` (16 dp) or `railSlotShape` (10 dp) in dialogs, menus, or Settings.
 *
 * Existing violations are recorded in shrinking legacy allowlists below; each cleanup task
 * must remove its files from these sets and never add new entries.
 */
class DesktopShapeContractTest {

    private val root = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }
    private val source = File(root, "desktop/src/main/java/com/mobixournal/desktop")

    /** Empty, and it stays empty: `PropertyControls.kt` now reads `DesktopTheme.controlShape`. */
    private val legacyLiteralShapeAllowlist = emptySet<String>()

    /** Empty, and it stays empty: no dialog, menu or Settings file may name a capsule or a rail slot. */
    private val legacyCapsuleOrRailShapeAllowlist = emptySet<String>()

    @Test
    fun noNewLiteralRoundedCornerShapesOutsideTheme() {
        val allowedOwners = setOf("settings/DesktopTheme.kt", "tools/GlassEdge.kt")
        val offenders = mutableListOf<String>()
        source.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(source).invariantSeparatorsPath
                if (rel in allowedOwners || rel in legacyLiteralShapeAllowlist) return@forEach
                val text = file.readText()
                if (text.contains("RoundedCornerShape(")) {
                    offenders += rel
                }
            }
        assertTrue(
            "Found unexpected RoundedCornerShape(...) outside DesktopTheme.kt: $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun noNewCapsuleOrRailSlotShapesInDesktopUi() {
        val allowedOwners = setOf("settings/DesktopTheme.kt")
        val offenders = mutableListOf<String>()
        source.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(source).invariantSeparatorsPath
                if (rel in allowedOwners || rel in legacyCapsuleOrRailShapeAllowlist) return@forEach
                val text = file.readText()
                if (text.contains("capsuleShape") || text.contains("railSlotShape")) {
                    offenders += rel
                }
            }
        assertTrue(
            "Found unexpected capsuleShape/railSlotShape usage (use controlShape 4 dp or surfaceShape 8 dp): $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun noUnicodeChevronLiteralsInDesktopUi() {
        val forbidden = listOf("▾", "▴", "▼", "▲")
        val offenders = mutableListOf<String>()
        source.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                if (forbidden.any { text.contains(it) }) {
                    offenders += file.relativeTo(source).invariantSeparatorsPath
                }
            }
        assertTrue(
            "Found Unicode chevron literals (use ChromeGlyph.CHEVRON_DOWN / CHEVRON_UP via drawChromeGlyph): $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun noMobilePillHandlesOrSwitchesInDesktopControls() {
        val guarded = listOf(
            "settings/SettingsRows.kt",
            "tools/TextEditor.kt",
        )
        val offenders = guarded.filter { rel ->
            File(source, rel).readText().contains("CircleShape")
        }
        assertTrue(
            "Desktop Settings toggles and TextEditor handles must use DesktopTheme.controlShape (4 dp), not CircleShape: $offenders",
            offenders.isEmpty(),
        )
    }
}
