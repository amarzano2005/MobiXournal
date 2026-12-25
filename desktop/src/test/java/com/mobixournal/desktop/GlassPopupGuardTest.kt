package com.mobixournal.desktop

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** All native popup windows use the shared immediate desktop presentation and input policy. */
class GlassPopupGuardTest {

    /** The pointer's tooltip readout, and `GlassPopup`'s own window: where raw `Popup(` may live. */
    private val allowedRawPopups = setOf("DesktopTooltip.kt", "ToolStrips.kt", "GlassMotion.kt")

    private fun sources(): List<File> = File("src/main/java/com/mobixournal/desktop")
        .walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

    @Test
    fun `every popup is opened through GlassPopup`() {
        val sources = sources()
        assertTrue("the desktop sources are where the test expects them", sources.isNotEmpty())

        // `GlassPopup(` itself contains the word, so the raw call is the one not preceded by `Glass`.
        val raw = Regex("""(?<!Glass)\bPopup\s*\(""")
        val offenders = sources
            .filter { raw.containsMatchIn(it.readText()) }
            .map { it.name }
            .filterNot { it in allowedRawPopups }
        assertTrue(
            "open native menus through GlassPopup: $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `native popup content is never scaled or faded inside its window`() {
        val helper = sources().first { it.readText().contains("internal fun GlassPopup(") }.readText()
        val start = helper.indexOf("internal fun GlassPopup(")
        val body = helper.substring(start, helper.indexOf("\n}", start))
        assertTrue("visibility must gate the actual window", body.contains("if (visible)"))
        assertTrue("the body must open a native Popup", body.contains("Popup(offset"))
        assertTrue("no transparent or undersized opening frame", !body.contains("glassSpring(") && !body.contains("GlassPresence("))
    }

    @Test
    fun `no GlassPresence wrapper surrounds a native GlassPopup`() {
        val offenders = mutableListOf<String>()
        val call = Regex("""\bGlassPresence\s*(?:\([^)]*\))?\s*\{""")
        for (file in sources()) {
            val text = file.readText()
            call.findAll(text).forEach { match ->
                val body = blockBody(text, match.range.last)
                if (body.contains("GlassPopup(") || body.contains("ToolGroupPicker(") || body.contains("FigureKindPicker(") || body.contains("CircuitKindPicker(")) {
                    offenders += file.name
                }
            }
        }
        assertTrue(
            "GlassPopup dismisses immediately; remove dead GlassPresence exit holds around: $offenders",
            offenders.isEmpty(),
        )
    }

    private fun blockBody(text: String, openBrace: Int): String {
        var depth = 1
        var at = openBrace + 1
        while (at < text.length && depth > 0) {
            when (text[at++]) {
                '{' -> depth++
                '}' -> depth--
            }
        }
        return text.substring(openBrace + 1, (at - 1).coerceAtLeast(openBrace + 1))
    }
}
