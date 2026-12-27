package com.mobixournal.desktop.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.glassSurface
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Callbacks for the right-click context menu on a [TabStrip] tab. */
internal data class TabContextActions(
    val onClose: () -> Unit = {},
    val onCloseOthers: () -> Unit = {},
    val onRename: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onSaveAs: () -> Unit = {},
    val onExportPdf: () -> Unit = {},
    val onCopyPath: () -> Unit = {},
)

/** Build the ordered entries for a tab's right-click context menu. */
internal fun buildTabContextItems(
    tab: DesktopTab,
    tabCount: Int,
    actions: TabContextActions,
    documentRed: Color? = null,
): List<MenuBarEntry> {
    val canWrite = !tab.document.readOnly
    val canCopyPath = !tab.unsaved && tab.file.path.isNotBlank()
    return listOf(
        MenuBarEntry.Item("close", "Close", ChromeGlyph.CLOSE, shortcut = "Ctrl+W", onClick = actions.onClose),
        MenuBarEntry.Item(
            "close_others",
            "Close others",
            enabled = tabCount > 1,
            onClick = actions.onCloseOthers,
        ),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("rename", "Rename", ChromeGlyph.EDIT, onClick = actions.onRename),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("save", "Save", ChromeGlyph.SAVE, shortcut = "Ctrl+S", enabled = tab.canSave, onClick = actions.onSave),
        MenuBarEntry.Item("save_as", "Save As\u2026", ChromeGlyph.SAVE_AS, shortcut = "Ctrl+Shift+S", enabled = canWrite, onClick = actions.onSaveAs),
        MenuBarEntry.Item(
            "export_pdf",
            "Export PDF\u2026",
            ChromeGlyph.PDF,
            iconTone = documentRed,
            shortcut = "Ctrl+E",
            enabled = canWrite,
            onClick = actions.onExportPdf,
        ),
        MenuBarEntry.Divider,
        MenuBarEntry.Item("copy_path", "Copy path", ChromeGlyph.COPY, enabled = canCopyPath, onClick = actions.onCopyPath),
    )
}

/** Flat popup panel for a tab's right-click context menu, reusing [MenuRow] and [MenuDivider]. */
@Composable
internal fun TabContextMenuPanel(
    tab: DesktopTab,
    tabCount: Int,
    actions: TabContextActions,
    onDismiss: () -> Unit,
) {
    val items = buildTabContextItems(tab, tabCount, actions, documentRed = DesktopTheme.documentRed)
    Column(Modifier.glassSurface().width(MenuMetrics.width).padding(MenuMetrics.inset)) {
        items.forEach { entry ->
            when (entry) {
                MenuBarEntry.Divider -> MenuDivider()
                is MenuBarEntry.Item -> MenuRow(
                    label = entry.label,
                    glyph = entry.glyph,
                    enabled = entry.enabled,
                    shortcut = entry.shortcut,
                    iconTone = entry.iconTone,
                    onClick = {
                        onDismiss()
                        entry.onClick()
                    },
                )
            }
        }
    }
}

/** Copy [tab]'s backing file path to the system clipboard. */
internal fun copyTabPath(tab: DesktopTab): Boolean {
    if (tab.unsaved || tab.file.path.isBlank()) return false
    return runCatching {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(StringSelection(tab.file.absolutePath), null)
        true
    }.getOrDefault(false)
}
