package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One rule for what a **dialog insertion** draws at, checked in the code that places it.
 *
 * A plot or a table inserted from a dialog has no press to read, so it takes the width the tool in hand
 * shows, verbatim: nothing is filtered and no pressure is remembered (`docs/stack.md`, one width source).
 * The rule lives in one function, `DrawingSurfaceView.nominalShapeWidthPt()`, so a call site that inlines
 * its own arithmetic — or quietly adds a floor of its own — is a second rule.
 *
 *  1. [graphInsertionsReadTheToolWidthAndNotAnInlinedOne]: neither graph insertion computes a width itself,
 *     and both read the one function.
 *  2. [theMenusTableReadsTheSameWidth]: the table placed from the menu passes it too, so the two dialog
 *     insertions cannot disagree.
 *  3. [theWidthSourceNamesEveryDialogInsertion]: `docs/stack.md` states the rule and names the insertions,
 *     so the decision survives the code that implements it.
 *  4. [theGraphPreviewDrawsAtTheWidthTheInsertionUses]: the graph dialog's live preview takes that same
 *     width, so the card cannot promise a thinner graph than the one it places (`docs/function-plots.md`).
 */
class DialogWidthGuardTest {

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }

    private fun read(relPath: String): String = File(repoRoot(), relPath).readText().replace("\r\n", "\n")

    /** The text of the function that starts at [signature], up to the next top-level `fun`. */
    private fun functionFrom(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("$signature is gone from the file this guard reads", start >= 0)
        val next = source.indexOf("\nfun ", start + signature.length)
        return source.substring(start, if (next < 0) source.length else next)
    }

    @Test
    fun `graph insertions read the tool width and not an inlined one`() {
        val plots = read("app/src/main/java/com/mobixournal/render/DrawingSurfacePlots.kt")
        assertFalse(
            "DrawingSurfacePlots.kt computes a dialog insertion's width itself; a dialog insertion has no " +
                "press to filter, so it reads nominalShapeWidthPt() (docs/stack.md, one width source)",
            plots.contains("baseWidthPt.toDouble()"),
        )
        for (signature in listOf(
            "fun DrawingSurfaceView.insertMultiPlot(",
            "fun DrawingSurfaceView.insertPlotElement(",
        )) {
            val body = functionFrom(plots, signature)
            assertTrue(
                "$signature must take its stroke width from nominalShapeWidthPt(), the one expression of the rule",
                body.contains("nominalShapeWidthPt()"),
            )
        }
    }

    @Test
    fun `the menus table reads the same width`() {
        val strokes = read("app/src/main/java/com/mobixournal/render/DrawingSurfaceStrokes.kt")
        val table = functionFrom(strokes, "fun DrawingSurfaceView.insertTable(")
        assertTrue(
            "insertTable must pass nominalShapeWidthPt() as the border width, so a table and a plot " +
                "inserted from a menu come out at the same setting",
            table.contains("borderWidth = nominalShapeWidthPt()"),
        )
    }

    @Test
    fun `the graph preview draws at the width the insertion uses`() {
        val preview = read("app/src/main/java/com/mobixournal/ui/GraphDialogPreview.kt")
        assertFalse(
            "GraphDialogPreview.kt draws at a width of its own; the preview takes the width the insertion " +
                "uses, so a card never promises a thinner graph than the one placed (docs/function-plots.md)",
            preview.contains("strokeWidthPt = 1.0"),
        )
        for (signature in listOf("fun FunctionPlotPreviewBox(", "fun DialogPreviewColumn(")) {
            val params = functionFrom(preview, signature).substringBefore(") {")
            assertTrue(
                "$signature must take the placement's width as a required strokeWidthPt: Double, with no " +
                    "default to hide a caller that forgets it",
                params.contains("strokeWidthPt: Double") && !params.contains("strokeWidthPt: Double ="),
            )
        }
        assertTrue(
            "FunctionPlotPreviewBox must draw the element at its strokeWidthPt, not at a constant",
            functionFrom(preview, "fun FunctionPlotPreviewBox(").contains("strokeWidthPt = strokeWidthPt"),
        )
        val overlays = read("app/src/main/java/com/mobixournal/ui/EditorOverlays.kt")
        assertTrue(
            "EditorOverlays must hand the graph dialog ui.width, the number insertPlotElement draws at",
            overlays.contains("strokeWidthPt = ui.width.toDouble()"),
        )
    }

    @Test
    fun `the width source names every dialog insertion`() {
        val stack = read("docs/stack.md")
        assertTrue(
            "docs/stack.md must state that a dialog insertion reads no pressure",
            stack.contains("no pressure is read"),
        )
        for (name in listOf("insertPlotElement", "insertMultiPlot", "insertTable")) {
            assertTrue(
                "docs/stack.md's one width source must name $name, so the rule lists every insertion it covers",
                stack.contains(name),
            )
        }
    }
}
