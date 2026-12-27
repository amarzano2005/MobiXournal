package com.mobixournal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.BackupActions
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.GlobalResetConfirmation
import com.mobixournal.desktop.settings.SettingsCommand
import com.mobixournal.desktop.settings.SettingsGroup
import com.mobixournal.desktop.settings.SettingsResetFooter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class SettingsResetTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun localResetRunsImmediatelyAndStaysVisibleAtDefaults() {
        val custom = mutableStateOf(true)
        var resets = 0
        compose.setContent {
            DesktopTheme.Apply {
                Column {
                    SettingsCommand("Add divider") {}
                    SettingsResetFooter(enabled = custom.value) {
                        resets++
                        custom.value = false
                    }
                }
            }
        }

        val restore = compose.onNodeWithText("Restore to defaults")
        val add = compose.onNodeWithText("Add divider")
        assertEquals(add.fetchSemanticsNode().boundsInRoot.left, restore.fetchSemanticsNode().boundsInRoot.left, 0.5f)
        assertTrue(add.fetchSemanticsNode().boundsInRoot.bottom <= restore.fetchSemanticsNode().boundsInRoot.top)
        restore.performClick().assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, resets) }
    }

    @Test
    fun groupHeaderResetRunsWhenDirtyAndHidesWhenClean() {
        val dirty = mutableStateOf(true)
        var resets = 0
        compose.setContent {
            DesktopTheme.Apply {
                SettingsGroup(
                    title = "Behavior",
                    onReset = {
                        resets++
                        dirty.value = false
                    },
                    resetEnabled = dirty.value,
                ) {}
            }
        }
        compose.onNodeWithText("Reset").performClick()
        compose.runOnIdle { assertEquals(1, resets) }
        compose.onNodeWithText("Reset").assertDoesNotExist()
    }

    @Test
    fun backupRowsTriggerCallbacksAndOnlyGlobalResetNeedsConfirmation() {
        val confirming = mutableStateOf(false)
        var resets = 0
        var transfers = 0
        compose.setContent {
            DesktopTheme.Apply {
                Box(Modifier.width(560.dp).height(420.dp)) {
                    Column {
                        BackupActions(onExport = { transfers++ }, onImport = { transfers++ }, onReset = { confirming.value = true })
                    }
                    GlobalResetConfirmation(
                        show = confirming.value,
                        onCancel = { confirming.value = false },
                        onReset = {
                            confirming.value = false
                            resets++
                        },
                    )
                }
            }
        }
        val export = compose.onNodeWithText("Export settings…")
        val import = compose.onNodeWithText("Import settings…")
        val reset = compose.onNodeWithText("Reset all settings…")
        export.performClick()
        import.performClick()
        reset.performClick()
        val cancel = compose.onNodeWithText("Cancel")
        val confirm = compose.onNode(hasText("Reset all settings") and hasClickAction())
        compose.onNodeWithText("Reset all settings?").assertExists()
        assertTrue(cancel.fetchSemanticsNode().boundsInRoot.right < confirm.fetchSemanticsNode().boundsInRoot.left)
        cancel.performClick()
        compose.waitUntil(2_000) { compose.onAllNodesWithText("Reset all settings?").fetchSemanticsNodes().isEmpty() }
        compose.runOnIdle {
            assertEquals(2, transfers)
            assertEquals(0, resets)
        }
        reset.performClick()
        compose.onNode(hasText("Reset all settings") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(1, resets) }
    }
}
