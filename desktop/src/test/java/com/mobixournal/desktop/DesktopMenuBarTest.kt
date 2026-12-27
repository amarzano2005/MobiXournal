package com.mobixournal.desktop

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopFocusVisibilityState
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.NoDesktopIndication
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.shell.CustomTitleBarHandle
import com.mobixournal.desktop.shell.DesktopMenuBar
import com.mobixournal.desktop.shell.DesktopMenuBarActions
import com.mobixournal.desktop.shell.DesktopMenuBarState
import com.mobixournal.desktop.shell.DesktopMenuId
import com.mobixournal.desktop.shell.DesktopSearch
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.MenuBarDropdownPanel
import com.mobixournal.desktop.shell.MenuBarEntry
import com.mobixournal.desktop.shell.MenuBarMetrics
import com.mobixournal.desktop.shell.MenuMetrics
import com.mobixournal.desktop.shell.PageMenuActions
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.TitleBarChromeTracker
import com.mobixournal.desktop.shell.TitleBarSearchField
import com.mobixournal.desktop.shell.buildMenuItems
import com.mobixournal.desktop.shell.mnemonicLabel
import com.mobixournal.desktop.shell.shellCommand
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.render.Bounds
import com.mobixournal.render.SearchHit
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalComposeUiApi::class)
class DesktopMenuBarTest {

    @Test
    fun `alt E and alt H stay with shortcut table while F V P T allow direct alt fallback`() {
        val defaults = ShortcutTable.defaults()
        assertEquals(ShellCommand.TOGGLE_ERASER, shellCommand(defaults, Key.E, ctrl = false, shift = false, alt = true))
        assertEquals(ShellCommand.TOGGLE_HAND, shellCommand(defaults, Key.H, ctrl = false, shift = false, alt = true))
        assertNull(DesktopMenuId.EDIT.directAltKey)
        assertNull(DesktopMenuId.HELP.directAltKey)
        assertEquals(Key.F, DesktopMenuId.FILE.directAltKey)
        assertEquals(Key.V, DesktopMenuId.VIEW.directAltKey)
        assertEquals(Key.P, DesktopMenuId.PAGE.directAltKey)
        assertEquals(Key.T, DesktopMenuId.TOOLS.directAltKey)
    }

    @Test
    fun `F10 and isolated Alt tap arm the menu bar while Alt chord does not`() {
        val state = DesktopMenuBarState()
        assertTrue(state.handleKey(Key.F10, KeyEventType.KeyDown))
        assertTrue(state.armed)
        assertEquals(0, state.focusedIndex)
        assertTrue(state.handleKey(Key.Escape, KeyEventType.KeyDown))
        assertFalse(state.isActive)

        assertFalse(state.handleKey(Key.AltLeft, KeyEventType.KeyDown))
        assertTrue(state.handleKey(Key.AltLeft, KeyEventType.KeyUp))
        assertTrue(state.armed)

        assertTrue(state.handleKey(Key.Escape, KeyEventType.KeyDown))
        assertFalse(state.handleKey(Key.AltLeft, KeyEventType.KeyDown))
        assertFalse(state.handleKey(Key.B, KeyEventType.KeyDown, alt = true))
        assertFalse(state.handleKey(Key.AltLeft, KeyEventType.KeyUp))
        assertFalse(state.isActive)
    }

