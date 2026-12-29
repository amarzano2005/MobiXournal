package com.mobixournal.guards

import com.mobixournal.design.LivingElementFamily
import com.mobixournal.design.LivingElementRegistry
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.SplineNode
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.isLivingEntity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces cross-shell parity and architectural invariants for all six living element families:
 * registry coverage, header-only Android inspector chrome with session undo, and full wiring on
 * both Android and Desktop.
 */
class LivingEditorParityGuardTest {

    @Test
    fun `registry covers every living element family and isLivingEntity matches`() {
        val registered = LivingElementRegistry.all().map { it.family }.toSet()
        assertEquals(LivingElementFamily.entries.toSet(), registered)

        val samples = listOf(
            TableElement(left = 0.0, top = 0.0, colWidths = listOf(40.0), rowHeights = listOf(20.0)),
            PlotElement(left = 0.0, top = 0.0, right = 100.0, bottom = 80.0, curves = emptyList()),
            ParametricShapeElement(
                shape = "TRIANGLE",
                vertices = listOf(ShapeVertex(0.0, 0.0), ShapeVertex(40.0, 0.0), ShapeVertex(20.0, 30.0)),
                strokeColor = 0xFF000000.toInt(),
            ),
            CircuitElement(symbol = "RESISTOR_IEEE", positionX = 10.0, positionY = 10.0),
            MathBlockElement(left = 0.0, top = 0.0, right = 80.0, bottom = 30.0, source = "x^2"),
            SplineElement(nodes = listOf(SplineNode(0.0, 0.0), SplineNode(20.0, 10.0))),
        )
        assertEquals(LivingElementFamily.entries.size, samples.size)
        for (el in samples) {
            assertTrue("Expected ${el::class.simpleName}.isLivingEntity to be true", el.isLivingEntity)
            assertNotNull("Expected LivingElementRegistry.of(${el::class.simpleName}) to be non-null", LivingElementRegistry.of(el))
        }
    }

    @Test
    fun `all anchored Android living inspectors use header-only chrome and session undo`() {
        val root = repoRoot()
        val inspectors = listOf(
            "app/src/main/java/com/mobixournal/ui/ShapeEditorDialog.kt",
            "app/src/main/java/com/mobixournal/ui/PlotInspectorAnchor.kt",
            "app/src/main/java/com/mobixournal/ui/TableCellEditorDialog.kt",
            "app/src/main/java/com/mobixournal/ui/CircuitEditorDialog.kt",
            "app/src/main/java/com/mobixournal/ui/MathInspectorAnchor.kt",
            "app/src/main/java/com/mobixournal/ui/SplineInspectorAnchor.kt",
        )
        for (rel in inspectors) {
            val text = File(root, rel).readText()
            assertTrue("$rel must use LivingInspectorHeader", text.contains("LivingInspectorHeader("))
            assertTrue("$rel must use rememberLivingEditSession", text.contains("rememberLivingEditSession("))
        }
    }

    @Test
    fun `both shells wire all six living families`() {
        val root = repoRoot()
        val androidDispatch = File(root, "app/src/main/java/com/mobixournal/ui/LivingEditors.kt").readText()
        for (arm in listOf("TableCell", "Plot", "Circuit", "Shape", "MathBlock", "Spline")) {
            assertTrue("LivingEditors.kt missing LivingEditTarget.$arm", androidDispatch.contains("LivingEditTarget.$arm"))
        }

        val androidHosts = File(root, "app/src/main/java/com/mobixournal/ui/EditorRegions.kt").readText()
        for (host in listOf("PlotInspectorAnchor", "TableEditorHost", "MathInspectorAnchor", "ShapeEditorHost", "CircuitInspectorAnchor", "SplineInspectorAnchor")) {
            assertTrue("EditorRegions.kt missing $host", androidHosts.contains(host))
        }

        val desktopInspector = File(root, "desktop/src/main/java/com/mobixournal/desktop/tools/InspectorPanel.kt").readText()
        for (family in LivingElementFamily.entries) {
            assertTrue("InspectorPanel.kt missing LivingFamily.${family.name}", desktopInspector.contains("LivingFamily.${family.name}"))
        }
    }

