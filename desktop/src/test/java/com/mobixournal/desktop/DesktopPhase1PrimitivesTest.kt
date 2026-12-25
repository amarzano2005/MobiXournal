package com.mobixournal.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.DesktopComboBox
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopGroupBox
import com.mobixournal.desktop.tools.DesktopSlider
import com.mobixournal.desktop.tools.DesktopSpinBox
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.computeClampedPopupOffset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Focused regression tests for Phase 1 Classic GTK3 primitives and bug fixes. */
@OptIn(ExperimentalTestApi::class)
class DesktopPhase1PrimitivesTest {
    @get:Rule val compose = createComposeRule()

    @After fun cleanup() {
        DesktopTheme.use(false)
    }

    @Test
    fun desktopTextFieldTracksFocusDefaultsTypingTrueAndGuardsDisabledClear() {
        var cleared = 0
        var enabled by mutableStateOf(false)
        compose.setContent {
            DesktopTheme.Apply {
                Box(Modifier.width(240.dp).background(DesktopTheme.glass).padding(8.dp)) {
                    DesktopTextField(
                        value = "hello",
                        onValueChange = {},
                        enabled = enabled,
                        description = "TestInput",
                        onClear = { cleared++ },
                        clearDescription = "ClearInput",
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("ClearInput").assertDoesNotExist()
        compose.runOnIdle { enabled = true }
        compose.onNodeWithContentDescription("ClearInput").assertExists().performClick()
        compose.runOnIdle { assertEquals(1, cleared) }

        compose.onNodeWithContentDescription("TestInput").requestFocus()
        compose.runOnIdle {
            assertTrue("DesktopTextField must report isTyping() via hasFocus", WindowKeys.isTyping())
        }
    }

    @Test
    fun dialogFrameRespectsWideWidthAndDismissesOnEscape() {
        var dismissed = 0
        compose.setContent {
            DesktopTheme.Apply {
                DesktopDialogFrame(
                    title = "Wide dialog",
                    width = DialogWidth.Wide,
                    onDismiss = { dismissed++ },
                    modifier = Modifier.testTag("card"),
                    footer = { Text("OK") },
                ) {
                    Text("Body")
                }
            }
        }
        val widthPx = compose.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.width
        assertTrue("DialogWidth.Wide should be ~520dp, not truncated to 420dp (was $widthPx)", widthPx >= 515f)
        compose.onNodeWithTag("card").performKeyInput { pressKey(Key.Escape) }
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test
    fun desktopComboBoxEscapeClosesDropdownWithoutPropagatingToParentDialog() {
        var dialogDismissed = 0
        var selected by mutableStateOf("Item 1")
        val items = (1..20).map { "Item $it" }
        compose.setContent {
            DesktopTheme.Apply {
                DesktopDialogFrame(
                    title = "Combo host",
                    onDismiss = { dialogDismissed++ },
                    footer = {},
                ) {
                    DesktopComboBox(
                        options = items,
                        selected = selected,
                        optionLabel = { it },
                        onSelect = { selected = it },
                    )
                }
            }
        }
        compose.onNodeWithText("Item 1").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Item 2").assertExists()
        compose.onNodeWithText("Item 2").performKeyInput { pressKey(Key.Escape) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals("Esc inside dropdown must not close parent dialog", 0, dialogDismissed)
        }
    }

    @Test
    fun gtkPrimitivesRenderInDarkAndLightModes() {
        var spin by mutableDoubleStateOf(12.0)
        var slide by mutableFloatStateOf(0.5f)
        for (light in listOf(false, true)) {
            DesktopTheme.use(light)
            compose.setContent {
                DesktopTheme.Apply {
                    Column(Modifier.fillMaxSize().background(DesktopTheme.glass).padding(12.dp)) {
                        DesktopGroupBox("Geometry") {
                            DesktopSpinBox(value = spin, onValueChange = { spin = it }, range = 1.0..100.0, suffix = "pt")
                            DesktopSlider(value = slide, range = 0f..1f, onValueChange = { slide = it })
                        }
                    }
                }
            }
            compose.onNodeWithText("Geometry").assertExists()
            compose.onNodeWithText("pt").assertExists()
        }
    }

    @Test
    fun tooltipClampingFlipsAboveNearBottomAndStaysInsideWindow() {
        val nearBottom = computeClampedPopupOffset(
            anchorBounds = IntRect(750, 560, 790, 590),
            windowSize = IntSize(800, 600),
            popupContentSize = IntSize(120, 32),
            gapPx = 6,
            marginPx = 6,
        )
        assertTrue("flips above anchor when bottom overflows", nearBottom.y < 560)
        assertTrue("clamps inside right edge", nearBottom.x + 120 <= 800 - 6)
        assertFalse("never negative", nearBottom.x < 0 || nearBottom.y < 0)
    }
}