    @Test
    fun `armed menu bar opens menus via bare F E V P T H and navigates enabled items`() {
        var undoCalls = 0
        var aboutCalls = 0
        val actions = DesktopMenuBarActions(
            hasTab = true,
            canUndo = false,
            canRedo = true,
            onUndo = { undoCalls++ },
            onAbout = { aboutCalls++ },
        )
        val itemsFor: (DesktopMenuId) -> List<MenuBarEntry> = { id -> buildMenuItems(id, actions) }
        val state = DesktopMenuBarState()

        state.handleKey(Key.F10, KeyEventType.KeyDown, itemsFor = itemsFor)
        assertTrue(state.handleKey(Key.E, KeyEventType.KeyDown, itemsFor = itemsFor))
        assertEquals(DesktopMenuId.EDIT, state.openMenu)
        assertEquals(1, state.highlightedItem)

        assertTrue(state.handleKey(Key.DirectionRight, KeyEventType.KeyDown, itemsFor = itemsFor))
        assertEquals(DesktopMenuId.VIEW, state.openMenu)
        assertTrue(state.handleKey(Key.DirectionLeft, KeyEventType.KeyDown, itemsFor = itemsFor))
        assertEquals(DesktopMenuId.EDIT, state.openMenu)

        state.highlight(0)
        state.handleKey(Key.Enter, KeyEventType.KeyDown, itemsFor = itemsFor)
        assertEquals(0, undoCalls)

        state.dismiss()
        state.handleKey(Key.F10, KeyEventType.KeyDown, itemsFor = itemsFor)
        state.handleKey(Key.H, KeyEventType.KeyDown, itemsFor = itemsFor)
        assertEquals(DesktopMenuId.HELP, state.openMenu)
        repeat(3) { state.handleKey(Key.DirectionDown, KeyEventType.KeyDown, itemsFor = itemsFor) }
        state.handleKey(Key.Enter, KeyEventType.KeyDown, itemsFor = itemsFor)
        assertEquals(1, aboutCalls)
        assertFalse(state.isActive)
    }

    @Test
    fun `direct Alt fallback opens File View Page and Tools only`() {
        val state = DesktopMenuBarState()
        assertFalse(state.handleDirectAlt(Key.E, KeyEventType.KeyDown, alt = true))
        assertFalse(state.handleDirectAlt(Key.H, KeyEventType.KeyDown, alt = true))
        assertTrue(state.handleDirectAlt(Key.F, KeyEventType.KeyDown, alt = true))
        assertEquals(DesktopMenuId.FILE, state.openMenu)
        assertTrue(state.handleDirectAlt(Key.V, KeyEventType.KeyDown, alt = true))
        assertEquals(DesktopMenuId.VIEW, state.openMenu)
        assertTrue(state.handleDirectAlt(Key.P, KeyEventType.KeyDown, alt = true))
        assertEquals(DesktopMenuId.PAGE, state.openMenu)
        assertTrue(state.handleDirectAlt(Key.T, KeyEventType.KeyDown, alt = true))
        assertEquals(DesktopMenuId.TOOLS, state.openMenu)
    }

    @Test
    fun `menu availability tracks document and page state and advertises Ctrl+O and F12`() {
        val fileItems = buildMenuItems(DesktopMenuId.FILE, DesktopMenuBarActions())
            .filterIsInstance<MenuBarEntry.Item>()
            .associateBy { it.id }
        assertTrue(fileItems.getValue("new").enabled)
        assertTrue(fileItems.getValue("open").enabled)
        assertEquals("Ctrl+O", fileItems.getValue("open").shortcut)
        assertFalse(fileItems.getValue("save").enabled)
        assertFalse(fileItems.getValue("export_pdf").enabled)
        assertFalse(fileItems.getValue("close_tab").enabled)

        val viewItems = buildMenuItems(DesktopMenuId.VIEW, DesktopMenuBarActions())
            .filterIsInstance<MenuBarEntry.Item>()
            .associateBy { it.id }
        assertEquals("F12", viewItems.getValue("sidebar").shortcut)

        var reconnected = false
        val toolsItems = buildMenuItems(
            DesktopMenuId.TOOLS,
            DesktopMenuBarActions(onReconnectTablet = { reconnected = true }),
        ).filterIsInstance<MenuBarEntry.Item>()
            .associateBy { it.id }
        assertTrue(toolsItems.containsKey("tool_pen"))
        assertTrue(toolsItems.containsKey("tool_plot"))
        val reconnect = toolsItems.getValue("tool_reconnect_tablet")
        assertEquals("Reconnect tablet", reconnect.label)
        reconnect.onClick()
        assertTrue(reconnected)

        val pageItems = buildMenuItems(
            DesktopMenuId.PAGE,
            DesktopMenuBarActions(
                hasTab = true,
                pages = PageMenuActions(canManage = true, canStep = true, canRemove = true, page = 0, pageCount = 2),
            ),
        ).filterIsInstance<MenuBarEntry.Item>().associateBy { it.id }
        assertFalse(pageItems.getValue("prev_page").enabled)
        assertTrue(pageItems.getValue("next_page").enabled)
        assertTrue(pageItems.getValue("manage_pages").enabled)
    }

