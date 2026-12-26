package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopGroupBox
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Classic GTK3 centered workstation entry card shown when no document is open.
 *
 * Keeps primary actions (`New Notebook`, `Open File…`, `Import PDF…`, optional `Recovery`) in a
 * crisp left sidebar column and structured `Recent documents` rows on the right, stacking cleanly
 * on narrow windows.
 */
@Composable
internal fun EntryScreen(
    state: DesktopShellState,
    onOpen: () -> Unit,
    onImportPdf: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val revision = DesktopOpens.recentsRevision
    val cards = remember(revision, state) { state.entryCards() }
    val pendingCards = remember(cards) { cards.filter { it.fromPreviousSession } }

    Box(Modifier.fillMaxSize().background(DesktopTheme.desk)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val room = maxHeight
            val deskWidth = maxWidth
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = room)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val cardModifier = Modifier
                    .widthIn(max = ENTRY_CARD_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .glassSurface(fill = DesktopTheme.glass, cornerRadius = DesktopTheme.surfaceRadius)
                val dividerColor = DesktopTheme.borderSubtle
                if (deskWidth < NARROW_CARD_DP.dp) {
                    Column(cardModifier) {
                        EntryActionsPane(
                            modifier = Modifier.fillMaxWidth(),
                            pendingCards = pendingCards,
                            onNew = { state.startFreshSession() },
                            onOpen = onOpen,
                            onImportPdf = onImportPdf,
                            onRestore = { state.restoreLastSession() },
                            onDiscardRecovery = { pendingCards.forEach { state.forgetEntry(it) } },
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
                        RecentDocumentsPane(
                            cards = cards,
                            modifier = Modifier.fillMaxWidth(),
                            onOpenCard = { card -> state.openEntry(card, scope) },
                            onRemoveCard = { card -> state.forgetEntry(card) },
                        )
                    }
                } else {
                    Row(
                        cardModifier.drawBehind {
                            val x = ACTIONS_WIDTH_DP.dp.toPx()
                            val stroke = 1.dp.toPx()
                            drawLine(dividerColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
                        },
                    ) {
                        EntryActionsPane(
                            modifier = Modifier.width(ACTIONS_WIDTH_DP.dp),
                            pendingCards = pendingCards,
                            onNew = { state.startFreshSession() },
                            onOpen = onOpen,
                            onImportPdf = onImportPdf,
                            onRestore = { state.restoreLastSession() },
                            onDiscardRecovery = { pendingCards.forEach { state.forgetEntry(it) } },
                        )
                        RecentDocumentsPane(
                            cards = cards,
                            modifier = Modifier.weight(1f),
                            onOpenCard = { card -> state.openEntry(card, scope) },
                            onRemoveCard = { card -> state.forgetEntry(card) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryActionsPane(
    modifier: Modifier,
    pendingCards: List<EntryCard>,
    onNew: () -> Unit,
    onOpen: () -> Unit,
    onImportPdf: () -> Unit,
    onRestore: () -> Unit,
    onDiscardRecovery: () -> Unit,
) {
    Column(
        modifier = modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("MobiXournal", color = DesktopTheme.ink, style = DesktopTheme.title)
            Text(
                "Note-taking & PDF Annotation",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryActionButton("New Notebook", "Ctrl+N", DesktopChromeGlyph.NEW, DesktopButtonVariant.Primary, onNew)
            EntryActionButton("Open File\u2026", "Ctrl+O", DesktopChromeGlyph.OPEN, DesktopButtonVariant.Secondary, onOpen)
            EntryActionButton("Import PDF\u2026", null, DesktopChromeGlyph.PDF, DesktopButtonVariant.Secondary, onImportPdf)
        }
        if (pendingCards.isNotEmpty()) {
            val noun = if (pendingCards.size == 1) "document" else "documents"
            DesktopGroupBox("Recovery", itemSpacing = 8.dp) {
                Text(
                    "${pendingCards.size} unsaved $noun from the previous session.",
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.label,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopButton(
                        label = "Restore",
                        variant = DesktopButtonVariant.Secondary,
                        minHeight = 26.dp,
                        style = DesktopTheme.label,
                        modifier = Modifier.weight(1f),
                        onClick = onRestore,
                    )
                    DesktopButton(
                        label = "Discard",
                        variant = DesktopButtonVariant.Destructive,
                        minHeight = 26.dp,
                        style = DesktopTheme.label,
                        modifier = Modifier.weight(1f),
                        onClick = onDiscardRecovery,
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryActionButton(
    label: String,
    shortcut: String?,
    glyph: DesktopChromeGlyph,
    variant: DesktopButtonVariant,
    onClick: () -> Unit,
) {
    val primary = variant == DesktopButtonVariant.Primary
    val glyphColor = if (primary) DesktopTheme.onAccent else DesktopTheme.chromeInk
    val hintColor = if (primary) DesktopTheme.onAccent.copy(alpha = 0.80f) else DesktopTheme.inkMuted
    DesktopButton(
        label = label,
        variant = variant,
        modifier = Modifier.fillMaxWidth(),
        minHeight = 32.dp,
        style = DesktopTheme.body,
        onClick = onClick,
        leadingIcon = {
            Canvas(Modifier.size(15.dp)) { drawDesktopChromeGlyph(glyph, glyphColor) }
        },
        trailing = shortcut?.let {
            {
                Text(
                    text = it,
                    color = hintColor,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
    )
}

@Composable
private fun RecentDocumentsPane(
    cards: List<EntryCard>,
    modifier: Modifier,
    onOpenCard: (EntryCard) -> Unit,
    onRemoveCard: (EntryCard) -> Unit,
) {
    Box(modifier.padding(20.dp)) {
        DesktopGroupBox("Recent documents", itemSpacing = 2.dp) {
            if (cards.isEmpty()) {
                Text(
                    "No recent documents yet. Create a new notebook or open an existing .mobix or .xopp file.",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.body,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                cards.forEachIndexed { index, card ->
                    if (index > 0) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.borderSubtle.copy(alpha = 0.55f)))
                    }
                    RecentDocumentRow(
                        card = card,
                        onOpen = { onOpenCard(card) },
                        onRemove = { onRemoveCard(card) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentDocumentRow(
    card: EntryCard,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val previewKey = "${card.id}:${card.file.lastModified()}:row"
    var preview by remember(previewKey) { mutableStateOf(PREVIEWS[previewKey]) }
    LaunchedEffect(previewKey) {
        if (preview != null) return@LaunchedEffect
        val painted = withContext(PREVIEW_PAINT) { runCatching { firstPageOf(card, 52f) }.getOrNull() }
        if (painted != null) {
            PREVIEWS[previewKey] = painted
            preview = painted
        }
    }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val ext = card.file.extension.lowercase(Locale.ROOT)
    val folderPath = remember(card.file) { abbreviateFolderPath(card.file.parentFile) }
    val relativeDate = remember(card.file.lastModified()) { formatRelativeModified(card.file.lastModified()) }

    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .hoverable(interactions)
            .clickable(
                interactionSource = interactions,
                indication = null,
                role = Role.Button,
                onClick = onOpen,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RecentDocumentThumbnail(preview = preview, highlighted = hovered || showFocus)
        RecentDocumentMeta(card = card, ext = ext, folderPath = folderPath, modifier = Modifier.weight(1f))
        Text(
            text = relativeDate,
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
            softWrap = false,
        )
        Box(Modifier.size(REMOVE_TOUCH_DP.dp), contentAlignment = Alignment.Center) {
            if (hovered || showFocus) {
                RemoveButton(onRemove)
            }
        }
    }
}

@Composable
private fun RecentDocumentMeta(
    card: EntryCard,
    ext: String,
    folderPath: String,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = card.title,
                color = DesktopTheme.ink,
                style = DesktopTheme.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (ext.isNotEmpty()) {
                Text(
                    text = ".$ext",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .background(DesktopTheme.panelField, DesktopTheme.controlShape)
                        .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (card.fromPreviousSession) {
                Text(
                    text = "Recovered",
                    color = DesktopTheme.guide,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (folderPath.isNotEmpty()) {
            Text(
                text = folderPath,
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentDocumentThumbnail(preview: ImageBitmap?, highlighted: Boolean) {
    Box(
        Modifier
            .width(26.dp)
            .height(34.dp)
            .background(DesktopTheme.popupSurface)
            .border(1.dp, if (highlighted) DesktopTheme.border else DesktopTheme.borderSubtle),
    ) {
        preview?.let { bitmap ->
            Canvas(Modifier.fillMaxSize()) {
                drawImage(bitmap, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            }
        }
    }
}

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(REMOVE_TOUCH_DP.dp)
            .clip(DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(REMOVE_GLYPH_DP.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.inkSecondary)
        }
    }
}

private fun abbreviateFolderPath(folder: File?): String {
    if (folder == null) return ""
    val raw = folder.path
    val home = System.getProperty("user.home").orEmpty()
    return if (home.isNotEmpty() && raw.startsWith(home, ignoreCase = true)) {
        "~" + raw.substring(home.length)
    } else {
        raw
    }
}

private fun formatRelativeModified(lastModifiedMs: Long): String {
    if (lastModifiedMs <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - lastModifiedMs).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 2L -> "Just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        days == 1L -> "Yesterday"
        days < 7L -> "${days}d ago"
        else -> SimpleDateFormat("MMM d", Locale.ENGLISH).format(Date(lastModifiedMs))
    }
}

private suspend fun firstPageOf(card: EntryCard, widthDp: Float): ImageBitmap? {
    val pending = card.recovery
    val document = runCatching {
        if (pending != null) DocumentLoader.loadRecovered(pending.snapshot, pending.origin)
        else DocumentLoader.load(card.file)
    }.getOrNull() ?: return null
    return try {
        val page = runCatching { document.page(0) }.getOrNull() ?: return null
        if (page.width <= 0.0) return null
        renderPageBitmap(page, widthDp / page.width.toFloat(), backdrop = document.backdrop)
    } finally {
        runCatching { document.close() }
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val PREVIEW_PAINT = Dispatchers.Default.limitedParallelism(1)

private const val MAX_PREVIEW_CACHE_ENTRIES = 32
private val PREVIEWS: MutableMap<String, ImageBitmap> = java.util.Collections.synchronizedMap(
    object : java.util.LinkedHashMap<String, ImageBitmap>(MAX_PREVIEW_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_PREVIEW_CACHE_ENTRIES
    },
)

private const val REMOVE_TOUCH_DP = 22f
private const val REMOVE_GLYPH_DP = 11f
private const val ENTRY_CARD_MAX_WIDTH_DP = 800f
private const val NARROW_CARD_DP = 680f
private const val ACTIONS_WIDTH_DP = 248f
