package com.mobixournal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.floatingRim
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberPopupPanelColor
import com.mobixournal.ui.theme.rememberGlassSurfaceColor
import com.mobixournal.ui.theme.rememberToolbarColor

/**
 * The vertical control rail down its docked edge (left or right): the tool slots, the one
 * **Colour & size** slot (three favourite colours a tap away plus the chevron for colour, tip size
 * and line style), and a button per pop-up panel (pages, layers) — each opening a small
 * [DropdownMenu] anchored to its own button (which opens to the right of the rail). [EditorScreen]
 * pushes the picked value onto the [com.mobixournal.render.DrawingSurfaceView].
 *
 * The rail is only the shell and the dispatch: each slot's pop-up lives in its own
 * `Toolbar*Popup.kt` sibling file. The shell also owns the rail's **adaptive pitch**: see
 * [ToolbarShell].
 */
@Composable
fun SideToolbar(
    tool: EditorTool,
    onTool: (EditorTool) -> Unit,
    toolGroupSelections: Map<String, EditorTool>,
    /** A member picked from a group slot's menu: **both** re-face the slot and activate the tool. */
    onToolGroupPick: (ToolGroup, EditorTool) -> Unit,
    styleCallbacks: ToolbarStyleCallbacks,
    /** The Colour & size slot's two ternas of favourite colours and what a tap or a long-press does. */
    favoritesCallbacks: ToolbarFavoritesCallbacks,
    layerCallbacks: ToolbarLayerCallbacks,
    pageCallbacks: ToolbarPagesCallbacks,
    /** Which source the Image slot arms for the next page placement. */
    imageSource: ImageInsertSource = DEFAULT_IMAGE_INSERT_SOURCE,
    /** Runs the camera/gallery source choice; camera permission is requested only for Take photo. */
    onImageSourcePick: (ImageInsertSource) -> Unit = {},
    railOrder: List<String> = emptyList(),
    railHidden: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    val items = visibleRailItems(railOrder, railHidden)
    val sections = railSections(items)
    val slotCount = items.count { !isDividerId(it.id) }
    val ruleCount = 1 + (if (sections.size > 1) 1 else 0) + items.count { isDividerId(it.id) }
    val singleRuleDp = RailRuleHeight.value + RailRuleAir.value * 2f + RailSpacing.value
    val ruleHeightDp = ruleCount * singleRuleDp
    ToolbarShell(slotCount = slotCount, extraHeightDp = ruleHeightDp, modifier = modifier) {
        RailRule()
        for (section in sections) {
            if (section.ruled) RailRule()
            for (item in section.items) {
                if (isDividerId(item.id)) {
                    RailRule()
                    continue
                }
                key(item.id) {
                    val group = toolGroupForRailItem(item.id)
                    if (group != null) {
                        ToolGroupButton(
                            group = group,
                            selected = tool.takeIf { it in group.tools } ?: group.selected(toolGroupSelections),
                            active = tool in group.tools,
                            onTool = onTool,
                            // One callback for the whole pick: the slot's new face and the tool activation
                            // are a single settings write. Split in two they would both start from the same
                            // composition snapshot, and the second write would drop the first — the slot's
                            // face would revert and the picked member's tick would never appear.
                            onPick = { picked -> onToolGroupPick(group, picked) },
                            imageSource = imageSource,
                            onImageSourcePick = onImageSourcePick,
                        )
                    } else when (item.id) {
                        // One slot, both errands: the three favourite colours for the tool in play, and the
                        // chevron beside them for the full pop-up (colour, tip size, line style). This is
                        // where the old "colour & size" slot went: two slots for one errand became one.
                        "favorites" -> ColorSizeRailSlot(
                            tool = tool,
                            favorites = favoritesCallbacks,
                            style = styleCallbacks,
                        )
                        "layers" -> LayersPopupButton(layerCallbacks)
                        "pages" -> PagesPopupButton(pageCallbacks)
                    }
                }
            }
        }
    }
}

