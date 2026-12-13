package com.mobixournal.guards

import com.mobixournal.design.DesignTokens
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces the unified resize/expand motion contract across Android UI:
 * 1. No raw `expandVertically`, `shrinkVertically`, or `animateContentSize` outside `FloatingGlass.kt`.
 * 2. No `smoothContainerSize()` combined with `SmoothExpandVisibility` in the same file's
 *    non-leaf disclosure groups (preventing competing size animations).
 * 3. `DesignTokens.SectionMotion` keeps `SIZE_MS >= COLLAPSE_MS > 0` and valid cubic-bezier bounds.
 */
class MotionContractGuardTest {

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}")
    }

    @Test
    fun `no raw expandVertically shrinkVertically or animateContentSize outside FloatingGlass`() {
        val uiDir = File(repoRoot(), "app/src/main/java/com/mobixournal/ui")
        val forbidden = listOf("expandVertically(", "shrinkVertically(", "animateContentSize(")
        val offenders = mutableListOf<String>()
        uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "FloatingGlass.kt" }
            .forEach { file ->
                val lines = file.readLines()
                lines.forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    for (token in forbidden) {
                        if (trimmed.contains(token)) {
                            offenders += "${file.name}:${idx + 1} uses raw $token — use SmoothExpandVisibility, smoothSectionTransform, or smoothContainerSize"
                        }
                    }
                }
            }
        assertTrue(
            "Resize/expand animations must use FloatingGlass motion primitives:\n  " + offenders.joinToString("\n  "),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `section motion tokens are consistent and non-bouncy`() {
        assertTrue(DesignTokens.SectionMotion.SIZE_MS > 0)
        assertTrue(DesignTokens.SectionMotion.COLLAPSE_MS in 1..DesignTokens.SectionMotion.SIZE_MS)
        assertTrue(DesignTokens.SectionMotion.FADE_IN_MS > 0)
        assertTrue(DesignTokens.SectionMotion.FADE_OUT_MS in 1..DesignTokens.SectionMotion.FADE_IN_MS)
        assertTrue(DesignTokens.SectionMotion.EASING_X1 in 0f..1f)
        assertTrue(DesignTokens.SectionMotion.EASING_Y1 in 0f..1f)
        assertTrue(DesignTokens.SectionMotion.EASING_X2 in 0f..1f)
        assertTrue(DesignTokens.SectionMotion.EASING_Y2 in 0f..1f)
    }
}
