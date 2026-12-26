package com.mobixournal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.DesktopThemeMode
import com.mobixournal.desktop.settings.FitOnOpen
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.settings.ToolbarLayout
import com.mobixournal.desktop.settings.theme
import com.mobixournal.desktop.sheet.FigureShape
import com.mobixournal.desktop.sheet.PageSelection
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.desktop.shell.PageMenuActions
import com.mobixournal.desktop.shell.PageMenuPanel
import com.mobixournal.desktop.shell.PageSidebar
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.tools.CircuitToolbarPicker
import com.mobixournal.desktop.tools.DesktopSpinBox
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.DesktopToolbarInk
import com.mobixournal.desktop.tools.FigureStrip
import com.mobixournal.desktop.tools.InkActions
import com.mobixournal.desktop.tools.LinesToolbarPicker
import com.mobixournal.desktop.tools.ScaleneTriangleDialog
import com.mobixournal.desktop.tools.ShapesToolbarPicker
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.CircuitFamily
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Focused unit and Compose regression tests locking in Phases 4, 5, 5.5, and 6 desktop contracts.
 */
@OptIn(ExperimentalTestApi::class)
class DesktopPhase6RegressionTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val temp = TemporaryFolder()

    @After
    fun restoreTheme() {
        DesktopTheme.use(false)
    }

    @Test
    fun `settings state reload picks up restored store values`() {
        val file = File(temp.root, "reload.properties")
        val store = DesktopSettings(file)
        val state = DesktopSettingsState(store)
        state.chooseToolbarLayout(ToolbarLayout.ONE_ROW)
        state.appearance.chooseTheme(DesktopThemeMode.LIGHT)
        state.chooseFitOnOpen(FitOnOpen.PAGE)
        state.chooseFrameTime(true)
        state.rebind(ShellCommand.FIND.name, "Ctrl+K")
        state.figures.chooseShape(FigureShape(polygonSides = 7))

        val restored = mapOf(
            "interface.toolbarLayout" to ToolbarLayout.TWO_ROW.name,
            DesktopSettings.KEY_THEME to DesktopThemeMode.DARK.name,
            DesktopSettings.KEY_FIT_ON_OPEN to FitOnOpen.WIDTH.name,
            DesktopSettings.KEY_FRAME_TIME to "false",
        )
        store.restore(restored)
        state.reload()

        assertEquals(ToolbarLayout.TWO_ROW, state.toolbarLayout)
        assertEquals(DesktopThemeMode.DARK, state.appearance.theme)
        assertEquals(FitOnOpen.WIDTH, state.fitOnOpen)
        assertFalse(state.frameTime)
        assertTrue(state.shortcuts.isEmpty())
        assertEquals(FigureShape().polygonSides, state.figures.shape.polygonSides)
    }

    @Test
    fun `shortcut conflict reason reports Ctrl refusal and displaced keys`() {
        val state = DesktopSettingsState(DesktopSettings(File(temp.root, "keys.properties")))
        val penBefore = ShortcutTable.key(state.shortcutTable, DesktopTool.PEN.name)

        state.rebind(DesktopTool.PEN.name, "Ctrl+P")
        assertEquals(DesktopTool.PEN.name, state.shortcutConflict?.id)
        assertTrue(state.shortcutConflictReason?.contains("Ctrl+") == true)
        assertEquals(penBefore, ShortcutTable.key(state.shortcutTable, DesktopTool.PEN.name))

        state.clearShortcutConflict()
        assertNull(state.shortcutConflict)
        assertNull(state.shortcutConflictReason)

        val eraserKey = ShortcutTable.key(state.shortcutTable, DesktopTool.ERASER.name)
        state.rebind(DesktopTool.PEN.name, eraserKey)
        assertEquals(DesktopTool.ERASER.name, state.shortcutConflict?.id)
        assertTrue(state.shortcutConflictReason?.endsWith("lost its key.") == true)

        state.restoreShortcuts()
        assertNull(state.shortcutConflict)
        assertNull(state.shortcutConflictReason)
    }

    @Test
    fun `backup notice and reset notice clear each other`() {
        val state = DesktopSettingsState(DesktopSettings(File(temp.root, "backup.properties")))
        val target = File(temp.root, "exported.properties")

        state.exportBackup(target)
        assertNotNull(state.backupNotice)
        assertNull(state.resetNotice)

        state.resetAllSettings()
        assertNull(state.backupNotice)
        assertNotNull(state.resetNotice)

        state.exportBackup(target)
        assertNotNull(state.backupNotice)
        assertNull(state.resetNotice)
    }

    @Test
    fun `spinbox does not fire onValueChange on mount and steps within range`() {
        val calls = mutableListOf<Double>()
        var current by mutableStateOf(5.0)
        compose.setContent {
            DesktopTheme.Apply {
                DesktopSpinBox(
                    value = current,
                    onValueChange = {
                        calls += it
                        current = it
                    },
                    range = 1.0..10.0,
                    step = 1.0,
                    decimals = 0,
                    modifier = Modifier.width(88.dp),
                )
            }
        }
        compose.waitForIdle()
        assertTrue("mount must not emit spurious change: $calls", calls.isEmpty())

        val steppers = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        steppers[0].performClick()
        compose.waitForIdle()
        assertEquals(6.0, current, 1e-6)
        assertEquals(listOf(6.0), calls)

        repeat(6) {
            compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.DirectionUp) }
        }
        compose.waitForIdle()
        assertEquals(10.0, current, 1e-6)
    }

    @Test
    fun `page menu disabled remove row ignores clicks while enabled add row runs`() {
        var removed = 0
        var added = 0
        var closed = 0
        compose.setContent {
            DesktopTheme.Apply {
                PageMenuPanel(
                    actions = PageMenuActions(
                        addPage = { added++ },
                        removePage = { removed++ },
                        canRemove = false,
                        canMoveUp = false,
                        canMoveDown = false,
                        page = 0,
                        pageCount = 1,
                    ),
                    onClose = { closed++ },
                )
            }
        }
        compose.onNodeWithText("Remove page").performClick()
        compose.waitForIdle()
        assertEquals(0, removed)
        assertEquals(0, closed)

        compose.onNodeWithText("Add page").performClick()
        compose.waitForIdle()
        assertEquals(1, added)
        assertEquals(1, closed)
    }

    @Test
    fun `scalene triangle dialog keeps gamma auto-computed and clamped to 180`() {
        var saved: Triple<Double, Double, Double>? = null
        compose.setContent {
            DesktopTheme.Apply {
                ScaleneTriangleDialog(
                    angleA = 160.0,
                    angleB = 160.0,
                    angleC = 0.0,
                    onConfirm = { a, b, c -> saved = Triple(a, b, c) },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        val clamped = requireNotNull(saved)
        assertEquals(180.0, clamped.first + clamped.second + clamped.third, 1e-6)
        assertTrue(clamped.third >= 5.0)

        saved = null
        compose.onNodeWithText("30\u00B0 / 60\u00B0 / 90\u00B0").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(Triple(30.0, 60.0, 90.0), saved)
    }

    @Test
    fun `shapes toolbar picker shows contextual options only for matching figure`() {
        var current by mutableStateOf(DesktopTool.RECTANGLE)
        compose.setContent {
            DesktopTheme.Apply {
                Box(Modifier.size(480.dp, 420.dp)) {
                    ShapesToolbarPicker(
                        current = current,
                        figures = FigureStrip(),
                        onSelect = { current = it },
                        onDismiss = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Rectangle").assertIsDisplayed()
        compose.onNodeWithText("Ellipse").assertIsDisplayed()
        compose.onNodeWithText("Triangle").assertIsDisplayed()
        compose.onNodeWithText("Trapezoid").assertIsDisplayed()
        compose.onNodeWithText("Polygon").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Line").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Double arrow").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Configure angles\u2026").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Triangle options").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Polygon options").fetchSemanticsNodes().isEmpty())

        compose.runOnUiThread { current = DesktopTool.TRIANGLE }
        compose.waitForIdle()
        compose.onNodeWithText("Triangle options").assertIsDisplayed()
        compose.onNodeWithText("Configure angles\u2026").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Polygon options").fetchSemanticsNodes().isEmpty())

        compose.runOnUiThread { current = DesktopTool.POLYGON }
        compose.waitForIdle()
        compose.onNodeWithText("Polygon options").assertIsDisplayed()
        compose.onNodeWithText("Sides").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Triangle options").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `lines toolbar picker lists line spline arrow and double arrow with shortcuts`() {
        var picked: DesktopTool? = null
        var dismissed = false
        compose.setContent {
            DesktopTheme.Apply {
                Box(Modifier.size(480.dp, 260.dp)) {
                    LinesToolbarPicker(
                        current = DesktopTool.LINE,
                        onSelect = { picked = it },
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Line").assertIsDisplayed()
        compose.onNodeWithText("Spline").assertIsDisplayed()
        compose.onNodeWithText("Arrow").assertIsDisplayed()
        compose.onNodeWithText("Double arrow").assertIsDisplayed()
        compose.onNodeWithText("L").assertIsDisplayed()
        compose.onNodeWithText("Shift+L").assertIsDisplayed()
        compose.onNodeWithText("A").assertIsDisplayed()
        compose.onNodeWithText("Shift+A").assertIsDisplayed()

        compose.onNodeWithText("Arrow").performClick()
        compose.waitForIdle()
        assertEquals(DesktopTool.ARROW, picked)
        assertTrue(dismissed)
    }

    @Test
    fun `circuit toolbar picker stays compact width and shows non-truncated labels across tabs`() {
        var density = 1f
        compose.setContent {
            density = LocalDensity.current.density
            DesktopTheme.Apply {
                Box(Modifier.size(1200.dp, 500.dp)) {
                    CircuitToolbarPicker(
                        initialFamily = CircuitFamily.PASSIVE,
                        circuitKinds = emptyMap(),
                        onPickPart = { _, _ -> },
                        onDismiss = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Passive").assertIsDisplayed()
        compose.onNodeWithText("Active").assertIsDisplayed()
        compose.onNodeWithText("Logic").assertIsDisplayed()
        compose.onNodeWithText("Switch open").assertIsDisplayed()
        compose.onNodeWithText("Switch closed").assertIsDisplayed()

        val passiveBounds = compose.onNodeWithText("Passive").fetchSemanticsNode().boundsInWindow
        val logicBounds = compose.onNodeWithText("Logic").fetchSemanticsNode().boundsInWindow
        val tabRowWidthDp = (logicBounds.right - passiveBounds.left) / density
        assertTrue("Expected compact popup width <= 320 dp, got $tabRowWidthDp dp", tabRowWidthDp <= 320f)

        compose.onNodeWithText("Active").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("BJT NPN").assertIsDisplayed()
        compose.onNodeWithText("DC source").assertIsDisplayed()
        compose.onNodeWithText("Transformer").assertIsDisplayed()

        compose.onNodeWithText("Logic").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("AND").assertIsDisplayed()
        compose.onNodeWithText("XNOR").assertIsDisplayed()
        compose.onNodeWithText("Buffer").assertIsDisplayed()
    }

    @Test
    fun `toolbar ink zone shows stroke bar buttons and iconographic line style popover without dead readout`() {
        var selectedStyle: LineStyle? = null
        compose.setContent {
            DesktopTheme.Apply {
                Box(Modifier.size(640.dp, 260.dp)) {
                    DesktopToolbarInk(
                        tool = DesktopTool.PEN,
                        ink = DesktopInk(width = 0.85f, lineStyle = LineStyle.PLAIN),
                        palette = listOf(0xFF000000.toInt(), 0xFFFF0000.toInt(), 0xFF008000.toInt()),
                        actions = InkActions(
                            onLineStyle = { selectedStyle = it },
                        ),
                    )
                }
            }
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("0.9 pt").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Solid").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithContentDescription("Line style: Solid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Solid").assertIsDisplayed()
        compose.onNodeWithText("Dashed").assertIsDisplayed()
        compose.onNodeWithText("Dash-dot").assertIsDisplayed()
        compose.onNodeWithText("Dotted").assertIsDisplayed()

        compose.onNodeWithText("Dashed").performClick()
        compose.waitForIdle()
        assertEquals(LineStyle.DASHED, selectedStyle)
    }

    @Test
    fun `page sidebar shows either pages action bar or multi-selection bar never both`() {
        val file = temp.newFile("sidebar-bar.mobix").also {
            SyntheticNotebook.write(it, SyntheticNotebook.pages(3))
        }
        val tab = DesktopTabs().also { it.open(DocumentLoader.load(file)) }.active!!
        compose.setContent {
            DesktopTheme.Apply {
                PageSidebar(
                    tab = tab,
                    cache = mutableMapOf(),
                    onSelectPage = {},
                    revision = 0,
                    modifier = Modifier.size(240.dp, 640.dp),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Add page after current").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("2 pages selected").fetchSemanticsNodes().isEmpty())

        compose.runOnUiThread { tab.pickedPages = PageSelection(setOf(0, 1), 1) }
        compose.waitForIdle()
        compose.onNodeWithText("2 pages selected").assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithContentDescription("Add page after current").fetchSemanticsNodes().isEmpty(),
        )
    }
}
