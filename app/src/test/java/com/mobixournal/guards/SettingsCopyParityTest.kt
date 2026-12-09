package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One page, **one spelling**: the names the tablet's Settings list and the window's Settings index show must
 * be the same words, and the window must show the tablet's list minus the pages it cannot answer.
 *
 * Each shell keeps its own list — a page of controls is a different thing on a tablet and on a window — but
 * the pages that appear in *both* are the same subjects, and a reader who uses both shells finds them under
 * the same headings. Nothing enforced that: the icons are pinned by `SettingsGlyphParityTest` and
 * `DesktopSettingsGlyphTest`, while the names were free to drift one reword at a time.
 *
 * The tablet's list is [SettingsDestination] (eight pages in three groups, `SettingsDestinations.kt`), which
 * is what the reader sees; the window's is [DesktopSettingSection] in `SettingsSections.kt`.
 */
class SettingsCopyParityTest {

    @Test
    fun `the window lists the tablet's pages under the tablet's names`() {
        val tablet = destinations("app/src/main/java/com/mobixournal/ui/SettingsDestinations.kt")
        val window = sections("desktop/src/main/java/com/mobixournal/desktop/settings/SettingsSections.kt")

        // A parser that silently found nothing would make the comparison below vacuous.
        assertTrue("the tablet's page list did not parse: $tablet", tablet.size >= 8)
        assertTrue("the window's page list did not parse: $window", window.size >= 7)

        val missing = window.values.filter { it !in tablet.values }
        assertTrue("a window page has no tablet page of that name: $missing", missing.isEmpty())

        // Each page the window keeps is the same subject as the tablet's, so its sentence may differ but its
        // name may not; the order inside the groups is pinned by `SettingsOrganizationTest`.
        assertEquals(
            "the window lists a different set of pages",
            (tablet.values - FOCUS_MODE).toList(),
            window.values.toList(),
        )
    }

    @Test
    fun `the appearance row wears its entry's words`() {
        // The row moved out of its own page and kept a reworded copy of the title and subtitle, which then
        // drifted from the entry's. It draws the entry's now; this pins that it still does.
        val row = File(repoRoot(), "app/src/main/java/com/mobixournal/ui/AppearanceSection.kt").readText()
        assertTrue(
            "the Appearance row carries its own title/subtitle again instead of SettingsSection.APPEARANCE's",
            row.contains("title = SettingsSection.APPEARANCE.title") &&
                row.contains("subtitle = SettingsSection.APPEARANCE.summary"),
        )
    }

    /** The one page the tablet has and the window does not: the floating focus bar is a touch surface. */
    private val FOCUS_MODE = "Focus mode"

    /** `NAME(` on a line of its own, then the first one-string argument below it. */
    private fun sections(path: String): Map<String, String> =
        parse(path) { Regex("""^ {4}([A-Z][A-Z0-9_]*)\(""") }

    /** The tablet's pages name their title as `title = "..."` under the entry. */
    private fun destinations(path: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val lines = File(repoRoot(), path).readLines()
        var name: String? = null
        for (line in lines) {
            val opened = Regex("""^ {4}([A-Z][A-Z0-9_]*)\(""").find(line)?.groupValues?.get(1)
            if (opened != null) {
                name = opened
                continue
            }
            val titled = Regex("""^\s+title = "([^"]+)",$""").find(line)?.groupValues?.get(1)
            if (titled != null && name != null) {
                out[name] = titled
                name = null
            }
        }
        return out
    }

    private fun parse(path: String, entry: (String) -> Regex): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val lines = File(repoRoot(), path).readLines()
        var i = 0
        while (i < lines.size) {
            val name = entry(lines[i]).find(lines[i])?.groupValues?.get(1)
            if (name != null) {
                var k = i + 1
                while (k < lines.size && !Regex("""^\s+"[^"]+",$""").containsMatchIn(lines[k])) {
                    if (Regex("""^\s+[A-Z][A-Z0-9_]*\(""").containsMatchIn(lines[k])) break
                    k++
                }
                if (k < lines.size && Regex("""^\s+"[^"]+",$""").containsMatchIn(lines[k])) {
                    out[name] = Regex("\"([^\"]+)\"").find(lines[k])!!.groupValues[1]
                    i = k
                }
            }
            i++
        }
        return out
    }

    /** The repository root: the nearest ancestor that holds `AGENTS.md` and `docs/` (`CiCoverageTest`). */
    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }
}
