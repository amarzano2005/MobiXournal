package com.mobixournal.desktop

import com.mobixournal.design.DesignTokens
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Desktop motion contract guard (desktop counterpart of Android's `MotionContractGuardTest`):
 *
 * 1. No raw `tween(`, `spring(`, `expandVertically(`, `shrinkVertically(`, `expandHorizontally(`,
 *    `shrinkHorizontally(`, or `animateContentSize(` outside `tools/GlassMotion.kt`, except the
 *    explicit allowlist for non-disclosure physics/indicators.
 * 2. Docked bands in `shell/DesktopWorkspace.kt` and `tools/InspectorPanel.kt` never animate.
 * 3. Desktop surfaces use `DesignTokens.DesktopMotion` pure-alpha micro-fade (`80 ms / 60 ms`,
 *    zero scale, zero slide); `ScreenEntrance.kt` is instantaneous (`0 ms`).
 * 4. No desktop chrome uses `animateColorAsState(` or `animateContentSize(`.
 * 5. `shell/TabStrip.kt` casts no `shadowElevation` while dragging on the flat desktop band.
 */
class DesktopMotionContractGuardTest {

    private val root = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }
    private val source = File(root, "desktop/src/main/java/com/mobixournal/desktop")

    private val allowedRawMotion = setOf(
        // Shared desktop pure-alpha micro-fade primitives backed by DesignTokens.DesktopMotion.
        "tools/GlassMotion.kt",
        // Shared drag-to-reorder spring physics from ReorderTokens.
        "settings/ReorderRows.kt",
        "shell/TabStrip.kt",
        // Continuous spinners and transient edge-bump feedback.
        "shell/SavingArc.kt",
        "settings/UpdateDialog.kt",
        "sheet/EdgeBump.kt",
    )

    @Test
    fun `no raw motion primitives outside GlassMotion and explicit allowlist`() {
        val forbidden = listOf(
            "tween",
            "spring",
            "expandVertically",
            "shrinkVertically",
            "expandHorizontally",
            "shrinkHorizontally",
            "animateContentSize",
        ).map { name -> name to Regex("""\b$name\s*\(""") }
        val offenders = mutableListOf<String>()
        source.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(source).invariantSeparatorsPath
                if (rel in allowedRawMotion) return@forEach
                file.readLines().forEachIndexed { idx, line ->
                    val code = line.substringBefore("//").trim()
                    if (code.startsWith("*")) return@forEachIndexed
                    for ((name, regex) in forbidden) {
                        if (regex.containsMatchIn(code)) {
                            offenders += "$rel:${idx + 1} uses raw $name( — use DesktopMotion primitives"
                        }
                    }
                }
            }
        assertTrue(
            "Desktop animations must use shared DesktopMotion primitives:\n  " + offenders.joinToString("\n  "),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `docked bands and inspector lane do not animate layout`() {
        listOf("shell/DesktopWorkspace.kt", "tools/InspectorPanel.kt").forEach { rel ->
            val text = File(source, rel).readText()
            assertTrue("$rel must not use AnimatedVisibility on docked bands", !text.contains("AnimatedVisibility("))
            assertTrue("$rel must not use expand/shrink transitions on docked bands", !text.contains("expandHorizontally") && !text.contains("expandVertically"))
        }
    }

    @Test
    fun `desktop surfaces use DesktopMotion pure-alpha fade without scale or slide`() {
        val entrance = File(source, "shell/ScreenEntrance.kt").readText()
        assertTrue("ScreenEntrance must stay instant without scale", !entrance.contains("scaleX") && !entrance.contains("scaleY"))
        assertTrue("ScreenEntrance must not use spring or GlassMotion", !entrance.contains("spring(") && !entrance.contains("GlassMotion"))

        val motion = File(source, "tools/GlassMotion.kt").readText()
        assertTrue("GlassMotion must read DesignTokens.DesktopMotion", motion.contains("DesignTokens.DesktopMotion"))
        assertTrue(
            "GlassMotion must use pure-alpha fade with zero scale, slide, or spring",
            !motion.contains("scaleX") && !motion.contains("scaleY") && !motion.contains("translationY") && !motion.contains("spring("),
        )

        assertTrue("FADE_IN_MS must stay crisp (1..100 ms)", DesignTokens.DesktopMotion.FADE_IN_MS in 1..100)
        assertTrue("FADE_OUT_MS must be <= FADE_IN_MS", DesignTokens.DesktopMotion.FADE_OUT_MS in 1..DesignTokens.DesktopMotion.FADE_IN_MS)
        assertTrue("EXIT_HOLD_MS must cover FADE_OUT_MS", DesignTokens.DesktopMotion.EXIT_HOLD_MS >= DesignTokens.DesktopMotion.FADE_OUT_MS)
    }

    @Test
    fun `no desktop chrome uses animateColorAsState or competing content size animations`() {
        val offenders = mutableListOf<String>()
        source.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(source).invariantSeparatorsPath
                file.readLines().forEachIndexed { idx, line ->
                    val code = line.substringBefore("//").trim()
                    if (code.startsWith("*")) return@forEachIndexed
                    if (code.contains("animateColorAsState(") || code.contains("animateContentSize(")) {
                        offenders += "$rel:${idx + 1}: $code"
                    }
                }
            }
        assertTrue(
            "Desktop chrome must respond instantly without animateColorAsState/animateContentSize:\n  " +
                offenders.joinToString("\n  "),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `tab drag casts no shadow elevation on the flat desktop header`() {
        val text = File(source, "shell/TabStrip.kt").readText()
        assertTrue("TabStrip must not set shadowElevation on flat desktop chrome", !text.contains("shadowElevation"))
    }
}