    @Test
    fun `control sizing and stay-open color popover contract holds`() {
        val root = repoRoot()
        val tooltipDirs = listOf(
            File(root, "desktop/src/main/java/com/mobixournal/desktop/math"),
            File(root, "desktop/src/main/java/com/mobixournal/desktop/tools"),
        )
        val innerModifierTrap = Regex("""DesktopTooltipBox\((?![^\n]*modifier\s*=)[^\n]*\)\s*\{\s*Box\(\s*modifier\b""")
        for (dir in tooltipDirs) {
            dir.listFiles { f -> f.extension == "kt" }.orEmpty().forEach { file ->
                val text = file.readText()
                assertTrue(
                    "${file.name} passes weight/modifier inside DesktopTooltipBox instead of on DesktopTooltipBox itself",
                    !innerModifierTrap.containsMatchIn(text),
                )
            }
        }

        val desktopMath = File(root, "desktop/src/main/java/com/mobixournal/desktop/math/MathInspector.kt").readText()
        assertTrue("MathInspector.kt must use DesktopChromeGlyph alignment icons", desktopMath.contains("ALIGN_LEFT") && desktopMath.contains("ALIGN_H_CENTRE") && desktopMath.contains("ALIGN_RIGHT"))
        assertTrue("MathInspector.kt must not use L/C/R alignment letters", !Regex("""MathAlign\.LEFT\s*->\s*"L"""").containsMatchIn(desktopMath))
        assertTrue("MathInspector.kt must pass nullable backgroundColor, never 0x00000000", !desktopMath.contains("0x00000000"))

        val androidMath = File(root, "app/src/main/java/com/mobixournal/ui/MathInspectorAnchor.kt").readText()
        assertTrue("MathInspectorAnchor.kt must use typographic alignment icons", androidMath.contains("FormatAlignLeft") && androidMath.contains("FormatAlignCenter") && androidMath.contains("FormatAlignRight"))
        assertTrue("MathInspectorAnchor.kt must not use L/C/R alignment letters", !Regex("""MathAlign\.LEFT\s*->\s*"L"""").containsMatchIn(androidMath))
        assertTrue("MathInspectorAnchor.kt must not use CompactChip for paired Ink/Box fill slots", !androidMath.contains("ColorSlotVariant.CompactChip"))
        assertTrue("MathInspectorAnchor.kt must provide a decorationBox placeholder for BasicTextField", androidMath.contains("decorationBox"))
        assertTrue("MathInspectorAnchor.kt must left-align Size alongside Align (no Alignment.End)", !androidMath.contains("Alignment.End"))
        assertTrue("MathInspector.kt must left-align Size alongside Align (no Alignment.End)", !desktopMath.contains("Alignment.End"))

        val androidLatexDialog = File(root, "app/src/main/java/com/mobixournal/ui/LatexPalette.kt").readText()
        assertTrue("LatexPalette.kt must cap dialog width on tablets (usePlatformDefaultWidth = false)", androidLatexDialog.contains("usePlatformDefaultWidth = false") && androidLatexDialog.contains("widthIn(max ="))

        val invertedWidthOrder = Regex("""\.fillMaxWidth\([^)]*\)\s*\.widthIn\(""")
        for (srcRoot in listOf(File(root, "app/src/main/java"), File(root, "desktop/src/main/java"))) {
            srcRoot.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
                assertTrue(
                    "${file.name} calls .fillMaxWidth(...).widthIn(...), which ignores widthIn max — put .widthIn(...) first",
                    !invertedWidthOrder.containsMatchIn(file.readText()),
                )
            }
        }

        for (rel in listOf("desktop/src/main/java/com/mobixournal/desktop/tools/InspectorColours.kt", "app/src/main/java/com/mobixournal/ui/MobixColorSlot.kt")) {
            val text = File(root, rel).readText()
            assertTrue("$rel must guard dismiss with spec.allowOpacity", text.contains("spec.allowOpacity"))
            assertTrue("$rel must render Done button for stay-open popovers", text.contains("\"Done\""))
            assertTrue("$rel must track opacity slider via awaitEachGesture", text.contains("awaitEachGesture"))
            assertTrue("$rel must not stack detectTapGestures and detectDragGestures", !text.contains("detectDragGestures"))
        }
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