/** The rule that opens the rail's pinned stretch: one hairline, half a slot wide. */
private val RailRuleHeight = 1.dp

/**
 * The air on each side of the rule, **on top of** the rail's own slot gap.
 *
 * The tools and the navigation panels are two different errands, and at the plain 4 dp gap the line
 * read as one more slot separator rather than as the rail's one division: it is spaced like a break in
 * the list, so the eye groups the pens above and the two panels below before it reads a label.
 *
 * 8 dp here plus the column's own 4 dp gap is a **12 dp** step on each side of the line — the rest of
 * the rail is spaced at 4, so the break is three times a slot gap and cannot be read as one of them.
 */
private val RailRuleAir = 8.dp

/**
 * The line between the rail's tools and its pinned panels (**Pages** and **Layers**).
 *
 * Without it the panels read as two more tools at the end of the list, and the tools above read as
 * something a reader may scroll past: they are the rail's navigation, and the rule is what says so
 * without a label. It takes the family's hairline (`ModernTheme.hairlineBorder`) rather than a
 * Material divider, which is darker than the glass and would read as a notch; its width is half a slot,
 * because a line across the whole capsule meets both rims and turns the rail into two panels.
 */
@Composable
private fun RailRule() {
    Box(
        Modifier
            .padding(vertical = RailRuleAir)
            .width(SideToolbarModernSlot / 2)
            .height(RailRuleHeight)
            .background(ModernTheme.hairlineBorder(chromeIsDark())),
    )
}

/** The floating rail's width: 40dp buttons + 6dp padding each side = 52dp (the shared token). */
val SideToolbarModernWidth = ModernTheme.railCapsuleWidthDp
/** Margin around the modern floating rail. */
val SideToolbarModernPadding = ModernTheme.railLanePaddingDp
/** The modern floating rail's vertical margin, top and bottom. */
private val SideToolbarModernOuterPadding = ModernTheme.railOuterPaddingDp

/** Total width occupied by the modern vertical rail including its margins. */
val SideToolbarModernTotalWidth = ModernTheme.railLaneWidthDp

/** One slot at full scale in modern design: 40dp compact buttons from ModernTheme. */
internal val SideToolbarModernSlot = ModernTheme.compactButtonSizeDp

/**
 * The glyph a tool button draws inside its slot: **half** the slot, in **both** toolbars.
 *
 * One constant because the two bars draw the same `Icons.Outlined` tool set — these vectors scale
 * their stroke with the icon, so a smaller glyph in one bar is *thinner ink* there, not a lighter
 * style. The Secondary Toolbar's compact slots used to draw 18dp against the rail's 20dp, which read
 * as exactly that beside the rail, so they take this instead (`ToolGlyphWeightTest` pins it).
 */
internal val ToolIconSize: Dp = SideToolbarModernSlot / 2

/**
 * The rail's shell: a column of slots, sized so that it never shows half a button.
 *
 * Sized as a floating glass capsule with ModernTheme tokens (16dp corner radius, 1px hairline border
 * at 10-15% alpha, backdrop blur at 85-90% opacity, 40dp buttons), so ruling and PDF content underneath
 * remain readable rather than occluded by an opaque Material container.
 */
