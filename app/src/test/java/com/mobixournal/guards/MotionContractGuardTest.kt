package com.mobixournal.guards

import com.mobixournal.design.DesignTokens
import com.mobixournal.design.MotionTokens
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces the unified motion contract across Android UI:
 * 1. No raw `expandVertically`, `shrinkVertically`, or `animateContentSize` outside `FloatingGlass.kt`.
 * 2. No raw `tween(`, `spring(`, or `AnimatedVisibility(` outside `FloatingGlass.kt`, `AppMotion.kt`,
 *    and the minimal infinite-transition allowlist (`PenInputIllustrations.kt`, `SaveControl.kt`).
 * 3. `DesignTokens.SectionMotion` and `MotionTokens` stay consistent, non-bouncy, and unclipped.
 */
class MotionContractGuardTest {

    private val rawMotionAllowlist = setOf(
        "FloatingGlass.kt",
        "AppMotion.kt",
        "ModernTheme.kt",
        "PenInputIllustrations.kt",
        "SaveControl.kt",
    )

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
    fun `no raw tween spring or AnimatedVisibility outside shared motion primitives`() {
        val uiDir = File(repoRoot(), "app/src/main/java/com/mobixournal/ui")
        val forbidden = Regex("""\b(tween|spring|AnimatedVisibility)\(""")
        val offenders = mutableListOf<String>()
        uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in rawMotionAllowlist }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    val match = forbidden.find(trimmed)
                    if (match != null) {
                        offenders += "${file.name}:${idx + 1} uses raw ${match.value} — use AppMotion.kt or FloatingGlass.kt factories"
                    }
                }
            }
        assertTrue(
            "Android UI animations must route through AppMotion.kt / FloatingGlass.kt:\n  " + offenders.joinToString("\n  "),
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
        assertTrue(MotionTokens.FocusBar.EDGE_EXIT_MS < DesignTokens.GlassMotion.EXIT_HOLD_MS)
        assertTrue(MotionTokens.Chrome.SLIDE_DAMPING in 0.5f..1.0f)
        assertTrue(MotionTokens.Chrome.SPLIT_DAMPING in 0.5f..1.0f)
        assertTrue(MotionTokens.Canvas.ZOOM_STEP_MS > 0)
        assertTrue(MotionTokens.Canvas.ZOOM_RESET_MS > 0)
        assertTrue(MotionTokens.Canvas.RADIAL_HUD_START_SCALE in 0.5f..0.99f)
    }
}
