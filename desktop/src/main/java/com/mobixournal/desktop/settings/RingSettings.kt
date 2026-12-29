package com.mobixournal.desktop.settings

import com.mobixournal.desktop.sheet.RingContents
import com.mobixournal.desktop.sheet.RingFace
import com.mobixournal.desktop.sheet.drawRing
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.render.RadialHud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.shell.WindowKeys
import java.util.Locale
import kotlin.math.hypot

private enum class RingCategory(val label: String) { TOOL("Tools"), COLOR("Colors"), WIDTH("Widths") }

/** **Pen-Tip Ring** studio: interactive ring canvas on the left, docked slot editor on the right. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun RingSettings(policy: DesktopSettingsState) {
    val ring = policy.ring
    val faces = ring.slots
    var selected by remember { mutableStateOf(0) }
    var hovered by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(faces.size) {
        selected = selected.coerceIn(0, (faces.size - 1).coerceAtLeast(0))
        hovered = hovered?.takeIf { it in faces.indices }
    }
    SettingsGroup(
        title = "Pen-tip ring",
        onReset = {
            ring.reset()
            policy.noteChange("Pen-tip ring restored to defaults")
        },
        resetEnabled = ring.contents != RingContents.Auto,
    ) {
        Box(Modifier.padding(vertical = 8.dp)) {
            SettingsStudioWell {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    RingCanvasPicker(
                        faces = faces,
                        selected = if (faces.isNotEmpty()) selected else null,
                        hovered = hovered,
                        onHover = { hovered = it },
                        onPick = { selected = it },
                    )
                    RingSlotEditor(
                        policy = policy,
                        selectedIndex = selected,
                        onSelectIndex = { selected = it },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    RingSummonGroup(policy)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RingCanvasPicker(
    faces: List<RingFace>,
    selected: Int?,
    hovered: Int?,
    onHover: (Int?) -> Unit,
    onPick: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val boardPx = with(density) { RING_BOARD.toPx() }
    val ringRadiusPx = with(density) { (RadialHud.RING_RADIUS_DP * 0.72f).dp.toPx() }
    val slotRadiusPx = with(density) { (RadialHud.SLOT_DIAMETER_DP * 0.76f).dp.toPx() / 2f }
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusNavigation(owner, false) } }
    Box(
        Modifier
            .size(RING_BOARD)
            .focusable(faces.isNotEmpty())
            .onFocusChanged { WindowKeys.focusNavigation(owner, faces.isNotEmpty() && it.isFocused) }
            .onPreviewKeyEvent { event ->
                if (faces.isEmpty() || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val current = selected ?: 0
                when (event.key) {
                    Key.DirectionRight, Key.DirectionDown -> {
                        onPick((current + 1) % faces.size); true
                    }
                    Key.DirectionLeft, Key.DirectionUp -> {
                        onPick((current - 1 + faces.size) % faces.size); true
                    }
                    else -> false
                }
            }
            .semantics {
                contentDescription = if (faces.isEmpty()) "Pen-tip ring, empty"
                else "Pen-tip ring, slot ${(selected ?: 0) + 1} of ${faces.size}"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerHoverIcon(if (hovered != null) PointerIcon.Hand else PointerIcon.Default)
                .onPointerEvent(PointerEventType.Move) { event ->
                    val at = event.changes.firstOrNull()?.position ?: return@onPointerEvent
                    onHover(faceAt(at, faces.size, boardPx / 2f, boardPx / 2f, ringRadiusPx, slotRadiusPx))
                }
                .onPointerEvent(PointerEventType.Exit) { onHover(null) }
                .pointerInput(faces, boardPx) {
                    detectTapGestures { at ->
                        faceAt(at, faces.size, boardPx / 2f, boardPx / 2f, ringRadiusPx, slotRadiusPx)?.let(onPick)
                    }
                },
        ) {
            drawRing(
                centre = Offset(size.width / 2f, size.height / 2f),
                faces = faces,
                active = hovered ?: selected,
                ringRadius = ringRadiusPx,
                slotRadius = slotRadiusPx,
                hairline = 1.dp.toPx(),
                air = 8.dp.toPx(),
            )
        }
        if (faces.isEmpty()) {
            Text("Empty ring", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
        } else if (selected != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Slot ${selected + 1}", color = DesktopTheme.ink, style = DesktopTheme.numeric)
                Text("of ${faces.size}", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            }
        }
    }
}

@Composable
private fun RingSlotEditor(
    policy: DesktopSettingsState,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ring = policy.ring
    val faces = ring.slots
    val face = faces.getOrNull(selectedIndex)
    val canAdd = faces.size < RadialHud.MAX_SLOTS
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (face != null) {
            Text("Slot ${selectedIndex + 1} of ${faces.size}", color = DesktopTheme.ink, style = DesktopTheme.heading)
            val currentCat = when (face) {
                is RingFace.Tool -> RingCategory.TOOL
                is RingFace.Colour -> RingCategory.COLOR
                is RingFace.Width -> RingCategory.WIDTH
            }
            val tools = ring.toolChoices()
            val colours = ring.colourChoices()
            val widths = ring.widthChoices()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Category", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                SettingsSegmentedControl(
                    options = RingCategory.entries,
                    selected = currentCat,
                    optionLabel = { it.label },
                    onSelect = { cat ->
                        val next: RingFace? = when (cat) {
                            RingCategory.TOOL -> tools.firstOrNull()
                            RingCategory.COLOR -> colours.firstOrNull()
                            RingCategory.WIDTH -> widths.firstOrNull()
                        }
                        if (next != null) ring.chooseFace(selectedIndex, next)
                    },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Assigned item", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                when (currentCat) {
                    RingCategory.TOOL -> SettingsChoiceChip(
                        options = tools,
                        picked = (face as? RingFace.Tool) ?: tools.first(),
                        optionLabel = { it.tool.label },
                        onPick = { ring.chooseFace(selectedIndex, it) },
                    )
                    RingCategory.COLOR -> SettingsChoiceChip(
                        options = colours,
                        picked = (face as? RingFace.Colour) ?: colours.first(),
                        optionLabel = { colourLabel(it.argb) },
                        onPick = { ring.chooseFace(selectedIndex, it) },
                    )
                    RingCategory.WIDTH -> SettingsChoiceChip(
                        options = widths,
                        picked = (face as? RingFace.Width) ?: widths.first(),
                        optionLabel = { String.format(Locale.ROOT, "%.2f pt", it.pt) },
                        onPick = { ring.chooseFace(selectedIndex, it) },
                    )
                }
            }
        } else {
            Text("No slots configured", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DesktopButton(
                label = "+ Add slot",
                variant = DesktopButtonVariant.Secondary,
                enabled = canAdd,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = {
                    ring.addPosition()
                    onSelectIndex((ring.slots.size - 1).coerceAtLeast(0))
                },
            )
            DesktopButton(
                label = "Remove slot",
                variant = DesktopButtonVariant.DestructiveOutline,
                enabled = face != null,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = {
                    if (face != null) {
                        ring.chooseFace(selectedIndex, null)
                        onSelectIndex((selectedIndex - 1).coerceAtLeast(0))
                    }
                },
            )
        }
    }
}

private fun faceAt(at: Offset, count: Int, cx: Float, cy: Float, ringRadius: Float, slotRadius: Float): Int? {
    if (count <= 0) return null
    for (index in 0 until count) {
        val (x, y) = RadialHud.slotCenter(cx, cy, index, count, ringRadius)
        if (hypot(at.x - x, at.y - y) <= slotRadius) return index
    }
    return null
}

private fun colourLabel(argb: Int): String {
    val hex = String.format(Locale.ROOT, "#%06X", argb and 0xFFFFFF)
    val name = paletteColourName(argb)
    return if (name.equals(hex, ignoreCase = true)) hex else "$name · $hex"
}

@Composable
private fun RingSummonGroup(policy: DesktopSettingsState) {
    val id = ShellCommand.RADIAL_HUD.name
    val armed = policy.armedShortcut == id
    val key = ShortcutTable.key(policy.shortcutTable, id)
    SettingsGroup("Shortcut") {
        SettingsRow(
            label = "Summon shortcut",
            note = "Click, then press a key (or a mapped pen button) to open the pen-tip ring.",
            onClick = { policy.armShortcut(id) },
        ) {
            when {
                armed -> ShortcutKeyPrompt()
                key.isEmpty() -> Text("Unassigned", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                else -> ShortcutKeyChip(key)
            }
        }
    }
}

private val RING_BOARD = 224.dp