@Composable
private fun ToolbarShell(
    /** The visible slot count — the adaptive pitch's one input it cannot read off the layout. */
    slotCount: Int,
    /** Height the column spends on children that are not slots (the rule and the gap above it). */
    extraHeightDp: Float = 0f,
    modifier: Modifier,
    buttons: @Composable () -> Unit,
) {
    val baseSlot = SideToolbarModernSlot
    val isDark = chromeIsDark()
    val glassColor = rememberGlassSurfaceColor()
    val hairlineColor = ModernTheme.hairlineBorder(isDark)

    val density = LocalDensity.current
    val controller = LocalChromeInsetController.current
    var availableHeightDp by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(
                horizontal = SideToolbarModernPadding,
                vertical = SideToolbarModernOuterPadding,
            )
            .onSizeChanged { size ->
                val hDp = with(density) { size.height.toDp().value }
                if (hDp > 0f && (availableHeightDp <= 0f || (!controller.topAnimating && !controller.splitAnimating))) {
                    availableHeightDp = hDp
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val scale = if (availableHeightDp > 0f) {
            railContentScale(
                availableHeightDp = availableHeightDp,
                slotCount = slotCount,
                slotDp = baseSlot.value,
                spacingDp = RailSpacing.value,
                paddingDp = RailColumnPadding.value,
                extraDp = extraHeightDp,
            )
        } else {
            1f
        }
        CompositionLocalProvider(
            LocalRailSlotSize provides baseSlot * scale,
            LocalRailSlotScale provides scale,
        ) {
            Box(modifier = Modifier.width(SideToolbarModernWidth)) {
                RailColumn(scale) { buttons() }
            }
        }
    }
}

/**
 * The rail's scrolling column. The gaps take the scale, since the whole-number fit is measured with
 * them; the padding does not, so the rail's edges stay where the dock puts them.
 */
@Composable
private fun RailColumn(scale: Float, buttons: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = RailColumnPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(RailSpacing * scale),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { buttons() }
}

/**
 * One tool slot on the rail. The face is the group's currently [selected] tool.
 *
 * A **tap** on a slot that isn't live yet activates the tool it shows; tapping a slot that is
 * **already the live tool** reopens the picker over the group's other members, and picking one both
 * re-faces the slot (persisted via [onPick]) and activates it. That is the "tap again to open"
 * gesture, so no long-press is needed — a **long-press** still opens the picker as a shortcut. A
 * single-member group has nothing to pick, so a tap just activates it and no menu ever opens.
 *
 * [active] tints the slot when the editor's live tool is in this group, which is what makes the rail
 * read as a row of radio buttons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolGroupButton(
    group: ToolGroup,
    /** The members the picker shows, in order — [group]'s own list unless the user reordered it. */
    members: List<EditorTool> = group.tools,
    selected: EditorTool,
    active: Boolean,
    onTool: (EditorTool) -> Unit,
    onPick: (EditorTool) -> Unit,
    imageSource: ImageInsertSource,
    onImageSourcePick: (ImageInsertSource) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val isImageSlot = group.id == "insert"
    val hasMenu = members.size > 1 || isImageSlot
    val tint = if (active) MaterialTheme.colorScheme.primary else rememberChromeInk()
    val shape = ModernTheme.railSlotShape
    val buttonSize = LocalRailSlotSize.current
    Box {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .clip(shape)
                .then(if (active) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
                .combinedClickable(
                    // First tap activates the shown tool; once this slot is the live one, the next
                    // tap opens its menu instead. An open menu's own dismiss handles closing it.
                    onClick = { if (active && hasMenu) open = true else onTool(selected) },
                    onLongClick = { if (hasMenu) open = true },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Half the slot — [ToolIconSize] at scale 1, and a little more when the rail's adaptive
            // pitch grows the whole slot to swallow the strip it could not fit.
            Icon(
                selected.icon,
                contentDescription = "Tool: ${selected.label}",
                tint = tint,
                modifier = Modifier.size(buttonSize / 2),
            )
        }
        // A slot with a menu wears the chevron; a plain single-member button does not.
        if (hasMenu) MenuChevron()
        ToolbarMenu(expanded = open, onDismissRequest = { open = false }, fill = rememberPopupPanelColor()) {
            if (isImageSlot) {
                ImageSourceMenu(imageSource) { source -> onImageSourcePick(source); open = false }
            } else {
                ToolGroupPicker(group, members, selected) { picked -> onPick(picked); open = false }
            }
        }
    }
}
