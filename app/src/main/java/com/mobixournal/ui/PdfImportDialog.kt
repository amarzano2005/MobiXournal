package com.mobixournal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ImportCardLayout
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.PageRangePlan
import com.mobixournal.ui.theme.InWindowFloatingDialog
import com.mobixournal.ui.theme.SmoothExpandVisibility
import java.io.File

/**
 * "Import PDF", asked **after** the file has been read: which of its pages, and where they go.
 *
 * Adapts between a wide two-column studio on tablets (`screenWidthDp >= 600`) — where the thumbnail grid
 * stretches to match the controls column — and a single-column scrollable layout on phones.
 */
@Composable
fun ImportPdfDialog(
    request: PdfImportPrompt,
    merging: Boolean,
    onEdit: ((PdfImportPrompt) -> PdfImportPrompt) -> Unit,
    onConfirm: (ImportPdfMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val mode = request.mode
    val relinking = request.relinkMissingPdf
    val usable = relinking || request.chosen != null
    val scroll = rememberScrollState()
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val twoColumn = screenWidth >= 600
    val compact = ImportCardLayout.stacked(
        ImportCardLayout.cardWidth(screenWidth.toFloat()),
        LocalDensity.current.fontScale,
    )
    val widthMod = if (twoColumn) {
        Modifier.fillMaxWidth(0.92f).widthIn(max = 820.dp)
    } else {
        Modifier.widthIn(max = 420.dp).fillMaxWidth()
    }
    InWindowFloatingDialog(
        onDismissRequest = onDismiss,
        widthModifier = widthMod,
        scrollable = false,
    ) {
        ImportPdfHeading(request)
        Spacer(Modifier.height(16.dp))
        BoxWithConstraints(modifier = Modifier.weight(1f, fill = false)) {
            ImportDialogBody(
                request = request,
                merging = merging,
                twoColumn = twoColumn,
                onEdit = onEdit,
                modifier = Modifier.heightIn(max = maxHeight).verticalScroll(scroll),
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ImportFooterActions(
                mode = mode,
                count = request.count,
                relinking = relinking,
                usable = usable,
                compact = compact,
                onConfirm = { onConfirm(mode) },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun ImportPdfHeading(request: PdfImportPrompt) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.error.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ChromeGlyph.PDF.imageVector(),
                contentDescription = null,
                tint = scheme.error,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text("Import PDF", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "${request.name} · ${pagesLabel(request.pageCount)} · ${fileSizeLabel(request.file)}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ImportDialogBody(
    request: PdfImportPrompt,
    merging: Boolean,
    twoColumn: Boolean,
    onEdit: ((PdfImportPrompt) -> PdfImportPrompt) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (twoColumn) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top,
        ) {
            ImportControlsColumn(
                request = request,
                merging = merging,
                scrollToBookmarkOnExpand = false,
                onEdit = onEdit,
                modifier = Modifier.width(320.dp),
            )
            ImportGridPanel(
                request = request,
                onEdit = onEdit,
                modifier = Modifier.weight(1f).height(370.dp),
                gridModifier = Modifier.weight(1f),
            )
        }
    } else {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ImportControlsColumn(
                request = request,
                merging = merging,
                scrollToBookmarkOnExpand = true,
                onEdit = onEdit,
            )
            ImportGridPanel(
                request = request,
                onEdit = onEdit,
                modifier = Modifier.fillMaxWidth(),
                gridModifier = Modifier.height(190.dp),
            )
        }
    }
}

@Composable
private fun ImportControlsColumn(
    request: PdfImportPrompt,
    merging: Boolean,
    scrollToBookmarkOnExpand: Boolean,
    onEdit: ((PdfImportPrompt) -> PdfImportPrompt) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mode = request.mode
    val relinking = request.relinkMissingPdf
    val invalid = (request.range as? PageRangePlan.Invalid)?.message
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SectionLabel("Destination")
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (request.missingPdfBackground) {
                ImportOptionCard(
                    selected = relinking,
                    glyph = ChromeGlyph.PDF,
                    title = "Re-link missing PDF",
                    subtitle = "Attaches this PDF to existing blank PDF pages.",
                    isRadio = true,
                    onClick = { onEdit { it.copy(relinkMissingPdf = true) } },
                )
            }
            ImportOptionCard(
                selected = !relinking && mode == ImportPdfMode.APPEND,
                glyph = ChromeGlyph.ADD,
                title = "Add to this document",
                subtitle = "Inserts after the current page.",
                isRadio = true,
                onClick = { onEdit { it.copy(mode = ImportPdfMode.APPEND, relinkMissingPdf = false) } },
            )
            ImportOptionCard(
                selected = !relinking && mode == ImportPdfMode.REPLACE,
                glyph = ChromeGlyph.SWAP_VERT,
                title = "Replace this document",
                subtitle = "Creates a fresh notebook.",
                isRadio = true,
                onClick = { onEdit { it.copy(mode = ImportPdfMode.REPLACE, relinkMissingPdf = false) } },
            )
        }
        if (relinking) {
            Text(
                "Existing PDF pages and annotations will be preserved.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        } else {
            SectionLabel("Page range", Modifier.padding(top = 2.dp))
            PagesField(request = request, error = invalid, onEdit = onEdit)
            if (invalid != null) {
                Text(invalid, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        SectionLabel("Options", Modifier.padding(top = 2.dp))
        ImportOptionCard(
            selected = request.embedPdf,
            glyph = ChromeGlyph.SAVE,
            title = "Embed PDF in document",
            subtitle = "Stores ${fileSizeLabel(request.file)} inside the notebook.",
            isRadio = false,
            onClick = { onEdit { it.copy(embedPdf = !it.embedPdf) } },
        )
        if (!relinking) {
            BookmarkField(
                request = request,
                scrollIntoViewOnExpand = scrollToBookmarkOnExpand,
                onEdit = onEdit,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun ImportOptionCard(
    selected: Boolean,
    glyph: ChromeGlyph,
    title: String,
    subtitle: String,
    isRadio: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) scheme.primaryContainer.copy(alpha = 0.42f) else scheme.surfaceVariant.copy(alpha = 0.35f))
            .border(1.dp, if (selected) scheme.primary else scheme.outlineVariant, shape)
            .clickable(role = if (isRadio) Role.RadioButton else Role.Checkbox, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (selected) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = glyph.imageVector(),
                contentDescription = null,
                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isRadio) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.size(20.dp))
        } else {
            Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookmarkField(
    request: PdfImportPrompt,
    scrollIntoViewOnExpand: Boolean,
    onEdit: ((PdfImportPrompt) -> PdfImportPrompt) -> Unit,
) {
    val bringIntoView = androidx.compose.runtime.remember { BringIntoViewRequester() }
    LaunchedEffect(request.bookmark, scrollIntoViewOnExpand) {
        if (request.bookmark && scrollIntoViewOnExpand) {
            kotlinx.coroutines.delay(150L)
            androidx.compose.runtime.withFrameNanos { }
            bringIntoView.bringIntoView()
        }
    }
    Column(Modifier.fillMaxWidth()) {
        ImportOptionCard(
            selected = request.bookmark,
            glyph = ChromeGlyph.BOOKMARK,
            title = "Create bookmark",
            subtitle = "Jumps to the first imported page.",
            isRadio = false,
            onClick = { onEdit { it.copy(bookmark = !it.bookmark) } },
        )
        SmoothExpandVisibility(visible = request.bookmark) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = request.bookmarkTitle,
                    onValueChange = { title -> onEdit { it.copy(bookmarkTitle = title.take(80)) } },
                    label = { Text("Bookmark title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView),
                )
            }
        }
    }
}

@Composable
private fun ImportGridPanel(
    request: PdfImportPrompt,
    onEdit: ((PdfImportPrompt) -> PdfImportPrompt) -> Unit,
    modifier: Modifier = Modifier,
    gridModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(scheme.surfaceVariant.copy(alpha = 0.25f))
            .border(1.dp, scheme.outlineVariant, shape)
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
    ) {
        ImportPagesGrid(
            prompt = request,
            onPages = { pages -> onEdit { it.copy(pages = pages) } },
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            gridModifier = gridModifier,
        )
    }
}

@Composable
private fun PagesField(
    request: PdfImportPrompt,
    error: String?,
    onEdit: ((PdfImportPrompt) -> PdfImportPrompt) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = request.pages,
            onValueChange = { typed ->
                onEdit { it.copy(pages = typed.filter { c -> c.isDigit() || c == ',' || c == '-' || c == ' ' }.take(60)) }
            },
            label = { Text("Pages") },
            singleLine = true,
            isError = error != null,
            modifier = Modifier.weight(1f).then(
                if (error == null) Modifier else Modifier.semantics { this.error(error) }
            ),
        )
        Text(
            text = selectionReadout(request),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ImportFooterActions(
    mode: ImportPdfMode,
    count: Int,
    relinking: Boolean,
    usable: Boolean,
    compact: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (compact) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = onConfirm, enabled = usable, modifier = Modifier.fillMaxWidth()) {
                Text(if (relinking) "Re-link PDF" else confirmLabel(mode, count))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Button(onClick = onConfirm, enabled = usable) { Text(if (relinking) "Re-link PDF" else confirmLabel(mode, count)) }
        }
    }
}

private fun selectionReadout(request: PdfImportPrompt): String {
    val chosen = request.count
    return if (chosen == 0) "0 of ${request.pageCount}" else "$chosen of ${request.pageCount}"
}

private fun confirmLabel(mode: ImportPdfMode, count: Int): String = when (mode) {
    ImportPdfMode.APPEND -> if (count > 0) "Add $count ${if (count == 1) "page" else "pages"}" else "Add pages"
    ImportPdfMode.REPLACE -> if (count > 0) "Replace with $count ${if (count == 1) "page" else "pages"}" else "Replace pages"
}

private fun pagesLabel(count: Int): String = if (count == 1) "1 page" else "$count pages"

private fun fileSizeLabel(file: File): String {
    val bytes = file.length()
    val sizeMb = bytes / (1024.0 * 1024.0)
    return if (sizeMb >= 1.0) "%.1f MB".format(sizeMb) else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}
