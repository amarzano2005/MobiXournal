package com.mobixournal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.render.PageManageMode
import com.mobixournal.render.PageManageOutcome
import com.mobixournal.render.PageManagePlans
import com.mobixournal.render.PageManageRequest
import com.mobixournal.render.PageMoveDestination
import com.mobixournal.render.PagePreviewSlot
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.ModalScrim
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.floatingRim
import com.mobixournal.ui.theme.liquidGlassSpringAnimation

/**
 * **Manage pages** — bulk page reordering or deletion in one undoable step.
 *
 * Mirrors the desktop panel through the shared [PageManagePlans]: separate *Move* and *Delete* modes,
 * unified range syntax (`3-5`, `2, 4-6`), unambiguous move placement (*At start*, *Before page*, *After
 * page*, *At end*), and a clickable miniature sheet preview with smooth `DesignTokens.GlassMotion`
 * transitions.
 */
@Composable
internal fun PageRangeDialog(
    request: PageManageRequest,
    pageCount: Int,
    currentPage: Int,
    onEdit: (PageManageRequest) -> Unit,
    onMove: (selected: List<Int>, target: Int) -> Unit,
    onDelete: (selected: List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    val outcome = remember(request, pageCount) { PageManagePlans.evaluate(request, pageCount) }
    val isMove = request.mode == PageManageMode.MOVE
    val closing = LocalFloatingSurfaceClosing.current
    val scrimAlpha by animateFloatAsState(
        targetValue = if (closing) 0f else ModalScrim.alpha,
        animationSpec = tween(
            if (closing) DesignTokens.GlassMotion.DIALOG_FADE_OUT_MS else DesignTokens.GlassMotion.DIALOG_FADE_IN_MS,
        ),
    )
    val scheme = MaterialTheme.colorScheme
    val dialogGlass = ModernTheme.glassSurface(chromeIsDark()).copy(alpha = 0.90f)
    val cardShape = AlertDialogDefaults.shape
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(ModalScrim.copy(alpha = scrimAlpha))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        MaterialTheme(colorScheme = scheme.copy(surface = dialogGlass, surfaceTint = dialogGlass)) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                Column(
                    Modifier
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .liquidGlassSpringAnimation(
                            expanded = !closing,
                            origin = TransformOrigin(0.5f, 0.5f),
                            role = DesignTokens.GlassMotion.SurfaceRole.DIALOG,
                        )
                        .clip(cardShape)
                        .background(dialogGlass, cardShape)
                        .floatingRim(28.dp)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    PageRangeModalBody(
                        request = request,
                        outcome = outcome,
                        isMove = isMove,
                        pageCount = pageCount,
                        currentPage = currentPage,
                        onEdit = onEdit,
                        onMove = onMove,
                        onDelete = onDelete,
                        onDismiss = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun PageRangeModalBody(
    request: PageManageRequest,
    outcome: PageManageOutcome,
    isMove: Boolean,
    pageCount: Int,
    currentPage: Int,
    onEdit: (PageManageRequest) -> Unit,
    onMove: (selected: List<Int>, target: Int) -> Unit,
    onDelete: (selected: List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    Text("Manage pages", style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(4.dp))
    Text(
        "One undoable step \u00b7 $pageCount ${pageWord(pageCount)} in document",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(14.dp))
    AndroidModeSwitcher(request.mode) { next -> onEdit(request.copy(mode = next)) }
    Spacer(Modifier.height(12.dp))
    AndroidPagesSection(
        request = request,
        selectedCount = outcome.selected.size,
        pageCount = pageCount,
        currentPage = currentPage,
        onEdit = onEdit,
    )
    AnimatedVisibility(
        visible = isMove,
        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
            expandVertically(tween(260, easing = FastOutSlowInEasing), expandFrom = Alignment.Top),
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
            shrinkVertically(tween(260, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(12.dp))
            AndroidMoveDestinationSection(request, pageCount, onEdit)
        }
    }
    Spacer(Modifier.height(12.dp))
    AndroidPreviewBox(
        mode = request.mode,
        pageCount = pageCount,
        outcome = outcome,
        onTogglePage = { idx -> onEdit(PageManagePlans.togglePage(request, idx, pageCount)) },
    )
    Spacer(Modifier.height(18.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        AndroidConfirmAction(isMove, outcome, onMove, onDelete)
    }
}

@Composable
private fun AndroidConfirmAction(
    isMove: Boolean,
    outcome: PageManageOutcome,
    onMove: (List<Int>, Int) -> Unit,
    onDelete: (List<Int>) -> Unit,
) {
    AnimatedContent(
        targetState = isMove,
        transitionSpec = {
            fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                fadeOut(tween(180, easing = FastOutSlowInEasing)) using null
        },
    ) { move ->
        if (move) {
            val ready = outcome as? PageManageOutcome.ReadyMove
            val count = ready?.selected?.size ?: 0
            Button(
                enabled = ready != null,
                onClick = { if (ready != null) onMove(ready.selected, ready.targetIndex) },
            ) {
                Icon(ChromeGlyph.SWAP_VERT.imageVector(), null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (ready != null) "Move $count ${pageWord(count)}" else "Move pages")
            }
        } else {
            val ready = outcome as? PageManageOutcome.ReadyDelete
            val count = ready?.selected?.size ?: 0
            Button(
                enabled = ready != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = { if (ready != null) onDelete(ready.selected) },
            ) {
                Icon(ChromeGlyph.DELETE.imageVector(), null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (ready != null) "Delete $count ${pageWord(count)}" else "Delete pages")
            }
        }
    }
}

@Composable
private fun AndroidModeSwitcher(mode: PageManageMode, onSelect: (PageManageMode) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModePill(
            label = "Move",
            glyph = ChromeGlyph.SWAP_VERT,
            selected = mode == PageManageMode.MOVE,
            destructive = false,
            modifier = Modifier.weight(1f),
        ) { onSelect(PageManageMode.MOVE) }
        ModePill(
            label = "Delete",
            glyph = ChromeGlyph.DELETE,
            selected = mode == PageManageMode.DELETE,
            destructive = true,
            modifier = Modifier.weight(1f),
        ) { onSelect(PageManageMode.DELETE) }
    }
}

@Composable
private fun ModePill(
    label: String,
    glyph: ChromeGlyph,
    selected: Boolean,
    destructive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bg = when {
        selected && destructive -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0f)
    }
    val ink = when {
        selected && destructive -> MaterialTheme.colorScheme.onError
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier
            .clip(shape)
            .background(bg, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(glyph.imageVector(), null, Modifier.size(16.dp), tint = ink)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = ink,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun AndroidPagesSection(
    request: PageManageRequest,
    selectedCount: Int,
    pageCount: Int,
    currentPage: Int,
    onEdit: (PageManageRequest) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                ChromeGlyph.DESCRIPTION.imageVector(),
                null,
                Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Pages", style = MaterialTheme.typography.labelLarge)
            Box(
                Modifier
                    .size(4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
            )
            Text(
                "$selectedCount of $pageCount ${pageWord(pageCount)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = request.pages,
                onValueChange = { onEdit(request.copy(pages = it)) },
                singleLine = true,
                placeholder = { Text("e.g. 3-5 or 2, 4-6", style = MaterialTheme.typography.bodySmall) },
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            val currentLabel = "${(currentPage + 1).coerceIn(1, pageCount.coerceAtLeast(1))}"
            OutlinedButton(onClick = { onEdit(request.copy(pages = currentLabel)) }) {
                Text("Current")
            }
        }
    }
}

@Composable
private fun AndroidMoveDestinationSection(
    request: PageManageRequest,
    pageCount: Int,
    onEdit: (PageManageRequest) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text("Place them", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AndroidDestTile("At start", ChromeGlyph.MOVE_TO_START, request.destination == PageMoveDestination.AT_START, Modifier.weight(1f)) {
                onEdit(request.copy(destination = PageMoveDestination.AT_START))
            }
            AndroidDestTile("Before", ChromeGlyph.INSERT_BEFORE, request.destination == PageMoveDestination.BEFORE_PAGE, Modifier.weight(1f)) {
                onEdit(request.copy(destination = PageMoveDestination.BEFORE_PAGE))
            }
            AndroidDestTile("After", ChromeGlyph.INSERT_AFTER, request.destination == PageMoveDestination.AFTER_PAGE, Modifier.weight(1f)) {
                onEdit(request.copy(destination = PageMoveDestination.AFTER_PAGE))
            }
            AndroidDestTile("At end", ChromeGlyph.MOVE_TO_END, request.destination == PageMoveDestination.AT_END, Modifier.weight(1f)) {
                onEdit(request.copy(destination = PageMoveDestination.AT_END))
            }
        }
        val needsAnchor = request.destination == PageMoveDestination.BEFORE_PAGE ||
            request.destination == PageMoveDestination.AFTER_PAGE
        AnimatedVisibility(
            visible = needsAnchor,
            enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                expandVertically(tween(260, easing = FastOutSlowInEasing), expandFrom = Alignment.Top),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                shrinkVertically(tween(260, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top),
        ) {
            val prefix = if (request.destination == PageMoveDestination.BEFORE_PAGE) "Before page" else "After page"
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimatedContent(
                        targetState = prefix,
                        transitionSpec = {
                            fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(180, easing = FastOutSlowInEasing)) using null
                        },
                    ) { label ->
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(
                        value = request.anchorPage,
                        onValueChange = { typed -> onEdit(request.copy(anchorPage = typed.filter(Char::isDigit).take(4))) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.width(84.dp),
                    )
                    Text("of $pageCount", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AndroidDestTile(
    label: String,
    glyph: ChromeGlyph,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bg = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val iconTint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val labelColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, border, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(glyph.imageVector(), null, Modifier.size(18.dp), tint = iconTint)
        Text(
            label,
            color = labelColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AndroidPreviewBox(
    mode: PageManageMode,
    pageCount: Int,
    outcome: PageManageOutcome,
    onTogglePage: (Int) -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val isRefused = outcome is PageManageOutcome.Refused
    val summaryColor = if (isRefused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val summaryGlyph = when {
        isRefused -> ChromeGlyph.INFO
        mode == PageManageMode.DELETE -> ChromeGlyph.DELETE
        else -> ChromeGlyph.SWAP_VERT
    }
    val summaryText = when (outcome) {
        is PageManageOutcome.ReadyMove -> outcome.summary
        is PageManageOutcome.ReadyDelete -> outcome.summary
        is PageManageOutcome.Refused -> outcome.message
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedContent(
            targetState = Triple(summaryGlyph, summaryColor, summaryText),
            transitionSpec = {
                fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(180, easing = FastOutSlowInEasing)) using
                    SizeTransform(clip = false) { _, _ -> tween<IntSize>(260, easing = FastOutSlowInEasing) }
            },
        ) { (glyph, color, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(glyph.imageVector(), null, Modifier.size(16.dp), tint = color)
                Text(text, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            }
        }
        val baseOrder = (outcome as? PageManageOutcome.ReadyMove)?.previewOrder ?: (0 until pageCount).toList()
        val selectedSet = outcome.selected.toSet()
        val slots = PageManagePlans.previewWindow(baseOrder, selectedSet, maxVisible = 10)
        val insertionStart = (outcome as? PageManageOutcome.ReadyMove)?.targetIndex
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            slots.forEach { slot ->
                when (slot) {
                    PagePreviewSlot.Ellipsis -> Text(
                        "\u2026",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 10.dp),
                    )
                    is PagePreviewSlot.Sheet -> {
                        val posInOrder = baseOrder.indexOf(slot.pageIndex)
                        if (insertionStart != null && posInOrder == insertionStart) {
                            Box(
                                Modifier
                                    .width(2.dp)
                                    .height(36.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.dp)),
                            )
                        }
                        AndroidPreviewSheet(
                            pageIndex = slot.pageIndex,
                            selected = slot.pageIndex in selectedSet,
                            deleteMode = mode == PageManageMode.DELETE,
                            dimmed = isRefused && slot.pageIndex !in selectedSet,
                            onClick = { onTogglePage(slot.pageIndex) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidPreviewSheet(
    pageIndex: Int,
    selected: Boolean,
    deleteMode: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(5.dp)
    val bg = when {
        selected && deleteMode -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surface
    }
    val border = when {
        selected && deleteMode -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val ink = when {
        selected && deleteMode -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val alpha = if (dimmed) 0.55f else 1f
    Box(
        Modifier
            .size(width = 28.dp, height = 36.dp)
            .alpha(alpha)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, border, shape)
            .clickable(role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${pageIndex + 1}",
            color = ink,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (selected && deleteMode) TextDecoration.LineThrough else TextDecoration.None,
            ),
        )
    }
}

private fun pageWord(count: Int): String = if (count == 1) "page" else "pages"
