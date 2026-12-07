package com.mobixournal.ui

import androidx.compose.runtime.Composable
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.rememberClosingArgument

/**
 * The **Manage pages** card's host: the floating flag on [EditorUiState.pageRange], the card itself,
 * and the two commands it commits.
 *
 * Both commands go through the canvas's `PageCommands`, so a move or delete is **one** undo step — the
 * same `PageOps` rule the window's panel and the lateral page list use.
 */
@Composable
internal fun PageRangeHost(
    ui: EditorUiState,
    surface: DrawingSurfaceView?,
    pageCount: Int,
    currentPage: Int,
) {
    DialogPresence(ui.pageRange != null) {
        val request = rememberClosingArgument(ui.pageRange) ?: return@DialogPresence
        PageRangeDialog(
            request = request,
            pageCount = pageCount,
            currentPage = currentPage,
            onEdit = { ui.pageRange = it },
            onMove = { selected, target ->
                surface?.pageCommands?.movePages(selected.toSet(), target)
                ui.pageRange = null
            },
            onDelete = { selected ->
                surface?.pageCommands?.removePages(selected.toSet())
                ui.pageRange = null
            },
            onDismiss = { ui.pageRange = null },
        )
    }
}
