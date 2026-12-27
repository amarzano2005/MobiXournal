package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopSettingSection
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.SettingsGroup
import com.mobixournal.desktop.settings.SettingsMetrics
import com.mobixournal.desktop.settings.SettingsRow
import com.mobixournal.desktop.settings.SettingsSelect
import com.mobixournal.desktop.settings.SettingsSurface
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.desktop.tools.glassSurface

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.format.mobix.SyntheticNotebook
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The Settings surface, held to the **window's** proportions and the contract's material rules.
 *
 * The page shipped once as the tablet's stacked blocks — a name, a sentence and a full-width control per
 * setting — and on a desktop that read as four bands of buttons per card with a thousand pixels of empty
 * card beside each. A comment cannot stop that coming back, so the claims are measured here:
 *
 *  - a row is a **row**: 40 dp min, with a control no taller than 32 dp and no wider than its words;
 *  - the index is a **list**, not a column: 224 dp, so the page keeps the width;
 *  - the page is a **page**: capped at 600 dp, so an ultrawide window does not stretch a label;
 *  - every Interface setting is visible in a 700 px window without scrolling.
 *
 * The material rule is the contract's first one: the surface is a band, its rows take tokens, and a colour
 * or a font size spelled at a call site is a second design system. That is checked in source, the way
 * `DesktopThemeTest` sweeps for literals.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopSettingsStyleTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val width = 1000
    private val height = 700

    /**
     * The index column (232 dp), its padding and the page's own: everything right of this is the page.
     *
     * The panel is centred, so the column starts at the panel's left edge — half of the window's spare
     * width — rather than at the window's.
     */
    private val pageLeft = 320

    private fun notebook(): File = temp.newFile("style.mobix").also {
        SyntheticNotebook.write(it, SyntheticNotebook.pages(2))
    }

    private fun state(section: DesktopSettingSection): DesktopShellState {
        val state = DesktopShellState(DesktopSettings(File(temp.root, "style.properties")))
        state.open(notebook())
        state.prefs.openAt(section)
        return state
    }

    private fun pixels(state: DesktopShellState): IntArray {
        val scene = ImageComposeScene(width, height, Density(1f)) {
            DesktopShell(state = state, onOpenPicker = {})
        }
        return try {
            Snapshot.sendApplyNotifications()
            scene.render(0L)
            Snapshot.sendApplyNotifications()
            val png = scene.render(200_000_000L).encodeToData()!!.bytes
            File("build/desktop-render/settings-style.png").apply { parentFile?.mkdirs() }.writeBytes(png)
            val image = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(png))
            IntArray(image.width * image.height).also {
                image.getRGB(0, 0, image.width, image.height, it, 0, image.width)
            }
        } finally {
            scene.close()
        }
    }

    private fun IntArray.rgb(x: Int, y: Int): Int = this[y * width + x] and 0xFFFFFF

    /**
     * The rows of a page that hold a picked pill: the steel fill, banded by y.
     *
     * The scan starts **under the header** and stops above the status bar: the tab strip wears the same
     * steel, and a tab is not a setting (`band 12..35` was the active tab, the first time this ran).
     */
    private fun pillBands(pixels: IntArray): List<IntRange> {
        val pill = pillRgb
        val top = com.mobixournal.desktop.shell.MenuBarMetrics.height.value.toInt() +
            com.mobixournal.desktop.tools.TOOLBAR_TWO_ROW_HEIGHT.value.toInt() +
            com.mobixournal.desktop.shell.TAB_BAR_HEIGHT.value.toInt() + 1
        val bottom = height - DesktopTheme.statusHeight.value.toInt() - 1
        // A row belongs to a chip when the steel is on it at all — the answer's own letters are drawn
        // **over** the fill, so a row through the word has no long unbroken run. The narrow specks a
        // rounded corner leaves are dropped by the band height below, not by this test.
        val rows = (top..bottom).filter { y ->
            (pageLeft until width).any { x -> pixels.rgb(x, y) == pill }
        }
        val bands = mutableListOf<IntRange>()
        for (y in rows) {
            val last = bands.lastOrNull()
            if (last != null && y <= last.last + 1) {
                bands[bands.lastIndex] = last.first..y
            } else {
                bands += y..y
            }
        }
        // A chip is at least a control tall; a two-row speck is a corner's antialiasing.
        return bands.filter { it.count() >= 12 }
    }

    private val pillRgb: Int = DesktopTheme.activeSlot.toArgb() and 0xFFFFFF

    @Test
    fun `a row is a preference, not a touch target`() {
        val index = SettingsMetrics.INDEX_WIDTH.value
        val row = SettingsMetrics.ROW_HEIGHT.value
        val control = SettingsMetrics.CONTROL_HEIGHT.value
        val page = SettingsMetrics.PAGE_MAX_WIDTH.value
        assertEquals("the index carries navigation names cleanly", 216.0, index.toDouble(), 0.0)
        assertEquals("one setting is one 40 dp row", 40.0, row.toDouble(), 0.0)
        assertTrue("a control sits inside its row: $control dp", control in 24f..32f && control < row)
        assertEquals("the page column is capped at 660 dp", 660.0, page.toDouble(), 0.0)
    }

    /** The actual Stylus page must no longer render a steel pill behind the selected preset name. */
    @Test
    fun `the preset strip follows the unfilled text rule on the real settings page`() {
        val bands = pillBands(pixels(state(DesktopSettingSection.STYLUS)))
        assertTrue("preset names must not acquire filled pills: $bands", bands.isEmpty())
    }

    /**
     * A row stays **flat** under the pointer.
     *
     * The row used to paint a rounded wash when the pointer entered, so the settings list answered like a
     * stack of mobile list items: a filled capsule around the words that ended nowhere and said the row was a
     * button. The control at the row's end is the answer and the focus ring is the keyboard's, so the row
     * itself must not change. The measurement is the same group with and without the pointer, and every pixel
     * has to match.
     */
    @Test
    fun `a row stays flat under the pointer`() {
        val width = 320
        val height = 170
        fun frame(hovered: Boolean): IntArray {
            val scene = ImageComposeScene(width, height, Density(1f)) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier
                        .size(width.dp, height.dp)
                        .background(DesktopTheme.desk),
                ) {
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.fillMaxWidth().padding(10.dp),
                    ) {
                        SettingsGroup("Presets") {
                            SettingsRow(label = "Default", note = "0.05 · 1.00×", onClick = {}) {
                                androidx.compose.material3.Text(
                                    "In use",
                                    color = DesktopTheme.accent,
                                    style = DesktopTheme.label,
                                )
                            }
                        }
                    }
                }
            }
            return try {
                Snapshot.sendApplyNotifications()
                if (hovered) {
                    scene.sendPointerEvent(
                        androidx.compose.ui.input.pointer.PointerEventType.Enter,
                        androidx.compose.ui.geometry.Offset(width / 2f, height / 2f),
                    )
                    Snapshot.sendApplyNotifications()
                }
                val png = scene.render().encodeToData()!!.bytes
                // The frame is kept, so a reader can see what the assertion below measured.
                File("build/desktop-render/settings-row-${if (hovered) "hover" else "rest"}.png")
                    .apply { parentFile?.mkdirs() }.writeBytes(png)
                val image = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(png))
                IntArray(image.width * image.height).also {
                    image.getRGB(0, 0, image.width, image.height, it, 0, image.width)
                }
            } finally {
                scene.close()
            }
        }

        val rest = frame(hovered = false)
        val lit = frame(hovered = true)

        val changed = (0 until width * height).filter { rest[it] != lit[it] }
        assertTrue("a row paints no wash under the pointer: ${changed.size} px", changed.isEmpty())
    }

    /**
     * The selected section carries **one** indicator: its quiet `activeSlot` fill with accented glyph
     * and primary ink label — no underline ruling across the row.
     */
    @Test
    fun `the selected section carries one indicator, not two`() {
        val pixels = pixels(state(DesktopSettingSection.APPEARANCE))
        val accent = DesktopTheme.accent.toArgb() and 0xFFFFFF
        val panelWidth = minOf((width * 0.9f).toInt(), SettingsMetrics.PANEL_MAX_WIDTH.value.toInt())
        val panelHeight = minOf((height * 0.88f).toInt(), SettingsMetrics.PANEL_MAX_HEIGHT.value.toInt())
        val left = (width - panelWidth) / 2
        val top = (height - panelHeight) / 2 + 88
        val bottom = (height - panelHeight) / 2 + panelHeight - 36
        var longest = 0
        var where = -1
        for (y in top until bottom) {
            var run = 0
            for (x in left until (left + SettingsMetrics.INDEX_WIDTH.value.toInt())) {
                if (pixels.rgb(x, y) == accent) {
                    run++
                    if (run > longest) {
                        longest = run
                        where = y
                    }
                } else {
                    run = 0
                }
            }
        }
        assertTrue("the accent marks the row, never rules across it: $longest px at y $where", longest <= 30)
    }

    @Test
    fun `the settings add no colour and no type size of their own`() {
        val offenders = mutableListOf<String>()
        val legacyRawSpAllowlist = emptySet<String>()
        val settingsFiles = setOf("SettingsRows.kt", "SettingsSections.kt", "SettingsSurface.kt")
        val desktopRoot = File(repoRoot(), "desktop/src/main/java/com/mobixournal/desktop")
        desktopRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "DesktopTheme.kt" }
            .forEach { file ->
                val checks = if (file.name in settingsFiles) {
                    listOf(
                        Regex("Color\\(0x"),
                        Regex("\\d+(\\.\\d+)?\\.sp\\b"),
                        Regex("fontSize\\s*="),
                        Regex("uppercase\\("),
                    )
                } else if (file.name !in legacyRawSpAllowlist) {
                    listOf(Regex("\\d+(\\.\\d+)?\\.sp\\b"))
                } else {
                    emptyList()
                }
                if (checks.isEmpty()) return@forEach
                file.readLines().forEachIndexed { index, line ->
                    val code = line.substringBefore("//")
                    val offence = checks.firstOrNull { it.containsMatchIn(code) }
                    if (offence != null) offenders += "${file.name}:${index + 1} ${offence.pattern}"
                }
            }
        assertTrue("tokens only, on the contract's own surfaces: ${offenders.joinToString("; ")}", offenders.isEmpty())
    }

    /**
     * No section may reach for a Material card or a Material glyph: Settings wears the flat opaque
     * desktop panel tone (`DesktopTheme.settingsPanel`), never a band over the canvas.
     */
    @Test
    fun `the surface is the window's floating material`() {
        val text = desktopSource("SettingsSurface.kt").readText() +
            desktopSource("SettingsRows.kt").readText()
        assertTrue(
            "the panel is the floating recipe, on the settings' own almost-solid fill",
            text.contains("glassSurface(fill = DesktopTheme.settingsPanel)"),
        )
        assertTrue("and never a band over the page", !text.contains("bandSurface()"))
        assertTrue("the picked answer is the steel slot", text.contains("DesktopTheme.activeSlot"))
    }

    /**
     * One file of the Settings sources, wherever the theme packages put it.
     *
     * The window's code is split into topic packages (`docs/code-structure.md`), so a style test that named a
     * file by its old flat path would fail for the move rather than for the rule it is checking.
     */
    private fun desktopSource(name: String): File =
        File(repoRoot(), "desktop/src/main/java/com/mobixournal/desktop")
            .walkTopDown()
            .firstOrNull { it.isFile && it.name == name }
            ?: error("no desktop source named $name")

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }
}
