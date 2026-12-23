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
 * 2. Docked bands in `shell/DesktopWorkspace.kt` and `tools/InspectorPanel.kt` never animate
 *    (`docs/interface-contract.md` §7: *"no animation on a band"*).
 * 3. `shell/ScreenEntrance.kt` reads `DesignTokens.GlassMotion` (no hardcoded bouncy damping).
 * 4. `shell/TabStrip.kt` casts no `shadowElevation` while dragging on the flat desktop band.
 */
class DesktopMotionContractGuardTest {

    private val root = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }
    private val source = File(root, "desktop/src/main/java/com/mobixournal/desktop")

    private val allowedRawMotion = setOf(
        // Shared primitives that wrap DesignTokens.GlassMotion / DesignTokens.SectionMotion.
        "tools/GlassMotion.kt",
        // Modal scrim fade reading DesignTokens.GlassMotion.DIALOG_FADE_* tokens directly.
        "tools/DesktopDialogFrame.kt",
        "settings/SettingsSurface.kt",
        // Document <-> EntryScreen arrival reading DesignTokens.GlassMotion.SurfaceRole.DIALOG.
        "shell/ScreenEntrance.kt",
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
                            offenders += "$rel:${idx + 1} uses raw $name( — use GlassMotion primitives"
                        }
                    }
                }
            }
        assertTrue(
            "Desktop animations must use shared GlassMotion primitives:\n  " + offenders.joinToString("\n  "),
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
    fun `screen entrance uses shared non-overshooting glass motion tokens`() {
        val text = File(source, "shell/ScreenEntrance.kt").readText()
        assertTrue("ScreenEntrance must read DesignTokens.GlassMotion", text.contains("DesignTokens.GlassMotion.spec"))
        assertTrue("ScreenEntrance must not hardcode bouncy damping", !text.contains("0.82f") && !text.contains("StiffnessMediumLow"))
        assertTrue(
            "DIALOG open damping must stay near-critical (>= 0.95)",
            DesignTokens.GlassMotion.DIALOG_OPEN_DAMPING_RATIO >= 0.95f,
        )
    }

    @Test
    fun `tab drag casts no shadow elevation on the flat desktop header`() {
        val text = File(source, "shell/TabStrip.kt").readText()
        assertTrue("TabStrip must not set shadowElevation on flat desktop chrome", !text.contains("shadowElevation"))
    }
}
