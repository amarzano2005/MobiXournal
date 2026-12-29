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
    val onOpenInSplit: (() -> Unit)? = null,
    val onMoveToOtherPane: (() -> Unit)? = null,
    val onMirrorInSplit: (() -> Unit)? = null,
)

/** Build the ordered entries for a tab's right-click context menu. */
internal fun buildTabContextItems(
    tab: DesktopTab,
    tabCount: Int,
    actions: TabContextActions,
    documentRed: Color? = null,
    splitActive: Boolean = false,
): List<MenuBarEntry> {
    val canWrite = !tab.document.readOnly
    val canCopyPath = !tab.unsaved && tab.file.path.isNotBlank()
    return buildList {
        add(MenuBarEntry.Item("close", "Close", ChromeGlyph.CLOSE, shortcut = "Ctrl+W", onClick = actions.onClose))
        add(
            MenuBarEntry.Item(
                "close_others",
                "Close others",
                enabled = tabCount > 1,
                onClick = actions.onCloseOthers,
            ),
        )
        if (!splitActive && (actions.onOpenInSplit != null || actions.onMirrorInSplit != null)) {
            add(MenuBarEntry.Divider)
            actions.onOpenInSplit?.let { openInSplit ->
                add(MenuBarEntry.Item("open_in_split", "Open in split view", ChromeGlyph.MOVE_TO_PANE, onClick = openInSplit))
            }
            actions.onMirrorInSplit?.let { mirror ->
                add(MenuBarEntry.Item("mirror_in_split", "Mirror in split view", ChromeGlyph.MIRROR_PANE, shortcut = "Ctrl+Shift+\\", onClick = mirror))
            }
        } else if (splitActive && (actions.onMoveToOtherPane != null || actions.onMirrorInSplit != null)) {
            add(MenuBarEntry.Divider)
            actions.onMoveToOtherPane?.let { move ->
                add(MenuBarEntry.Item("move_to_pane", "Move to other pane", ChromeGlyph.MOVE_TO_PANE, onClick = move))
            }
            actions.onMirrorInSplit?.let { mirror ->
                add(MenuBarEntry.Item("mirror_other_pane", "Mirror in other pane", ChromeGlyph.MIRROR_PANE, onClick = mirror))
            }
        }
        add(MenuBarEntry.Divider)
        add(MenuBarEntry.Item("rename", "Rename", ChromeGlyph.EDIT, onClick = actions.onRename))
        add(MenuBarEntry.Divider)
        add(MenuBarEntry.Item("save", "Save", ChromeGlyph.SAVE, shortcut = "Ctrl+S", enabled = tab.canSave, onClick = actions.onSave))
        add(MenuBarEntry.Item("save_as", "Save As\u2026", ChromeGlyph.SAVE_AS, shortcut = "Ctrl+Shift+S", enabled = canWrite, onClick = actions.onSaveAs))
        add(
            MenuBarEntry.Item(
                "export_pdf",
                "Export PDF\u2026",
                ChromeGlyph.PDF,
                iconTone = documentRed,
                shortcut = "Ctrl+E",
                enabled = canWrite,
                onClick = actions.onExportPdf,
            ),
        )
        add(MenuBarEntry.Divider)
        add(MenuBarEntry.Item("copy_path", "Copy path", ChromeGlyph.COPY, enabled = canCopyPath, onClick = actions.onCopyPath))
    }
}

/** Flat popup panel for a tab's right-click context menu, reusing [MenuRow] and [MenuDivider]. */
@Composable
internal fun TabContextMenuPanel(
    tab: DesktopTab,
    tabCount: Int,
    actions: TabContextActions,
    onDismiss: () -> Unit,
    splitActive: Boolean = false,
) {
    val items = buildTabContextItems(
        tab,
        tabCount,
        actions,
        documentRed = DesktopTheme.documentRed,
        splitActive = splitActive,
    )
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
