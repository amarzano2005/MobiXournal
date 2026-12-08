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

    private val legacyLiteralShapeAllowlist = setOf(
        "io/OpenFailureCard.kt",
        "settings/PropertyControls.kt",
        "settings/SettingsInteractiveControls.kt",
        "settings/SettingsRows.kt",
        "settings/SettingsSections.kt",
        "settings/SettingsSelect.kt",
        "shell/ContentsEditing.kt",
        "shell/DesktopMenu.kt",
        "shell/DesktopStatus.kt",
        "shell/HeaderAudioPill.kt",
        "tools/ScaleneDialogs.kt",
    )

    private val legacyCapsuleOrRailShapeAllowlist = setOf(
        "io/DesktopImageSlot.kt",
        "io/ImportPdfDialog.kt",
        "previews/ImportPdfPagesGrid.kt",
        "settings/ColourSettingsPage.kt",
        "settings/FirstRunFormatDialog.kt",
        "shell/ExportPdfDialog.kt",
        "tools/MathPreview.kt",
    )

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
}
