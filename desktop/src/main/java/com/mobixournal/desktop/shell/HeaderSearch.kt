package com.mobixournal.desktop.shell
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.glyph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph

/**
 * The header's **search field**: the window's one way into `DocumentSearch`.
 *
 * It sits in the band beside the tabs rather than in the sidebar because the sidebar belongs to the
 * pages and can be shut: a search whose field disappears with the page list would be a feature that
 * depends on another one's state. On the flat band the field is the contract's **field**, not a glass
 * capsule (`docs/interface-contract.md` §6): the `panelField` tone, one hairline that turns accent while
 * it is typed in, the catalogue's magnifier on its left and its count and steps on the right.
 *
 * **Keys are the field's own**: `Enter` steps forward, `Shift+Enter` back and `Esc` closes the search, in
 * `onPreviewKeyEvent` so the text field sees the keys before it inserts anything. The global table only
 * owns `Ctrl+F`, which is what opens this.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HeaderSearchField(
    tab: DesktopTab,
    onQuery: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember(tab) { FocusRequester() }
    DesktopTextField(
        value = tab.searchQuery,
        onValueChange = onQuery,
        placeholder = "Search document\u2026",
        height = HEADER_CONTROL,
        typing = true,
        modifier = Modifier
            .width(SEARCH_FIELD_WIDTH)
            // The field's own keys, ahead of the text field: Enter is a step, never a newline, and Esc
            // closes the search instead of leaving the caret where it is.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape -> {
                        onClose()
                        true
                    }
                    event.key == Key.Enter && event.isShiftPressed -> {
                        onPrevious()
                        true
                    }
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                        onNext()
                        true
                    }
                    else -> false
                }
            },
        leadingIcon = {
            Canvas(Modifier.size(14.dp)) {
                drawChromeGlyph(
                    ChromeGlyph.SEARCH,
                    if (tab.searchQuery.isNotBlank()) DesktopTheme.accent else DesktopTheme.inkMuted,
                )
            }
        },
        focusRequester = focus,
        onClear = { onQuery("") },
        clearDescription = "Clear search",
        trailing = { SearchFieldActions(tab, tab.search, onNext, onPrevious) },
    )
    // The field owns the keyboard while the search is **asked for** (`Ctrl+F`) — once per request, not
    // per keystroke, and not on a tab switch, where the reader is looking at the page instead.
    LaunchedEffect(tab, tab.searchOpen) {
        if (tab.searchOpen) focus.requestFocus()
    }
}

/**
 * The field's **answer**, right of its text: the count and the two steps.
 *
 * Everything here belongs to having a query, not to having an answer, so a query still being read keeps
 * its steps on screen. While the walk has not answered *this* query the count is replaced by
 * **Searching…** — `0 / 0` means *this query found nothing*, and printing it over a document still being
 * read was a lie the reader had to wait out (`DesktopTab.isSearchPending`).
 */
@Composable
private fun RowScope.SearchFieldActions(
    tab: DesktopTab,
    search: DesktopSearch,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    if (tab.searchQuery.isEmpty()) return
    Spacer(Modifier.width(4.dp))
    if (tab.isSearchPending) {
        Text("Searching\u2026", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
    } else {
        Text(
            "${search.position} / ${search.total}",
            color = if (search.total == 0) DesktopTheme.inkMuted else DesktopTheme.inkSecondary,
            style = DesktopTheme.numeric,
        )
    }
    Spacer(Modifier.width(2.dp))
    // The two steps, for a mouse: `Enter` and `Shift+Enter` are the same commands, and both move the sheet
    // to the word (`DesktopSearchCommands.stepSearch`). Up is "earlier in the document", the direction the
    // results list is read in. They are greyed while the answer on hand is the *previous* query's, so a step
    // cannot walk a list the counter is not showing.
    val canStep = !tab.isSearchPending && search.total > 0
    SearchStepButton(ChromeGlyph.CHEVRON_UP, "Previous match", canStep, onPrevious)
    SearchStepButton(ChromeGlyph.CHEVRON_DOWN, "Next match", canStep, onNext)
}

/**
 * One of the field's two steps: a catalogue chevron, muted while there is nothing to step to. It is the
 * same command the keys run, so the arrows cannot walk a list the counter disagrees with.
 */
@Composable
private fun SearchStepButton(glyph: ChromeGlyph, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(16.dp)
            // The window's own hover step, drawn **with** the shape (`docs/interface-contract.md` §6): a
            // 4 dp control corner, the same corner every command and field on the band wears.
            .hoverFill(DesktopTheme.controlShape)
            .clickable(enabled = enabled) { onClick() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawChromeGlyph(glyph, if (enabled) DesktopTheme.inkSecondary else DesktopTheme.inkMuted)
        }
    }
}

/**
 * How much of the band the field takes: wide enough for a phrase **and its two steps**, narrow enough to
 * leave the tabs room (200 dp, down from the 284 dp capsule the band used to carry).
 */
private val SEARCH_FIELD_WIDTH = 200.dp

