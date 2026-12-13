package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mechanical guard enforcing the Android glass-control hairline rule in
 * `docs/interface-contract.md` §1 (`glassControlBorder` / `GlassFilterChip`).
 *
 * Interactive pills, chips, keys, and tonal buttons sitting inside an Android glass surface must
 * wear a `1 dp` hairline border around their clipped shape rather than a bare `surfaceVariant` /
 * `surfaceContainerLow` fill or a raw Material `FilterChip` / `FilledTonalButton` that sinks into
 * dark glass.
 */
class GlassControlBorderGuardTest {

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }

    private fun read(relPath: String): String = File(repoRoot(), relPath).readText().replace("\r\n", "\n")

    private fun functionFrom(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("$signature is missing from the file this guard reads", start >= 0)
        val next = source.indexOf("\n@Composable", start + signature.length)
        return source.substring(start, if (next < 0) source.length else next)
    }

    @Test
    fun `interface contract and FloatingGlass define the glass control hairline rule`() {
        val contract = read("docs/interface-contract.md")
        assertTrue(
            "docs/interface-contract.md must document glassControlBorder and GlassFilterChip",
            contract.contains("glassControlBorder") && contract.contains("GlassFilterChip"),
        )
        val floatingGlass = read("app/src/main/java/com/mobixournal/ui/theme/FloatingGlass.kt")
        assertTrue(
            "FloatingGlass.kt must define rememberGlassControlBorder, glassControlBorder, and GlassFilterChip",
            floatingGlass.contains("fun rememberGlassControlBorder(") &&
                floatingGlass.contains("fun Modifier.glassControlBorder(") &&
                floatingGlass.contains("fun GlassFilterChip("),
        )
        val chipBody = functionFrom(floatingGlass, "fun GlassFilterChip(")
        assertTrue(
            "GlassFilterChip must apply rememberGlassControlBorder",
            chipBody.contains("rememberGlassControlBorder("),
        )
    }

    @Test
    fun `android ui does not use raw Material FilterChip or FilledTonalButton on glass`() {
        val uiDir = File(repoRoot(), "app/src/main/java/com/mobixournal/ui")
        val offenders = mutableListOf<String>()
        uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    val hasRawFilterChip = line.contains("androidx.compose.material3.FilterChip") ||
                        Regex("""\bFilterChip\s*\(""").containsMatchIn(line)
                    val hasFilledTonal = line.contains("androidx.compose.material3.FilledTonalButton") ||
                        Regex("""\bFilledTonalButton\s*\(""").containsMatchIn(line)
                    if (hasRawFilterChip || hasFilledTonal) {
                        offenders += "${file.relativeTo(repoRoot())}:${idx + 1}: $trimmed"
                    }
                }
            }
        assertTrue(
            "Raw Material FilterChip / FilledTonalButton sink into Android glass; use GlassFilterChip " +
                "or OutlinedButton + rememberGlassControlBorder():\n${offenders.joinToString("\n")}",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `canvas page management pills wear the hairline border`() {
        val pagesPopup = read("app/src/main/java/com/mobixournal/ui/ToolbarPagesPopup.kt")
        assertTrue(
            "ToolbarPagesPopup.kt CompactPageNavActions + Add pill must call glassControlBorder",
            functionFrom(pagesPopup, "private fun CompactPageNavActions(").contains("glassControlBorder("),
        )

        val pageListFoot = read("app/src/main/java/com/mobixournal/ui/PageListFoot.kt")
        assertTrue(
            "PageListFoot.kt PagesSubHeader Manage pill must call glassControlBorder",
            functionFrom(pageListFoot, "internal fun PagesSubHeader(").contains("glassControlBorder("),
        )

        val pageSetup = read("app/src/main/java/com/mobixournal/ui/PageSetupDialog.kt")
        assertTrue(
            "PageSetupDialog.kt HeaderPillAction must call glassControlBorder",
            functionFrom(pageSetup, "private fun HeaderPillAction(").contains("glassControlBorder("),
        )

        val pageWidgets = read("app/src/main/java/com/mobixournal/ui/PageSettingsWidgets.kt")
        val studioPill = functionFrom(pageWidgets, "internal fun StudioPill(")
        assertTrue(
            "PageSettingsWidgets.kt StudioPill must draw a border in its non-dashed branch too",
            studioPill.contains("Modifier.border(1.dp, border, CircleShape)"),
        )
    }

    @Test
    fun `inspector, toolbar, and audio pills on glass wear the hairline border`() {
        val inspectorKb = read("app/src/main/java/com/mobixournal/ui/LivingInspectorKeyboard.kt")
        assertTrue(
            "InspectorChip must wear rememberGlassControlBorder",
            functionFrom(inspectorKb, "internal fun InspectorChip(").contains("rememberGlassControlBorder("),
        )
        assertTrue(
            "CompactKeyButton must wear rememberGlassControlBorder",
            functionFrom(inspectorKb, "private fun CompactKeyButton(").contains("rememberGlassControlBorder("),
        )

        val circuitKb = read("app/src/main/java/com/mobixournal/ui/CircuitValueKeyboard.kt")
        assertTrue(
            "CircuitValueKeyboard buttons must wear rememberGlassControlBorder",
            circuitKb.contains("rememberGlassControlBorder("),
        )

        val stylePopup = read("app/src/main/java/com/mobixournal/ui/ToolbarStylePopup.kt")
        assertTrue(
            "ToolbarStylePopup line-style pills must call glassControlBorder",
            stylePopup.contains("glassControlBorder("),
        )

        val audioPlayer = read("app/src/main/java/com/mobixournal/ui/AudioMiniPlayer.kt")
        assertTrue(
            "AudioMiniPlayer speed pill must call glassControlBorder",
            audioPlayer.contains("glassControlBorder("),
        )

        val tableStyle = read("app/src/main/java/com/mobixournal/ui/TableStyleTab.kt")
        assertTrue(
            "TableStyleTab FormulaArrowButton must call glassControlBorder",
            functionFrom(tableStyle, "private fun FormulaArrowButton(").contains("glassControlBorder("),
        )

        val latexPalette = read("app/src/main/java/com/mobixournal/ui/LatexPalette.kt")
        assertTrue(
            "LatexPalette symbol keys must wear rememberGlassControlBorder",
            latexPalette.contains("rememberGlassControlBorder("),
        )
    }

    @Test
    fun `figures, tables, graphs, and inspector controls use hairlineBorder instead of dark outlineVariant`() {
        val guardedFiles = listOf(
            "app/src/main/java/com/mobixournal/ui/LivingInspectorKeyboard.kt",
            "app/src/main/java/com/mobixournal/ui/TableCellEditorDialog.kt",
            "app/src/main/java/com/mobixournal/ui/TableStyleTab.kt",
            "app/src/main/java/com/mobixournal/ui/AdvancedFunctionGraphDialog.kt",
            "app/src/main/java/com/mobixournal/ui/GraphDialogPreview.kt",
            "app/src/main/java/com/mobixournal/ui/ToolbarSizePopup.kt",
            "app/src/main/java/com/mobixournal/ui/EditorActionBars.kt",
            "app/src/main/java/com/mobixournal/ui/ContentsFilterField.kt",
        )
        val offenders = mutableListOf<String>()
        for (relPath in guardedFiles) {
            val lines = read(relPath).lines()
            lines.forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (line.contains("outlineVariant") &&
                    (line.contains("border(") || line.contains("BorderStroke(") || line.contains("borderColor"))
                ) {
                    offenders += "$relPath:${idx + 1}: $trimmed"
                }
            }
        }
        assertTrue(
            "Use ModernTheme.hairlineBorder(chromeIsDark()) or glassControlBorder instead of " +
                "outlineVariant (which resolves to near-black #262626 in dark mode):\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
