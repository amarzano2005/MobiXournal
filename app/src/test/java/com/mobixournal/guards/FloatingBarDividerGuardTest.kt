package com.mobixournal.guards

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Prevents redundant 1 dp divider rules from returning inside the floating bars and stroke pop-ups
 * governed by `docs/interface-contract.md` ("Hierarchy before dividers").
 */
class FloatingBarDividerGuardTest {

    private val repoRoot: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").exists() }
        ?: File(".")

    private val dividerTokens = listOf(
        "BarDivider(",
        "HorizontalDivider(",
        "VerticalDivider(",
        ".height(1.dp)",
        ".width(1.dp)",
    )

    private val guardedFiles = listOf(
        "app/src/main/java/com/mobixournal/ui/TextFloatingBar.kt",
        "app/src/main/java/com/mobixournal/ui/ToolbarColorPopup.kt",
        "desktop/src/main/java/com/mobixournal/desktop/sheet/SelectionBar.kt",
        "desktop/src/main/java/com/mobixournal/desktop/tools/ColourFlyouts.kt",
        "desktop/src/main/java/com/mobixournal/desktop/tools/TextFormattingRibbon.kt",
    )

    @Test
    fun floatingBarsAndStrokePopupsAvoidDividerRules() {
        val violations = mutableListOf<String>()
        for (rel in guardedFiles) {
            val file = File(repoRoot, rel)
            if (!file.exists()) continue
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("Spacer(")) return@forEachIndexed
                for (token in dividerTokens) {
                    if (token in line) {
                        violations += "$rel:${idx + 1} contains '$token'"
                    }
                }
            }
        }
        assertTrue(
            "Floating bars and stroke pop-ups must use spacing/tonal grouping instead of divider rules:\n" +
                violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }
}