    @Test
    fun `hovering across open menus does not make the following click close the new menu`() {
        val state = DesktopMenuBarState()
        state.pressTopLevel(DesktopMenuId.FILE, nowNanos = 1_000_000_000L)
        assertEquals(DesktopMenuId.FILE, state.openMenu)

        state.hoverTopLevel(DesktopMenuId.EDIT, nowNanos = 1_100_000_000L)
        assertEquals(DesktopMenuId.EDIT, state.openMenu)
        state.pressTopLevel(DesktopMenuId.EDIT, nowNanos = 1_250_000_000L)
        assertEquals(DesktopMenuId.EDIT, state.openMenu)

        state.pressTopLevel(DesktopMenuId.EDIT, nowNanos = 2_000_000_000L)
        assertNull(state.openMenu)
    }

    @Test
    fun `mnemonic label underlines only when active`() {
        assertTrue(mnemonicLabel("File", 'F', underline = false).spanStyles.isEmpty())
        val underlined = mnemonicLabel("Edit", 'E', underline = true)
        assertEquals(1, underlined.spanStyles.size)
        assertEquals(0, underlined.spanStyles.first().start)
        assertEquals(1, underlined.spanStyles.first().end)
    }

    @Test
    fun `menu bar and dropdown panel render cleanly`() {
        val state = DesktopMenuBarState()
        val actions = DesktopMenuBarActions(hasTab = true, canSave = true, canExport = true, canUndo = true)
        val barScene = ImageComposeScene(900, MenuBarMetrics.height.value.toInt(), Density(1f)) {
            Box(Modifier.size(900.dp, MenuBarMetrics.height).background(DesktopTheme.desk)) {
                DesktopMenuBar(state, actions)
            }
        }
        val barBytes = try {
            Snapshot.sendApplyNotifications()
            requireNotNull(barScene.render().encodeToData()?.bytes)
        } finally {
            barScene.close()
        }
        File("build/desktop-render/desktop-menu-bar.png").apply { parentFile?.mkdirs() }.writeBytes(barBytes)
        assertTrue(barBytes.isNotEmpty())

        var activated = 0
        val fileItems = buildMenuItems(
            DesktopMenuId.FILE,
            actions.copy(onNew = { activated++ }),
            documentRed = DesktopTheme.documentRed,
        )
        val panelHeight = 400
        val dropScene = ImageComposeScene(MenuMetrics.width.value.toInt(), panelHeight, Density(1f)) {
            Box(Modifier.size(MenuMetrics.width, panelHeight.dp).background(DesktopTheme.desk)) {
                MenuBarDropdownPanel(items = fileItems, highlightedItem = 0, onActivate = { it.onClick() })
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            val bytes = requireNotNull(dropScene.render().encodeToData()?.bytes)
            File("build/desktop-render/desktop-menu-bar-file.png").apply { parentFile?.mkdirs() }.writeBytes(bytes)
            val y = MenuMetrics.inset.value + MenuMetrics.rowHeight.value / 2f
            dropScene.sendPointerEvent(
                PointerEventType.Press,
                listOf(ComposeScenePointer(PointerId(1), Offset(60f, y), true, PointerType.Mouse, 1f)),
                buttons = PointerButtons(isPrimaryPressed = true),
                timeMillis = 1000L,
            )
            dropScene.sendPointerEvent(
                PointerEventType.Release,
                listOf(ComposeScenePointer(PointerId(1), Offset(60f, y), false, PointerType.Mouse, 1f)),
                buttons = PointerButtons(),
                timeMillis = 1032L,
            )
            Snapshot.sendApplyNotifications()
            dropScene.render()
            assertEquals(1, activated)
        } finally {
            dropScene.close()
        }
    }

    @Test
    fun `unified title bar renders at 32dp in dark and light themes with headerBand surface`() {
        assertEquals(32.dp, MenuBarMetrics.height)
        val fakeHandle = object : CustomTitleBarHandle {
            override val leftInsetDp = 0.dp
            override val rightInsetDp = 138.dp
            override fun setDarkControls(dark: Boolean) = Unit
            override fun setClientHitTest(isClient: Boolean) = Unit
            override fun refreshInsets() = Unit
        }
        val state = DesktopMenuBarState()
        val heightPx = MenuBarMetrics.height.value.toInt()
        val widthPx = 1280

        fun sampleTab(query: String = ""): DesktopTab {
            val file = File.createTempFile("titlebar-search-", ".mobix").apply { deleteOnExit() }
            SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
            val shell = DesktopShellState()
            shell.open(file)
            return shell.active!!.also { tab ->
                if (query.isNotEmpty()) {
                    tab.searchOpen = true
                    tab.searchQuery = query
                    tab.search = DesktopSearch(
                        query = query,
                        hits = listOf(
                            SearchHit(0, listOf(Bounds(10.0, 10.0, 50.0, 20.0)), "$query 1"),
                            SearchHit(1, listOf(Bounds(10.0, 10.0, 50.0, 20.0)), "$query 2"),
                            SearchHit(1, listOf(Bounds(10.0, 30.0, 50.0, 40.0)), "$query 3"),
                        ),
                    )
                }
            }
        }

        fun renderAndCheck(light: Boolean, searchTab: DesktopTab?): ByteArray {
            DesktopTheme.use(light)
            val hasTab = searchTab != null
            val actions = DesktopMenuBarActions(hasTab = hasTab, canSave = hasTab)
            val scene = ImageComposeScene(widthPx, heightPx, Density(1f)) {
                DesktopTheme.Apply {
                    DesktopMenuBar(
                        menuState = state,
                        actions = actions,
                        title = if (hasTab) "Untitled 1 \u2014 MobiXournal" else "MobiXournal",
                        searchTab = searchTab,
                        customTitleBar = fakeHandle,
                    )
                }
            }
            return try {
                Snapshot.sendApplyNotifications()
                val bytes = requireNotNull(scene.render().encodeToData()?.bytes)
                val img = ImageIO.read(ByteArrayInputStream(bytes))
                assertEquals(heightPx, img.height)
                // Sample an empty background pixel inside the draggable gap between menus and Find field.
                val expectedRgb = if (light) 0xE4E4E4 else 0x222222
                assertEquals(expectedRgb, img.getRGB(360, heightPx / 2) and 0xFFFFFF)
                bytes
            } finally {
                scene.close()
            }
        }

        try {
            val docDark = renderAndCheck(light = false, searchTab = sampleTab())
            val docDarkActive = renderAndCheck(light = false, searchTab = sampleTab("eigen"))
            val entryDark = renderAndCheck(light = false, searchTab = null)
            val docLight = renderAndCheck(light = true, searchTab = sampleTab())
            val docLightActive = renderAndCheck(light = true, searchTab = sampleTab("eigen"))
            File("build/desktop-render/unified-titlebar-dark.png").apply { parentFile?.mkdirs() }.writeBytes(docDark)
            File("build/desktop-render/unified-titlebar-dark-search.png").apply { parentFile?.mkdirs() }.writeBytes(docDarkActive)
            File("build/desktop-render/unified-titlebar-light.png").apply { parentFile?.mkdirs() }.writeBytes(docLight)
            File("build/desktop-render/unified-titlebar-light-search.png").apply { parentFile?.mkdirs() }.writeBytes(docLightActive)
            assertFalse("Document bar shows inline search field absent on EntryScreen", docDark.contentEquals(entryDark))
            assertFalse("Active search expands with count and controls", docDark.contentEquals(docDarkActive))
            assertFalse("Dark and Light unified bars differ", docDark.contentEquals(docLight))
        } finally {
            DesktopTheme.use(false)
        }
    }

    @Test
    fun `desktop theme disables material ripple indication and tracks keyboard focus visibility`() {
        var observed: Any? = null
        val scene = ImageComposeScene(64, 32, Density(1f)) {
            DesktopTheme.Apply {
                observed = LocalIndication.current
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            scene.render()
            assertSame(NoDesktopIndication, observed)
        } finally {
            scene.close()
        }

        val visibility = DesktopFocusVisibilityState()
        assertFalse(visibility.visible)
        visibility.onKeyboardNavigation()
        assertTrue(visibility.visible)
        visibility.onPointerPress()
        assertFalse(visibility.visible)
    }

    @Test
    fun `open menu bar switches on hover and dismisses on outside shell press`() {
        val file = File.createTempFile("menubar-hover-", ".mobix").apply { deleteOnExit() }
        SyntheticNotebook.write(file, SyntheticNotebook.pages(1))
        val shell = DesktopShellState().also {
            it.prefs.chooseNewDocumentFormat(com.mobixournal.desktop.settings.DesktopNewDocumentFormat.MOBIX)
            it.open(file)
        }
        val menuState = DesktopMenuBarState()
        val scene = ImageComposeScene(1100, 620, Density(1f)) {
            DesktopTheme.Apply {
                DesktopShell(state = shell, onOpenPicker = {}, menuBarState = menuState)
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            scene.render(0L)
            // Press on "File" menu item (starts at x=8, ~34px wide).
            scene.sendPointerEvent(
                PointerEventType.Press,
                listOf(ComposeScenePointer(PointerId(1), Offset(22f, 16f), true, PointerType.Mouse, 1f)),
                buttons = PointerButtons(isPrimaryPressed = true),
                timeMillis = 100L,
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                listOf(ComposeScenePointer(PointerId(1), Offset(22f, 16f), false, PointerType.Mouse, 1f)),
                buttons = PointerButtons(),
                timeMillis = 132L,
            )
            Snapshot.sendApplyNotifications()
            scene.render(150_000_000L)
            assertEquals(DesktopMenuId.FILE, menuState.openMenu)

            // Move pointer over "Edit" without clicking: non-modal dropdown lets hover switch menus.
            scene.sendPointerEvent(
                PointerEventType.Move,
                listOf(ComposeScenePointer(PointerId(1), Offset(56f, 16f), false, PointerType.Mouse, 0f)),
                buttons = PointerButtons(),
                timeMillis = 250L,
            )
            Snapshot.sendApplyNotifications()
            scene.render(260_000_000L)
            assertEquals(DesktopMenuId.EDIT, menuState.openMenu)

            // Press outside the menu bar (on the canvas area) to dismiss cleanly.
            scene.sendPointerEvent(
                PointerEventType.Press,
                listOf(ComposeScenePointer(PointerId(1), Offset(550f, 340f), true, PointerType.Mouse, 1f)),
                buttons = PointerButtons(isPrimaryPressed = true),
                timeMillis = 400L,
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                listOf(ComposeScenePointer(PointerId(1), Offset(550f, 340f), false, PointerType.Mouse, 1f)),
                buttons = PointerButtons(),
                timeMillis = 432L,
            )
            Snapshot.sendApplyNotifications()
            scene.render(450_000_000L)
            assertNull(menuState.openMenu)
            assertFalse(menuState.isActive)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `empty focused title bar search shows close button and blurs on outside press`() {
        val file = File.createTempFile("search-blur-", ".mobix").apply { deleteOnExit() }
        SyntheticNotebook.write(file, SyntheticNotebook.pages(1))
        val shell = DesktopShellState().also {
            it.prefs.chooseNewDocumentFormat(com.mobixournal.desktop.settings.DesktopNewDocumentFormat.MOBIX)
            it.open(file)
        }
        val tab = shell.active!!
        val scene = ImageComposeScene(1100, 620, Density(1f)) {
            DesktopTheme.Apply {
                DesktopShell(state = shell, onOpenPicker = {})
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            scene.render(0L)
            // Click the resting title-bar search box on the top right.
            scene.sendPointerEvent(
                PointerEventType.Press,
                listOf(ComposeScenePointer(PointerId(1), Offset(980f, 16f), true, PointerType.Mouse, 1f)),
                buttons = PointerButtons(isPrimaryPressed = true),
                timeMillis = 100L,
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                listOf(ComposeScenePointer(PointerId(1), Offset(980f, 16f), false, PointerType.Mouse, 1f)),
                buttons = PointerButtons(),
                timeMillis = 132L,
            )
            Snapshot.sendApplyNotifications()
            val focusedBytes = requireNotNull(scene.render(160_000_000L).encodeToData()?.bytes)
            assertTrue("Clicking the search box opens/focuses it", tab.searchOpen)
            File("build/desktop-render/unified-titlebar-search-empty-focused.png")
                .apply { parentFile?.mkdirs() }
                .writeBytes(focusedBytes)

            // Click outside on the canvas to blur and collapse the empty search box.
            scene.sendPointerEvent(
                PointerEventType.Press,
                listOf(ComposeScenePointer(PointerId(1), Offset(500f, 320f), true, PointerType.Mouse, 1f)),
                buttons = PointerButtons(isPrimaryPressed = true),
                timeMillis = 300L,
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                listOf(ComposeScenePointer(PointerId(1), Offset(500f, 320f), false, PointerType.Mouse, 1f)),
                buttons = PointerButtons(),
                timeMillis = 332L,
            )
            Snapshot.sendApplyNotifications()
            val blurredBytes = requireNotNull(scene.render(360_000_000L).encodeToData()?.bytes)
            assertFalse("Clicking outside closes empty focused search", tab.searchOpen)
            assertFalse("Visual state returns to resting bar after outside click", focusedBytes.contentEquals(blurredBytes))
        } finally {
            scene.close()
        }
    }

    @Test
    fun `center column tab strip aligns above canvas beside open sidebar`() {
        val file = File.createTempFile("center-tabs-", ".mobix").apply { deleteOnExit() }
        SyntheticNotebook.write(file, SyntheticNotebook.pages(2))
        val shell = DesktopShellState().also {
            it.prefs.chooseNewDocumentFormat(com.mobixournal.desktop.settings.DesktopNewDocumentFormat.MOBIX)
            it.open(file)
        }
        assertTrue("Multi-page document opens with sidebar visible", shell.sidebarVisible)
        val scene = ImageComposeScene(1100, 620, Density(1f)) {
            DesktopTheme.Apply {
                DesktopShell(state = shell, onOpenPicker = {})
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            val bytes = requireNotNull(scene.render().encodeToData()?.bytes)
            val img = ImageIO.read(ByteArrayInputStream(bytes))
            File("build/desktop-render/center-tabs-sidebar-open-dark.png")
                .apply { parentFile?.mkdirs() }
                .writeBytes(bytes)
            // Unified title bar (y=16) is headerBand (#222222), status bar (y=607) is sidebarBand (#2E2E2E, matching toolbar).
            assertEquals(0x222222, img.getRGB(550, 16) and 0xFFFFFF)
            assertEquals(0x2E2E2E, img.getRGB(550, 607) and 0xFFFFFF)
            // Left sidebar spans straight beneath the 2-row toolbar (32 + 64 = 96 dp); top padding is sidebarBand, not desk.
            assertEquals(0x2E2E2E, img.getRGB(16, 100) and 0xFFFFFF)
            assertEquals(0x2E2E2E, img.getRGB(16, 400) and 0xFFFFFF)
            // Center-column active tab starts to the right of the 240 dp sidebar with top accent seam + desk body/bottom edge.
            assertEquals(0x4A86D4, img.getRGB(280, 96) and 0xFFFFFF)
            assertEquals(0x222222, img.getRGB(280, 100) and 0xFFFFFF)
            assertEquals(0x222222, img.getRGB(280, 123) and 0xFFFFFF)
        } finally {
            scene.close()
        }
    }
}
