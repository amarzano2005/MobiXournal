package com.mobixournal.desktop

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The window's light **is its shape**, never a box around it.
 *
 * The tablet keeps the rule by clipping a control before its indication (`ShapeFeedbackTest` in the app);
 * the window keeps the same rule the other way round — `hoverFill(shape)` and `hoverCapsule` draw the light
 * *with* the shape, so one background cannot cover more than the control it fills. Two things therefore have
 * to stay true here, and this test reads the sources for both:
 *
 * - a hover step is never asked for without a shape (`hoverFill()` would light the bounds);
 * - the light wears the **control's own corner**, never a rectangle, and a settings row draws no light at
 *   all: the control at its end answers the pointer, so a filled capsule around a line of settings was a
 *   mobile list item in a workspace window (`docs/interface-contract.md`, Settings rows).
 *
 * The step chevrons of the header's search field are pinned by name because they were the one interactive
 * control in the window with no answer to the pointer at all — the gap the shared rule found. On the flat
 * band the answer is the 4 dp control corner the field itself wears, never a capsule.
 */
class DesktopShapeFeedbackTest {

    @Test
    fun `a hover step is always drawn with a shape`() {
        val shapeless = sources()
            .filter { it.readText().contains("hoverFill()") }
            .map { it.relativeTo(root()).invariantSeparatorsPath }
        assertTrue(
            "hoverFill without a shape lights the bounds, not the control: $shapeless",
            shapeless.isEmpty(),
        )
    }

    /**
     * A settings row frames its keyboard focus and draws **nothing** for the pointer.
     *
     * The row used to paint the same 4 dp corner its focus ring wears, so a line of settings lit as a capsule
     * when the mouse crossed it — the mobile list-item answer, in a window whose rows are read top to bottom.
     * The control at the row's end is what answers the pointer; the ring is the keyboard's place.
     */
    @Test
    fun `a settings row frames the focus without lighting the pointer`() {
        val rect = sources()
            .filter { Regex("""hoverFill\(\s*RectangleShape""").containsMatchIn(it.readText()) }
            .map { it.relativeTo(root()).invariantSeparatorsPath }
            .filterNot { it == "shell/TabStrip.kt" }
        assertTrue("no hover lights the bounds as a rectangle: $rect", rect.isEmpty())
        val rows = File(root(), "settings/SettingsRows.kt").readText()
        val row = body(rows, "internal fun SettingsRow(")
        assertTrue(
            "a row paints no wash under the pointer: that reads as a mobile list item",
            !row.contains("hoverFill("),
        )
        assertTrue(
            "and keeps the focus ring at the 4 dp control corner",
            row.contains(
                "border(1.dp, if (focused && keyboard) DesktopTheme.accent else Color.Transparent, PropertyControlShape)",
            ),
        )
    }

    @Test
    fun `the search field's steps answer the pointer with their own shape`() {
        val header = File(root(), "shell/HeaderSearch.kt").readText()
        val body = body(header, "private fun SearchStepButton(")
        assertTrue("SearchStepButton is where the test expects it", body.isNotEmpty())
        assertTrue(
            "the step must light its own control corner, and had no hover answer at all before",
            body.contains("hoverFill(DesktopTheme.controlShape)"),
        )
    }

    @Test
    fun `desktop list menus follow A1 inset shape and muted shortcut rule`() {
        val listMenus = listOf(
            "shell/DesktopMenu.kt",
            "tools/ToolGroupPicker.kt",
            "tools/DesktopToolbarPickers.kt",
            "tools/DesktopToolbarInk.kt",
            "shell/LayersPanel.kt",
        )
        val accentShortcut = Regex("""color\s*=\s*DesktopTheme\.accent,\s*style\s*=\s*DesktopTheme\.numeric""")
        listMenus.forEach { rel ->
            val text = File(root(), rel).readText()
            assertTrue("$rel must use DesktopTheme.popupRowShape", text.contains("DesktopTheme.popupRowShape"))
            assertTrue(
                "$rel must render menu shortcuts in muted ink, never DesktopTheme.accent",
                !accentShortcut.containsMatchIn(text),
            )
        }
    }

    /** Every Kotlin source of the window. */
    private fun sources(): List<File> = File(root(), "")
        .walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

    /** A top-level declaration's body: from its signature to the next `}` in the first column. */
    private fun body(source: String, signature: String): String {
        val start = source.indexOf(signature)
        if (start < 0) return ""
        val end = source.indexOf("\n}", start)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    /** `desktop/src/main/java/com/mobixournal/desktop`, found from wherever the test is run. */
    private fun root(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) {
                return File(dir, "desktop/src/main/java/com/mobixournal/desktop")
            }
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }
}
