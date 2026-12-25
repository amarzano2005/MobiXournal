package com.mobixournal.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.DesktopToolbar
import com.mobixournal.desktop.tools.TOOLBAR_TWO_ROW_HEIGHT
import com.mobixournal.format.mobix.SyntheticNotebook
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The audio transport now lives inside Classic GTK3 Toolbar Row 1 and renders cleanly in both themes.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopHeaderAudioTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `the audio transport renders inside toolbar row 1`() {
        val state = openState()
        val tab = state.active!!
        val before = image(render(state, tab, withAudio = false))
        val afterPng = render(state, tab, withAudio = true)
        val after = image(afterPng)
        File("build/desktop-render/header-audio.png").apply { parentFile?.mkdirs() }.writeBytes(afterPng)

        val height = TOOLBAR_TWO_ROW_HEIGHT.value.toInt()
        var changed = 0
        for (x in 0 until SCENE_WIDTH) {
            for (y in 0 until height / 2) {
                if (before.getRGB(x, y) != after.getRGB(x, y)) changed++
            }
        }
        assertTrue("the audio transport changes Row 1 pixels ($changed px)", changed > 40)
    }

    @Test
    fun `header audio pill source uses theme onAccent instead of hardcoded white`() {
        val source = File("src/main/java/com/mobixournal/desktop/shell/HeaderAudioPill.kt").readText()
        assertTrue("must not hardcode Color.White on recording controls", !source.contains("Color.White"))
        assertTrue("must use DesktopTheme.onAccent for filled recording controls", source.contains("DesktopTheme.onAccent"))
    }

    private fun openState(): DesktopShellState {
        val file = temp.newFile("header.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(2)) }
        return DesktopShellState(DesktopSettings(temp.newFile("audio-test.properties"))).also {
            it.prefs.chooseNewDocumentFormat(DesktopNewDocumentFormat.MOBIX)
            it.tabs.open(DocumentLoader.load(file))
        }
    }

    private fun render(
        state: DesktopShellState,
        tab: com.mobixournal.desktop.shell.DesktopTab,
        withAudio: Boolean,
    ): ByteArray {
        val scene = ImageComposeScene(SCENE_WIDTH, TOOLBAR_TWO_ROW_HEIGHT.value.toInt(), Density(1f)) {
            DesktopTheme.Apply {
                DesktopToolbar(
                    state = state,
                    activeTab = tab,
                    onOpenPicker = {},
                    onSavePicker = {},
                    onExportPdfPicker = {},
                    onInsertImagePicker = {},
                    audio = if (withAudio) DesktopAudioSession else null,
                )
            }
        }
        return try {
            Snapshot.sendApplyNotifications()
            requireNotNull(scene.render().encodeToData()?.bytes) { "Skia produced no PNG" }
        } finally {
            scene.close()
        }
    }

    private fun image(png: ByteArray) = ImageIO.read(ByteArrayInputStream(png))

    private companion object {
        const val SCENE_WIDTH = 1000
    }
}
