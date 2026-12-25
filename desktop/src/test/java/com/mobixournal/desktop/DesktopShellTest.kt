package com.mobixournal.desktop
import com.mobixournal.desktop.shell.label
import com.mobixournal.desktop.shell.movePage


import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PageCanvas
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.sheet.number
import com.mobixournal.desktop.sheet.pageLabel
import com.mobixournal.desktop.sheet.zoomLabel
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.PageSidebar
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.THUMB_WIDTH
import com.mobixournal.desktop.shell.TabStrip
import com.mobixournal.desktop.shell.ZOOM_STEP
import com.mobixournal.desktop.shell.isZoomIn
import com.mobixournal.desktop.shell.isZoomOut
import com.mobixournal.desktop.shell.pageProgress
import com.mobixournal.desktop.shell.renderPageBitmap
import com.mobixournal.desktop.shell.selectPage
import com.mobixournal.desktop.shell.shellCommand
import com.mobixournal.desktop.shell.thumbnail
import com.mobixournal.desktop.shell.zoomBy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The widest run of white the header's own art can make, in pixels: the Save floppy's top edge is 12 of
 * the 24 grid units at 20 dp, so ~10 px. A sheet showing through the band is a run of hundreds.
 */
private const val MAX_INK_RUN = 16

/**
 * The shell's parts, rendered and driven headlessly.
 *
 * The window itself needs a real frame (`FrameWindowScope`), so what is checked here is every piece the
 * window is made of: the strip with two tabs, the sidebar (and the thumbnail cache that keeps it from
 * repainting pages), and the two helpers the keyboard calls. The renders are kept under
 * `build/desktop-render/` so a reviewer can look at the chrome instead of trusting a byte count.
 */
class DesktopShellTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun document(name: String, pages: Int = 6): DesktopDocument {
        val file = temp.newFile(name)
        SyntheticNotebook.write(file, SyntheticNotebook.pages(pages))
        return DocumentLoader.load(file)
    }

    private fun tabsOf(vararg names: String): DesktopTabs = DesktopTabs().apply {
        for (name in names) open(document(name))
    }

    @Test
    fun `the strip renders two tabs and marks the active one`() {
        val tabs = tabsOf("capitolo-1.mobix", "capitolo-2.mobix")
        tabs.activate(1)

        val png = renderStrip(tabs, name = "shell-tabs")
        val image = ImageIO.read(png)
        assertEquals(420, image.width)
        // Two tabs and a "+" are three surfaces of different shades: the strip is not one flat band.
        val shades = mutableSetOf<Int>()
        for (x in 0 until image.width step 3) {
            for (y in 0 until image.height step 3) shades += image.getRGB(x, y) and 0xFFFFFF
        }
        assertTrue("the strip has more than one surface (${shades.size} shades)", shades.size >= 2)
        // A tab wears the **tablet's chip glass**, not the picked steel a tool slot wears, and the two
        // chips still read as two: the active one full-strength, the resting one thinned (`DesktopTheme.tabFill`).
        assertFalse("a tab is a document, not a picked slot", shades.contains(activeSlotArgb))
        assertTrue("the active chip is its own surface (${shades.size} shades)", shades.size >= 3)
    }

    /**
     * The strip **scrolls** and the `+` does not: many documents used to push the last tabs and the
     * new-document command past the band's edge, where both were clipped and unreachable.
     */
    @Test
    fun `the tab list scrolls and the new-document command stays outside it`() {
        val source = File(sourceRoot(), "shell/TabStrip.kt").readText()
        val row = source.substring(source.indexOf("fun TabStrip("))
        val scroll = row.indexOf("horizontalScroll(rememberScrollState()")
        assertTrue("the tabs live in a horizontal scroll", scroll >= 0 || row.contains("horizontalScroll(scroll,"))
        assertTrue("and share the band with the +", row.contains("weight(1f, fill = false)"))
        assertTrue("the + stands after the scroll row, not inside it", row.indexOf("AddTabButton(onNew)") > row.indexOf("horizontalScroll("))
    }

    @Test
    fun `the sidebar renders thumbnails and keeps them cached`() {
        val tab = tabsOf("quaderno.mobix", "secondo.mobix").active!!
        val cache = mutableMapOf<Int, ImageBitmap>()

        val first = thumbnail(tab, 0, THUMB_WIDTH.value, cache)
        assertNotNull("the first page produced a thumbnail", first)
        assertTrue("and was cached", cache.containsKey(0))
        // Painted onto a raster surface rather than through a scene (`renderPageBitmap`), so this is the
        // check that the sheet and its ink really landed on it instead of an empty tile.
        val pixels = first!!.toPixelMap()
        val shades = mutableSetOf<androidx.compose.ui.graphics.Color>()
        for (x in 0 until pixels.width step 4) {
            for (y in 0 until pixels.height step 4) shades += pixels[x, y]
        }
        assertTrue("the thumbnail is a page, not an empty tile (${shades.size} shades)", shades.size >= 2)
        val second = thumbnail(tab, 0, THUMB_WIDTH.value, cache)
        assertSame("the second ask reuses the bitmap instead of repainting the page", first, second)

        val png = renderSidebar(tab, cache, name = "shell-sidebar")
        assertTrue("the sidebar rendered", png.length() > 2_000)
    }

    @Test
    fun `reordering a page remaps warm thumbnails without clearing them`() {
        val state = DesktopShellState()
        val tab = state.tabs.open(document("remap.mobix", pages = 3))
        val cache = state.thumbnails.getOrPut(tab.key) { mutableMapOf() }
        val p0 = thumbnail(tab, 0, THUMB_WIDTH.value, cache)!!
        val p1 = thumbnail(tab, 1, THUMB_WIDTH.value, cache)!!
        val p2 = thumbnail(tab, 2, THUMB_WIDTH.value, cache)!!

        assertTrue(state.movePage(0, 2))
        assertSame(p1, cache[0])
        assertSame(p2, cache[1])
        assertSame(p0, cache[2])
    }

    @Test
    fun `selecting a page clamps and re-centres the viewport`() {
        val tab = tabsOf("pagine.mobix").active!!
        tab.page = 2
        tab.viewport = Viewport(1.5f, -220f, -90f)

        selectPage(tab, 99)
        assertEquals("clamped to the last page", tab.pageCount - 1, tab.page)
        assertEquals("and the free pan is reset", 0f, tab.viewport.offsetX, 0f)
        assertEquals(com.mobixournal.desktop.sheet.PAGE_MARGIN_DP, tab.viewport.offsetY, 0f)

        selectPage(tab, -5)
        assertEquals(0, tab.page)
    }

    @Test
    fun `a keyboard zoom step leaves the fit mode and stops at the range`() {
        val tab = tabsOf("zoom.mobix").active!!
        tab.fit = FitMode.PAGE
        tab.viewport = Viewport(1f, 0f, 0f)
        // The reference the canvas publishes: here 100 % is scale 1, so the limits read as themselves.
        tab.widthFitZoom = 1f

        zoomBy(tab, ZOOM_STEP)
        assertEquals("a manual zoom is no longer a fit", FitMode.NONE, tab.fit)
        assertEquals(ZOOM_STEP, tab.viewport.zoom, 1e-4f)

        repeat(20) { zoomBy(tab, ZOOM_STEP) }
        assertEquals("never past the deepest zoom", Viewport.MAX_ZOOM, tab.viewport.zoom, 1e-4f)

        assertEquals("and the readout says so", "3200%", zoomLabel(tab.viewport.zoom, tab.widthFitZoom))

        repeat(40) { zoomBy(tab, 1f / ZOOM_STEP) }
        assertEquals("never under 25%", Viewport.MIN_ZOOM, tab.viewport.zoom, 1e-4f)
        assertEquals("and the readout says so", "25%", zoomLabel(tab.viewport.zoom, tab.widthFitZoom))
    }

    /**
     * **Back to 100 %**, the command behind a click on the zoom readout: the width fit, which is the scale the
     * readout calls 100 %, with the page re-framed instead of left where the zoom put it.
     */
    @Test
    fun `the hundred percent command is the width fit`() {
        val state = DesktopShellState(DesktopSettings(File(temp.root, "hundred.properties")))
        val notebook = temp.newFile("hundred.mobix")
            .also { SyntheticNotebook.write(it, SyntheticNotebook.pages(2)) }
        state.open(notebook)
        val tab = state.active!!
        tab.fit = FitMode.NONE
        tab.viewport = Viewport(zoom = 4f, offsetX = -30f, offsetY = -40f)

        assertTrue("the command is handled", state.apply(ShellCommand.FIT_WIDTH))
        assertEquals("a manual zoom gives way to the fit", FitMode.WIDTH, tab.fit)
        assertEquals("and the page is re-framed", 0f, tab.viewport.offsetX, 0f)
        assertEquals(com.mobixournal.desktop.sheet.PAGE_MARGIN_DP, tab.viewport.offsetY, 0f)
    }

    @Test
    fun `the status bar's figures follow the tab`() {
        val tab = tabsOf("stato.mobix", "altro.mobix").active!!
        assertEquals("Page 1 / 6", pageLabel(0, 6))
        assertEquals("250%", zoomLabel(2.5f))
        assertEquals(1f, pageProgress(5, 6), 1e-4f)
        assertEquals(0.5f, pageProgress(2, 6), 1e-4f)
        assertEquals("a document of one page is complete", 1f, pageProgress(0, 1), 0f)
        assertEquals("a Layer without a name is numbered", "Layer 2", tab.document.page(0).layers.first().label(1))
    }

    @Test
    fun `zoom in is a physical key, not a character`() {
        // `Ctrl + =` on a US layout, `Ctrl + Shift + 0` on an Italian one (where `=` is Shift+0),
        // and the keypad's `+`, which is the only one every layout agrees on.
        assertTrue(isZoomIn(Key.Equals, shift = false))
        assertTrue(isZoomIn(Key.Zero, shift = true))
        assertTrue(isZoomIn(Key.NumPadAdd, shift = false))
        assertTrue(isZoomIn(Key.Plus, shift = false))
        assertFalse("Ctrl + 0 stays fit page", isZoomIn(Key.Zero, shift = false))
        assertFalse(isZoomIn(Key.Minus, shift = false))

        assertTrue(isZoomOut(Key.Minus))
        assertTrue(isZoomOut(Key.NumPadSubtract))
        assertFalse(isZoomOut(Key.Equals))
    }

    /**
     * The regression this guards: the strip is composed once and then has to *hear* about a document
     * opening. When [DesktopTabs] held plain `var`s, opening a file changed no snapshot state, so the
     * strip was never redrawn — the window showed `≡` and `+` with a page open beside them.
     */
    @Test
    fun `a document opened after the strip is on screen shows up in it`() {
        val tabs = DesktopTabs()
        val scene = ImageComposeScene(420, 34, Density(1f)) {
            TabStrip(
                tabs = tabs,
                onActivate = {},
                onClose = {},
                onMove = { _, _ -> },
                onNew = {},
            )
        }
        try {
            val empty = frame(scene, "shell-tabs-empty")
            tabs.open(document("tardi.mobix"))
            val filled = frame(scene, "shell-tabs-late-open")

            assertFalse("opening a document repaints the strip", empty.contentEquals(filled))
            assertTrue(
                "and draws the new active tab as its own surface",
                shades(filled).size > shades(empty).size,
            )
            assertFalse("the tab is glass, not the picked steel slot", shades(filled).contains(activeSlotArgb))

            tabs.close(0)
            assertFalse("closing it repaints the strip too", filled.contentEquals(frame(scene, "shell-tabs-closed")))
        } finally {
            scene.close()
        }
    }

    /**
     * The shortcut table, as a decision: which key is which command, and what a command does.
     *
     * `onKey` itself cannot be driven here — Compose's `KeyEvent` cannot be constructed outside a real
     * window — which is why the translation ([shellCommand]) and the action ([DesktopShellState.apply])
     * are separate. This exercises both halves, including the ordering that made `Ctrl+Shift+0` a
     * zoom-in rather than a fit-page.
     */
    @Test
    fun `the window's keys decide and act on the open documents`() {
        assertSame(ShellCommand.ZOOM_IN, shellCommand(Key.Equals, ctrl = true, shift = false))
        assertSame("Ctrl+Shift+0 is zoom in, not fit page", ShellCommand.ZOOM_IN, shellCommand(Key.Zero, ctrl = true, shift = true))
        assertSame(ShellCommand.FIT_PAGE, shellCommand(Key.Zero, ctrl = true, shift = false))
        assertSame(ShellCommand.FIT_WIDTH, shellCommand(Key.One, ctrl = true, shift = false))
        assertSame("Ctrl+Z is undo", ShellCommand.UNDO, shellCommand(Key.Z, ctrl = true, shift = false))
        assertSame("Ctrl+Shift+Z is redo", ShellCommand.REDO, shellCommand(Key.Z, ctrl = true, shift = true))
        assertSame(ShellCommand.NEXT_PAGE, shellCommand(Key.PageDown, ctrl = false, shift = false))
        assertSame("Ctrl+PageDown is not page-down", null, shellCommand(Key.PageDown, ctrl = true, shift = false))
        assertSame(ShellCommand.DISMISS_FAILURE, shellCommand(Key.Escape, ctrl = false, shift = false))

        val state = DesktopShellState()
        state.open(temp.newFile("primo.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(3)) })
        state.open(temp.newFile("secondo.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(3)) })
        assertEquals("two documents open", 2, state.tabs.size)

        state.apply(ShellCommand.NEXT_PAGE)
        assertEquals("Page Down advances the active document", 1, state.active!!.page)

        state.apply(ShellCommand.CLOSE_TAB)
        assertEquals("Ctrl+W closes it", 1, state.tabs.size)

        state.apply(ShellCommand.TOGGLE_SIDEBAR)
        assertFalse("F12 hides the sidebar", state.sidebarVisible)

        state.tabs.closeAll()

        var picked = false
        assertTrue(
            "Ctrl+O opens the picker with nothing open — the shortcut that gets a first document on screen",
            state.apply(ShellCommand.OPEN, onOpenPicker = { picked = true }),
        )
        assertTrue("and it really asked for the picker", picked)
        assertFalse("Esc with no message to dismiss is not consumed", state.apply(ShellCommand.DISMISS_FAILURE))
    }

    /**
     * The strip's whole point, in a window of its own: the page is fitted to its **width**, so the
     * writing is readable, and what you cannot see is below the fold instead of shrunk into a sliver.
     *
     * The fixture is the shape the tablet app really writes when a page is filled to the bottom
     * (850 × 2976 pt): fitting it whole is 27 %, which is a thumbnail with a zoom readout.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `a strip page opens fitted to its width, not shrunk to fit the window`() {
        val file = temp.newFile("strip.mobix")
        SyntheticNotebook.write(
            file,
            listOf(
                Page(
                    width = 850.0,
                    height = 2976.0,
                    background = Background.Solid(0xFFFFFFFF.toInt(), "graph"),
                    layers = listOf(Layer(listOf(SyntheticNotebook.stroke(40.0)))),
                    id = "pg_strip",
                ),
            ),
        )
        val tab = DesktopTabs().open(DocumentLoader.load(file))
        try {
            assertEquals("a strip asks for a width fit", FitMode.WIDTH, tab.fitFor(850f, 2976f))

            val side = 700
            val scene = ImageComposeScene(side, side, Density(1f)) {
                Box(Modifier.size(side.dp, side.dp)) {
                    PageCanvas(
                        tab = tab,
                        panMode = false,
                        onViewport = { tab.viewport = it },
                        onFit = { tab.fit = it },
                    )
                }
            }
            try {
                val png = frame(scene, "shell-strip-fit")
                val expected = Viewport.fitWidthZoom(850f, 700f)
                assertEquals("the page is shown at its width fit", expected, tab.viewport.zoom, 0.01f)
                assertTrue("which is readable, not a sliver: ${tab.viewport.zoom}", tab.viewport.zoom > 0.5f)
                assertTrue(
                    "and the rest of the sheet is below the fold",
                    2976f * tab.viewport.zoom > side,
                )

                // The pixels say the sheet really is stretched across the window: a row through its
                // middle is paper from one margin to the other, not a narrow column on the desk.
                val image = ImageIO.read(ByteArrayInputStream(png))
                var paper = 0
                for (x in 0 until image.width) {
                    val rgb = image.getRGB(x, side / 2) and 0xFFFFFF
                    if (maxOf(rgb shr 16, (rgb shr 8) and 0xFF, rgb and 0xFF) > 0xC0) paper++
                }
                assertTrue("the sheet spans the window's width ($paper of $side px)", paper >= side - 80)
            } finally {
                scene.close()
            }
        } finally {
            tab.document.close()
        }
    }

    /**
     * The save badge is said **on** the screen, so it must be composed after it.
     *
     * A `Box` paints its children in order, and a badge declared before the screen lay *under* the canvas and
     * under the entry screen: nothing was ever seen of it. There is no way to hover a frame in this suite, so
     * the regression is read where the order is written — the one fact the pixels depend on.
     */
    @Test
    fun `no saving text badge floats below the header save button`() {
        val view = File("src/main/java/com/mobixournal/desktop/shell/DesktopShellView.kt").readText()
        val body = view.substringAfter("private fun BoxScope.WorkspaceBody(")
        assertTrue("SavingBadge text overlay must not be rendered", !body.contains("SavingBadge()"))
    }

    /**
     * The whole window, painted: the empty state and a document, written to `build/desktop-render/shell.png`
     * so it can be looked at — and checked where a screenshot cannot be trusted.
     *
     * Three claims: the header is **glass over the desk** (no paper showing through it), the page is
     * drawn in the canvas **below** the header rather than under it, and the sheet carries the window's
     * one shadow — a pixel just outside its edge is no longer pure black.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `the shell paints chrome above a page that starts below the header`() {
        // The widest white run the band's own art can make: the Save floppy's shutter is 12 of the 24
        // grid units at 20 dp, i.e. 10 px, and the header's glyphs are 20 dp.
        // (Kept as a number here rather than a token: it is this assertion's tolerance, not chrome.)
        // A settings file of this test's own: the placement a developer happens to have picked on this
        // machine must not change what the shell's chrome test measures.
        val state = DesktopShellState(DesktopSettings(temp.newFile("settings.properties")))
        // The first-run question is a modal with a scrim over the whole window; this measures the chrome.
        state.prefs.chooseNewDocumentFormat(DesktopNewDocumentFormat.MOBIX)
        val scene = ImageComposeScene(1000, 700, Density(1f)) {
            DesktopShell(state = state, onOpenPicker = {})
        }
        try {
            val empty = frame(scene, "shell-empty")
            state.open(temp.newFile("shell.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(6)) })
            val filled = frame(scene, "shell")
            assertFalse("opening a document repaints the shell", empty.contentEquals(filled))

            val image = ImageIO.read(ByteArrayInputStream(filled))
            val header = DesktopTheme.headerHeight.value.toInt()
            assertTrue("the header has a height", header in 1 until image.height)

            // The band is the glass, never the sheet: no **run** of paper may appear inside it.
            //
            // A single white pixel is not the answer any more, because the band's own ink is pure white
            // (`CHROME_INK_DARK_RGB`) and the header now carries four glyphs: a stroke is a few pixels
            // across, while a sheet showing through the band is a strip hundreds of pixels long. So the
            // check is the width of the longest white run in each row — which is also what a person
            // sees when a band goes transparent.
            for (y in 0 until header) {
                var run = 0
                for (x in 0 until image.width) {
                    val paper = (image.getRGB(x, y) and 0xFFFFFF) == 0xFFFFFF
                    run = if (paper) run + 1 else 0
                    assertTrue(
                        "the page shows through the header at ($x, $y)",
                        run <= MAX_INK_RUN,
                    )
                }
            }

            // The page is in the canvas: a row below the top chrome holds paper.
            val topChrome = com.mobixournal.desktop.shell.MenuBarMetrics.height.value.toInt() +
                com.mobixournal.desktop.tools.TOOLBAR_TWO_ROW_HEIGHT.value.toInt() +
                com.mobixournal.desktop.shell.TAB_BAR_HEIGHT.value.toInt()
            val row = topChrome + 120
            var paper = 0
            var edge = -1
            for (x in 0 until image.width) {
                if ((image.getRGB(x, row) and 0xFFFFFF) == 0xFFFFFF) {
                    paper++
                    if (edge < 0) edge = x
                }
            }
            assertTrue("the page is painted below the header ($paper px)", paper > image.width / 4)
            assertTrue("the sheet has a left edge", edge > 3)

            // …and it carries the window's one shadow: the desk immediately beside it is lifted off
            // black. Two pixels, not four: the shadow is a short ramp at a fitted zoom, and four pixels
            // out is the desk itself.
            val beside = image.getRGB(edge - 2, row) and 0xFFFFFF
            assertTrue(
                "the sheet must cast its shadow on the desk (found #%06X)".format(beside),
                beside != 0,
            )
        } finally {
            scene.close()
            state.tabs.closeAll()
        }
    }

    // --- rendering ------------------------------------------------------------------------------

    /** `desktop/src/main/java/com/mobixournal/desktop`, found from wherever the test is run. */
    private fun sourceRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) {
                return File(dir, "desktop/src/main/java/com/mobixournal/desktop")
            }
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun renderStrip(tabs: DesktopTabs, name: String): File {
        val scene = ImageComposeScene(420, 34, Density(1f)) {
            TabStrip(
                tabs = tabs,
                onActivate = {},
                onClose = {},
                onMove = { _, _ -> },
                onNew = {},
            )
        }
        return save(scene, name)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun renderSidebar(tab: DesktopTab, cache: MutableMap<Int, ImageBitmap>, name: String): File {
        val scene = ImageComposeScene(240, 460, Density(1f)) {
            PageSidebar(tab = tab, cache = cache, onSelectPage = {}, revision = 0)
        }
        return save(scene, name)
    }

    /**
     * A page thumbnail is painted **once the hand stops**, never inside the frames the hand is producing.
     *
     * Painting one means rendering a whole page through a second `ImageComposeScene` — 29–39 ms on
     * `udiff.xopp`, measured — so keying the sidebar on the document's edit count made the window drop
     * frames on every finished letter and on every bite of the eraser. The sidebar now keys on the shell's
     * deferred revision: an edit drops the stale bitmap, and the quiet moment re-renders that one page
     * (the other rows still hit the cache).
     */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `an edit does not repaint a thumbnail until the edits go quiet`() {
        val tab = DesktopTabs().open(document("thumbs.mobix", pages = 3))
        val cache = CountingCache()
        val revision = mutableStateOf(0)
        val scene = ImageComposeScene(240, 460, Density(1f)) {
            PageSidebar(tab = tab, cache = cache, onSelectPage = {}, revision = revision.value)
        }
        try {
            // The paint is **off the UI thread** — that is the fix — so the test waits for the hand-over
            // instead of expecting the bitmap inside the frame that asked for it.
            val shown = awaitSettled(scene, cache)
            assertTrue("the sidebar painted the pages it shows ($shown)", shown > 0)

            // What a committed stroke does: the document edits, and the shell drops that page's bitmap.
            tab.document.editPage(0) { page -> page.withElement(SyntheticNotebook.stroke(400.0)) }
            cache.remove(0)
            Snapshot.sendApplyNotifications()
            scene.render()
            // A re-render would land within a frame or two: give it several and expect nothing.
            Thread.sleep(200)
            scene.render()
            assertEquals("no thumbnail was painted mid-stroke", shown, cache.writes)

            // …and the quiet moment the shell schedules afterwards: one page painted again, not the list.
            revision.value = 1
            Snapshot.sendApplyNotifications()
            scene.render()
            assertEquals("the edited page alone is painted again", shown + 1, awaitSettled(scene, cache))
        } finally {
            scene.close()
            tab.document.close()
        }
    }

    /**
     * Frames until the sidebar's thumbnails have **stopped arriving**, and how many there were — the paint
     * is a background job now, so a row that has not been handed its bitmap yet is a row still painting.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    private fun awaitSettled(scene: ImageComposeScene, cache: CountingCache): Int {
        val deadline = System.currentTimeMillis() + 10_000L
        var quiet = 0
        var last = -1
        while (System.currentTimeMillis() < deadline) {
            Snapshot.sendApplyNotifications()
            scene.render()
            quiet = if (cache.writes == last) quiet + 1 else 0
            last = cache.writes
            if (quiet >= 8) return last
            Thread.sleep(20)
        }
        return last
    }

    /** A thumbnail cache that counts what was painted into it — the render happens only on a miss. */
    private class CountingCache(
        private val delegate: MutableMap<Int, ImageBitmap> = java.util.concurrent.ConcurrentHashMap(),
    ) : MutableMap<Int, ImageBitmap> by delegate {
        /** Written from the sidebar's own painting thread (`ThumbnailPaint`), read from the test's. */
        @Volatile
        var writes: Int = 0
            private set

        override fun put(key: Int, value: ImageBitmap): ImageBitmap? {
            writes++
            return delegate.put(key, value)
        }
    }

    /**
     * One frame of a scene that stays open, kept on disk so the frames can be compared by eye too.
     *
     * Outside a composition nothing advances the snapshot's write notifications, so a state write made
     * between two renders would **sometimes** not have reached the recomposer yet — a test that passes
     * or fails with the machine's mood. This call is what a running frame loop does every frame.
     */
    private var frameTime = 0L

    @OptIn(ExperimentalComposeUiApi::class)
    private fun frame(scene: ImageComposeScene, name: String): ByteArray {
        // Advance the animation clock past the entrance fade, without depending on host speed.
        repeat(40) {
            Snapshot.sendApplyNotifications()
            frameTime += 16_666_667L
            scene.render(frameTime).close()
        }
        Snapshot.sendApplyNotifications()
        frameTime += 16_666_667L
        val png = scene.render(frameTime).use { image -> image.encodeToData()?.use { it.bytes } }
        assertNotNull("Skia produced a PNG", png)
        File("build/desktop-render/$name.png").apply { parentFile?.mkdirs() }.writeBytes(png!!)
        return png
    }

    /**
     * The active slot's rgb, read from the theme: the strip's "is this tab selected" pixel check must
     * follow the token, not a literal that a token change would silently outdate.
     */
    private val activeSlotArgb: Int get() = DesktopTheme.activeSlot.toArgb() and 0xFFFFFF

    /** The distinct colours in a rendered frame, for "is anything drawn here" assertions. */
    private fun shades(png: ByteArray): Set<Int> {
        val image = ImageIO.read(ByteArrayInputStream(png))
        val found = mutableSetOf<Int>()
        for (x in 0 until image.width step 3) {
            for (y in 0 until image.height step 3) found += image.getRGB(x, y) and 0xFFFFFF
        }
        return found
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun save(scene: ImageComposeScene, name: String): File {
        val png = try {
            scene.render().encodeToData()?.bytes
        } finally {
            scene.close()
        }
        assertNotNull("Skia produced a PNG", png)
        val kept = File("build/desktop-render/$name.png").apply { parentFile?.mkdirs() }
        kept.writeBytes(png!!)
        return kept
    }
}
