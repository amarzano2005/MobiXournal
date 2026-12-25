package com.mobixournal.desktop.io

import com.mobixournal.desktop.previews.ImportPdfPagesGrid
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.DesktopCheckboxRow
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopRadioRow
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.rememberClosingValue

import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.PageRangePlan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val TWO_COLUMN_MIN_WIDTH = 560.dp
private val LEFT_COLUMN_WIDTH = 300.dp
private val STUDIO_GRID_HEIGHT = 304.dp

/**
 * **Where the pages of an imported PDF go** — the two-column desktop studio ([DialogWidth.Studio]).
 *
 * The left column groups **Destination** (`Add to this document` vs `Open in a new tab`), **Page range**,
 * and **Options** (`Embed PDF in document`, `Create bookmark` with conditional title input). The right
 * column gives the full height to the thumbnail grid so multi-hundred-page PDFs remain easy to browse.
 * Narrow or split-screen windows below [TWO_COLUMN_MIN_WIDTH] fall back to a single scrollable column.
 */
@Composable
internal fun ImportPdfDialog(
    request: ImportPdfRequest,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
    onConfirm: (ImportPdfMode) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val picked = request.mode
    val effectiveMode = if (request.chooseMode) picked else ImportPdfMode.REPLACE
    val scroll = rememberScrollState()
    DesktopDialogFrame(
        title = "Import PDF",
        width = DialogWidth.StudioWide,
        onDismiss = onCancel,
        modifier = modifier,
        footer = {
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onCancel)
            DesktopButton(
                label = confirmLabel(effectiveMode, request.chosen?.size),
                variant = DesktopButtonVariant.Primary,
                enabled = request.chosen != null,
                onClick = { onConfirm(effectiveMode) },
            )
        },
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            CardHeading(request)
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (maxWidth >= TWO_COLUMN_MIN_WIDTH) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(Modifier.width(LEFT_COLUMN_WIDTH)) {
                            Column(Modifier.fillMaxWidth().padding(end = 10.dp).verticalScroll(scroll)) {
                                ImportControlsColumn(request, picked, onEdit)
                            }
                            DesktopVerticalScrollbar(
                                scroll = scroll,
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            )
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .background(DesktopTheme.glass, DesktopTheme.surfaceShape)
                                .border(1.dp, DesktopTheme.hairline, DesktopTheme.surfaceShape)
                                .padding(12.dp),
                        ) {
                            ImportPdfPagesGrid(
                                request = request,
                                onEdit = onEdit,
                                gridHeight = STUDIO_GRID_HEIGHT,
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                        ImportControlsColumn(request, picked, onEdit)
                        Spacer(Modifier.height(12.dp))
                        ImportPdfPagesGrid(request = request, onEdit = onEdit)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportControlsColumn(
    request: ImportPdfRequest,
    picked: ImportPdfMode,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
) {
    val range = request.range
    if (request.chooseMode) {
        SectionLabel("Destination")
        ModeChoices(
            picked = picked,
            onPick = { mode -> onEdit { it.copy(mode = mode) } },
        )
        Spacer(Modifier.height(16.dp))
    }
    SectionLabel("Page range")
    PagesSection(
        request = request,
        invalidMessage = (range as? PageRangePlan.Invalid)?.message,
        onEdit = onEdit,
    )
    Spacer(Modifier.height(16.dp))
    SectionLabel("Options")
    DesktopCheckboxRow(
        label = "Embed PDF in document",
        note = fileSizeLabel(request.file.length()),
        checked = request.embedPdf,
        onChange = { on -> onEdit { it.copy(embedPdf = on) } },
    )
    Spacer(Modifier.height(6.dp))
    BookmarkSection(request = request, onEdit = onEdit)
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun BookmarkSection(
    request: ImportPdfRequest,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        DesktopCheckboxRow(
            label = "Create bookmark",
            checked = request.bookmark,
            onChange = { on -> onEdit { it.copy(bookmark = on) } },
        )
        if (request.bookmark) {
            Spacer(Modifier.height(6.dp))
            DesktopTextField(
                value = request.bookmarkTitle,
                onValueChange = { title -> onEdit { it.copy(bookmarkTitle = title.take(80)) } },
                placeholder = "Bookmark title",
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp,
            )
        }
    }
}

/** Compact file summary: file name, page count, and size on one scannable line. */
@Composable
private fun CardHeading(request: ImportPdfRequest) {
    val meta = "${pages(request.pageCount)} · ${fileSizeLabel(request.file.length())}"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            request.file.name,
            color = DesktopTheme.ink,
            style = DesktopTheme.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text("·  $meta", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
    }
}

@Composable
private fun PagesSection(
    request: ImportPdfRequest,
    invalidMessage: String?,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).semantics {
                contentDescription = "Pages to import"
                if (invalidMessage != null) this.error(invalidMessage)
            },
        ) {
            DesktopTextField(
                value = request.pages,
                onValueChange = { typed ->
                    onEdit { it.copy(pages = typed.filter { c -> c.isDigit() || c == ',' || c == '-' || c == ' ' }.take(60)) }
                },
                modifier = Modifier.fillMaxWidth(),
                error = invalidMessage != null,
                height = 32.dp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(selectionReadout(request), color = DesktopTheme.inkMuted, style = DesktopTheme.label)
    }
    if (invalidMessage != null) {
        Spacer(Modifier.height(6.dp))
        Text(invalidMessage, color = DesktopTheme.danger, style = DesktopTheme.label)
    }
}

private fun selectionReadout(request: ImportPdfRequest): String {
    val chosen = request.chosen?.size ?: 0
    if (chosen == 0) return "e.g. 2,4-6,9"
    return "$chosen of ${request.pageCount}"
}

@Composable
private fun ModeChoices(picked: ImportPdfMode, onPick: (ImportPdfMode) -> Unit) {
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DesktopRadioRow(
            label = "Add to this document",
            picked = picked == ImportPdfMode.APPEND,
            onPick = { onPick(ImportPdfMode.APPEND) },
        )
        DesktopRadioRow(
            label = "Open in a new tab",
            picked = picked == ImportPdfMode.REPLACE,
            onPick = { onPick(ImportPdfMode.REPLACE) },
        )
    }
}

private fun fileSizeLabel(bytes: Long): String {
    val sizeMb = bytes / (1024.0 * 1024.0)
    return if (sizeMb >= 1.0) "%.1f MB".format(sizeMb) else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}

private fun pages(count: Int): String = if (count == 1) "1 page" else "$count pages"

private fun confirmLabel(mode: ImportPdfMode, count: Int?): String {
    if (count == null || count <= 0) {
        return when (mode) {
            ImportPdfMode.APPEND -> "Add pages"
            ImportPdfMode.REPLACE -> "Open in a new tab"
        }
    }
    val noun = if (count == 1) "page" else "pages"
    return when (mode) {
        ImportPdfMode.APPEND -> "Add $count $noun"
        ImportPdfMode.REPLACE -> "Open $count $noun"
    }
}

@Composable
internal fun BoxScope.ImportPdfHost(state: DesktopShellState) {
    val request = rememberClosingValue(state.importRequest)
    GlassPresence(visible = state.importRequest != null) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            if (request != null) {
                ImportPdfDialog(
                    request = request,
                    onEdit = state::editImportPdf,
                    onConfirm = { mode -> state.confirmImportPdf(mode) },
                    onCancel = { state.cancelImportPdf() },
                )
            }
        }
    }
}