/**
 * Real inline search field mounted inside the 32 dp unified title bar.
 *
 * Shows `PointerIcon.Text` across the whole box, expands smoothly from `168 dp` to `260 dp` while
 * focused or carrying a query, and renders compact match count, previous/next, and clear controls
 * inline so searching never opens a second bar above the canvas.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TitleBarSearchField(
    tab: DesktopTab,
    onQuery: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    chromeTracker: TitleBarChromeTracker? = null,
) {
    val focus = remember(tab) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember(tab) { mutableStateOf(false) }
    val owner = remember(tab) { Any() }
    DisposableEffect(owner) {
        onDispose {
            chromeTracker?.searchFocused = false
            WindowKeys.focusControl(owner, false)
            WindowKeys.focusField(owner, false)
        }
    }
    LaunchedEffect(tab, tab.searchFocusNonce) {
        if (tab.searchFocusNonce > 0) runCatching { focus.requestFocus() }
    }

    val active = focused || tab.searchQuery.isNotEmpty()
    val width = if (active) TITLE_BAR_SEARCH_ACTIVE_WIDTH else TITLE_BAR_SEARCH_REST_WIDTH
    val borderColor = when {
        focused -> DesktopTheme.accent
        hovered -> DesktopTheme.inkMuted
        else -> DesktopTheme.titleSearchBorder
    }
    val iconTint = if (tab.searchQuery.isNotBlank()) DesktopTheme.accent else DesktopTheme.inkMuted

    Row(
        modifier
            .width(width)
            .height(MenuBarMetrics.findPillHeight)
            .onGloballyPositioned { chromeTracker?.searchRect = it.boundsInRoot() }
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.headerBand, DesktopTheme.controlShape)
            .border(1.dp, borderColor, DesktopTheme.controlShape)
            .pointerHoverIcon(PointerIcon.Text)
            .hoverable(interactions)
            .pointerInput(focus) { detectTapGestures { runCatching { focus.requestFocus() } } }
            .padding(start = 7.dp, end = if (active) 3.dp else 7.dp)
            .semantics { contentDescription = "Find in document" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.SEARCH, iconTint)
        }
        TitleBarSearchInput(
            query = tab.searchQuery,
            focus = focus,
            owner = owner,
            onQuery = onQuery,
            onNext = onNext,
            onPrevious = onPrevious,
            onClose = {
                onClose()
                focusManager.clearFocus()
            },
            onFocusChanged = { hasFocus ->
                focused = hasFocus
                chromeTracker?.searchFocused = hasFocus
                if (hasFocus) tab.searchOpen = true
                else if (tab.searchQuery.isEmpty()) tab.searchOpen = false
            },
            modifier = Modifier.weight(1f),
        )
        TitleBarSearchTrailing(
            tab = tab,
            focused = focused,
            onNext = onNext,
            onPrevious = onPrevious,
            onClose = {
                onClose()
                focusManager.clearFocus()
            },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TitleBarSearchInput(
    query: String,
    focus: FocusRequester,
    owner: Any,
    onQuery: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = DesktopTheme.field.copy(color = DesktopTheme.ink),
        cursorBrush = SolidColor(DesktopTheme.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onNext() }),
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged {
                val hasFocus = it.hasFocus
                WindowKeys.focusControl(owner, hasFocus)
                WindowKeys.focusField(owner, hasFocus)
                onFocusChanged(hasFocus)
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape -> { onClose(); true }
                    event.key == Key.Enter && event.isShiftPressed -> { onPrevious(); true }
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> { onNext(); true }
                    else -> false
                }
            }
            .semantics { contentDescription = "Search document" },
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = "Find\u2026",
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.field,
                        maxLines = 1,
                    )
                }
                inner()
            }
        },
    )
}

@Composable
private fun TitleBarSearchTrailing(
    tab: DesktopTab,
    focused: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
) {
    if (!focused && tab.searchQuery.isEmpty()) {
        Text("Ctrl+F", color = DesktopTheme.inkMuted, style = DesktopTheme.handleLabel, maxLines = 1)
        return
    }
    if (tab.searchQuery.isEmpty()) {
        TitleBarSearchIconButton(DesktopChromeGlyph.CLOSE, "Close search", true, onClose)
        return
    }
    val search = tab.search
    val canStep = !tab.isSearchPending && search.total > 0
    val countText = when {
        tab.isSearchPending -> "\u2026"
        search.total == 0 -> "0/0"
        else -> "${search.position}/${search.total}"
    }
    Text(
        text = countText,
        color = if (tab.isSearchPending || search.total == 0) DesktopTheme.inkMuted else DesktopTheme.inkSecondary,
        style = DesktopTheme.numeric,
        maxLines = 1,
        softWrap = false,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        TitleBarSearchIconButton(DesktopChromeGlyph.CHEVRON_UP, "Previous match", canStep, onPrevious)
        TitleBarSearchIconButton(DesktopChromeGlyph.CHEVRON_DOWN, "Next match", canStep, onNext)
        TitleBarSearchIconButton(DesktopChromeGlyph.CLOSE, "Close search", true, onClose)
    }
}

@Composable
private fun TitleBarSearchIconButton(
    glyph: DesktopChromeGlyph,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(16.dp)
            .clip(DesktopTheme.controlShape)
            .pointerHoverIcon(PointerIcon.Default)
            .then(if (enabled) Modifier.hoverFill(DesktopTheme.controlShape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(10.dp)) {
            drawDesktopChromeGlyph(glyph, if (enabled) DesktopTheme.inkSecondary else DesktopTheme.inkMuted)
        }
    }
}

private val TITLE_BAR_SEARCH_REST_WIDTH = 168.dp
private val TITLE_BAR_SEARCH_ACTIVE_WIDTH = 260.dp
