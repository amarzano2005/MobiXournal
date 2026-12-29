package com.mobixournal.desktop.previews

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.io.ImportPdfRequest
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.DesktopSlider
import com.mobixournal.render.ImportPageSelection

/** Default thumbnail browser height on desktop. */
private val GRID_HEIGHT = 280.dp
private const val MIN_THUMB_DP = 64f
private const val MAX_THUMB_DP = 140f
private const val DEFAULT_THUMB_DP = 82f

/**
 * **The pages of the file, as previews you can pick** — desktop thumbnail browser.
 *
 * The typed range field and this grid share one selection (`request.pages`). Clicking a page toggles it
 * and rewrites the field; `Tab` walks into the cells and `Space`/`Enter` toggles them while holding focus
 * through [WindowKeys.focusControl]. Paper previews use [DesktopTheme.previewPaper] with the page number
 * placed cleanly below the sheet instead of overlaid on top of the content.
 */
@Composable
internal fun ImportPdfPagesGrid(
    request: ImportPdfRequest,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
    modifier: Modifier = Modifier,
    gridHeight: Dp = GRID_HEIGHT,
) {
    val cache = remember(request.file) { DesktopPdfThumbnails(request.file) }
    DisposableEffect(cache) { onDispose { cache.close() } }
    val chosen = request.chosen.orEmpty().toSet()
    var thumbSizeDp by remember { mutableFloatStateOf(DEFAULT_THUMB_DP) }

    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${chosen.size} / ${request.pageCount} selected",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
            )
            Spacer(Modifier.weight(1f))
            Text("Size", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            Spacer(Modifier.width(8.dp))
            DesktopSlider(
                value = thumbSizeDp,
                range = MIN_THUMB_DP..MAX_THUMB_DP,
                onValueChange = { thumbSizeDp = it },
                slim = true,
                modifier = Modifier.width(76.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.borderSubtle))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = thumbSizeDp.dp),
            modifier = Modifier.fillMaxWidth().height(gridHeight),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(request.pageCount) { index ->
                PageCell(
                    page = index,
                    selected = index in chosen,
                    image = cache[index],
                    onToggle = {
                        onEdit {
                            it.copy(pages = ImportPageSelection.text(ImportPageSelection.toggle(request.chosen.orEmpty(), index)))
                        }
                    },
                    onShown = { cache.request(index) },
                )
            }
        }
    }
}

/** One page: crisp paper preview (or neutral loading sheet), accent ring when selected, number below. */
@Composable
private fun PageCell(
    page: Int,
    selected: Boolean,
    image: ImageBitmap?,
    onToggle: () -> Unit,
    onShown: () -> Unit,
) {
    LaunchedEffect(page) { onShown() }
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusControl(owner, it.isFocused)
            }
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = pageLabel(page, selected) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val borderWidth = if (selected || showFocus) 2.dp else 1.dp
        val borderColor = when {
            showFocus || selected -> DesktopTheme.accent
            else -> DesktopTheme.borderSubtle
        }
        val paperFill = if (image != null) DesktopTheme.previewPaper else DesktopTheme.control
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .graphicsLayer { alpha = if (selected || image == null) 1f else 0.45f }
                .background(paperFill)
                .border(borderWidth, borderColor),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            "${page + 1}",
            color = if (selected) DesktopTheme.ink else DesktopTheme.inkMuted,
            style = DesktopTheme.numeric.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        )
    }
}

/** "Page 3" / "Page 3, selected" — spoken label for accessibility. */
private fun pageLabel(page: Int, selected: Boolean): String =
    if (selected) "Page ${page + 1}, selected" else "Page ${page + 1}"
