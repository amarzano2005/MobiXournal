package com.mobixournal.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.ui.theme.GlassFilterChip
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.CircuitLabelSide
import com.mobixournal.render.replaceCircuitElement
import com.mobixournal.render.singleSelectedCircuit
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Compact anchored inspector for editing a living [CircuitElement], plus its **own keyboard**.
 *
 * Sits beside the selected component on the canvas, is freely draggable, and allows quick editing of
 * the component's value/designation, which side of the symbol that label is written on, and its 90°
 * rotation. The value is typed on [CircuitValueKeyboard] — docked at the foot of the canvas — rather
 * than on the system IME, so the panel that edits the component neither grows a symbol strip nor
 * disappears under a keyboard it did not ask for; while the keyboard is up, the inspector is laid out
 * against the space above it.
 */
@Composable
fun CircuitInspectorAnchor(
    pane: PaneState,
    ui: EditorUiState,
    canvasSizePx: IntSize,
    modifier: Modifier = Modifier,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    onDismiss: () -> Unit = { ui.editingCircuit = null },
) {
    val circuit = rememberClosingArgument(ui.editingCircuit) ?: return
    val surface = pane.surface
    val session = ui.circuitInspectorSession
    val editSession = rememberLivingEditSession(session, circuit)

    var valueText by remember(session) { mutableStateOf(circuit.value.orEmpty()) }
    var rotation by remember(session) { mutableDoubleStateOf(circuit.rotation) }
    var labelSide by remember(session) { mutableStateOf(circuit.labelSide) }
    var strokeColor by remember(session) { mutableIntStateOf(circuit.strokeColor) }
    var strokeWidth by remember(session) { mutableDoubleStateOf(circuit.strokeWidth) }
    val keyboard = remember(session) { LivingKeyboardController() }
    var keyboardHeight by remember { mutableIntStateOf(0) }

    LaunchedEffect(pane.selectionLiveTick) {
        val live = surface?.singleSelectedCircuit() ?: return@LaunchedEffect
        val cur = ui.editingCircuit ?: return@LaunchedEffect
        if (live != cur && (live.id == null || live.id == cur.id)) {
            ui.editingCircuit = live
            rotation = live.rotation
            editSession.syncExternal(live)
        }
    }

    fun edited(
        value: String = valueText,
        side: CircuitLabelSide = labelSide,
        rot: Double = rotation,
        color: Int = strokeColor,
        width: Double = strokeWidth,
    ) = circuit.copy(value = value.ifBlank { null }, labelSide = side, rotation = rot, strokeColor = color, strokeWidth = width)

    fun apply(updated: CircuitElement) = editSession.apply(updated) { next, recordUndo ->
        surface?.replaceCircuitElement(circuit, next, recordUndo = recordUndo); ui.editingCircuit = next
    }

    fun revert() = editSession.revert { base ->
        surface?.replaceCircuitElement(circuit, base, recordUndo = false); ui.editingCircuit = base
        valueText = base.value.orEmpty(); rotation = base.rotation; labelSide = base.labelSide
        strokeColor = base.strokeColor; strokeWidth = base.strokeWidth; keyboard.close()
    }

    fun openValueKeyboard() = keyboard.open("circuit_value", LivingKeyboardKind.UNITS, valueText, label = "Value / Label") { next ->
        valueText = next; apply(edited(value = next))
    }

    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalLivingKeyboard provides keyboard) {
            LivingInspectorAnchor(
                sessionKey = session, anchorRect = pane.selectionRect, canvasSizePx = canvasSizePx,
                safeInsets = safeInsets, minWidth = 256.dp, maxWidth = 300.dp,
                keyboardHeightPx = if (keyboard.isOpen) keyboardHeight else 0,
            ) { dragModifier ->
                CircuitInspectorContent(
                    symbol = circuit.symbol, valueText = valueText,
                    caretAt = if (keyboard.activeFieldId == "circuit_value") keyboard.field.selection.min else null,
                    canRevert = editSession.dirty, onOpenKeyboard = ::openValueKeyboard,
                    labelSide = labelSide, onLabelSideChange = { side -> labelSide = side; apply(edited(side = side)) },
                    rotation = rotation,
                    onRotate = { val r = (rotation + 90.0) % 360.0; rotation = r; apply(edited(rot = r)) },
                    onStraighten = {
                        val s = (round(rotation / 90.0) * 90.0) % 360.0
                        val r = if (s < 0.0) s + 360.0 else s
                        rotation = r; apply(edited(rot = r))
                    },
                    strokeColor = strokeColor, onStrokeColor = { c -> strokeColor = c; apply(edited(color = c)) },
                    strokeWidth = strokeWidth, onStrokeWidth = { w -> strokeWidth = w; apply(edited(width = w)) },
                    onRevert = ::revert, onDismiss = onDismiss, dragModifier = dragModifier,
                )
            }
        }
        LivingInspectorKeyboardBar(controller = keyboard, modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { keyboardHeight = it.height })
    }
}

@Composable
private fun CircuitInspectorContent(
    symbol: String,
    valueText: String,
    caretAt: Int?,
    canRevert: Boolean,
    onOpenKeyboard: () -> Unit,
    labelSide: CircuitLabelSide,
    onLabelSideChange: (CircuitLabelSide) -> Unit,
    rotation: Double,
    onRotate: () -> Unit,
    onStraighten: () -> Unit,
    strokeColor: Int,
    onStrokeColor: (Int) -> Unit,
    strokeWidth: Double,
    onStrokeWidth: (Double) -> Unit,
    onRevert: () -> Unit,
    onDismiss: () -> Unit,
    dragModifier: Modifier,
) {
    val prettySymbol = symbol.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }
    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LivingInspectorHeader(
            title = prettySymbol,
            dragModifier = dragModifier,
            canRevert = canRevert,
            onRevert = onRevert,
            onDone = onDismiss,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        CircuitValueDisplay(value = valueText, caretAt = caretAt, onClick = onOpenKeyboard)
        CircuitLabelPlacementControl(labelSide = labelSide, onSelect = onLabelSideChange)
        CircuitRotationControl(rotation = rotation, onRotate = onRotate, onStraighten = onStraighten)
        CircuitStrokeControl(strokeColor, onStrokeColor, strokeWidth, onStrokeWidth)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CircuitStrokeControl(
    strokeColor: Int,
    onStrokeColor: (Int) -> Unit,
    strokeWidth: Double,
    onStrokeWidth: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InspectorColorSlot(
            label = "Stroke",
            current = strokeColor,
            spec = ColorSlotSpec.PEN_INK,
            onPick = onStrokeColor,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (pt in listOf(0.5, 1.0, 1.5, 2.0, 3.0)) {
                GlassFilterChip(
                    selected = kotlin.math.abs(strokeWidth - pt) < 0.05,
                    onClick = { onStrokeWidth(pt) },
                    label = { Text("${if (pt % 1.0 == 0.0) pt.toInt() else pt} pt", style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}

/**
 * The value line: a **display**, not a text field.
 *
 * It used to be a read-only `OutlinedTextField`, which was the wrong object for the job: a text field
 * takes the tap for itself (it asks for focus, and the IME answers), so the tap never reached the
 * panel's own handler — the keyboard underneath never opened, and the system keyboard was asked for a
 * panel this inspector does not want. Nothing here is focusable: the whole line is one click target
 * that opens [CircuitValueKeyboard], and the value is painted as text with the caret drawn in place
 * while that keyboard is up, so the arrows still show where the next key lands.
 */
@Composable
private fun CircuitValueDisplay(
    value: String,
    caretAt: Int?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    Column {
        Text(
            text = "Value / Label",
            style = MaterialTheme.typography.bodySmall,
            color = if (caretAt != null) scheme.primary else scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(shape)
                .border(1.dp, if (caretAt != null) scheme.primary else scheme.outline, shape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Open the circuit keyboard",
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (value.isEmpty() && caretAt == null) PLACEHOLDER else valueWithCaret(value, caretAt),
                style = MaterialTheme.typography.bodyLarge,
                color = if (value.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Outlined.Keyboard,
                contentDescription = "Open the circuit keyboard",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** The placeholder the value line shows while it is empty. */
private const val PLACEHOLDER = "e.g. 10 kΩ, Vcc, R1"

/** The caret a value is edited with — a thin bar between the characters it sits between. */
internal const val VALUE_CARET = "|"

/**
 * [value] with [VALUE_CARET] drawn at [caretAt] (clamped to the text), or [value] unchanged when the
 * keyboard is closed ([caretAt] null). Pure so the drawn line can be checked on the JVM.
 */
internal fun valueWithCaret(value: String, caretAt: Int?): String {
    if (caretAt == null) return value
    val at = caretAt.coerceIn(0, value.length)
    return value.substring(0, at) + VALUE_CARET + value.substring(at)
}

/**
 * Where the value label is written: above, below, left or right of the symbol.
 *
 * The label is laid out around the drawn symbol whichever side is chosen, so this picks a **side**,
 * not a position — above is where a dimension is written, below keeps a crowded wire row free, and
 * left/right serve a component whose leads already own the space above and below. The choice is
 * applied at once, so the user sees the value move while the inspector is still open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CircuitLabelPlacementControl(
    labelSide: CircuitLabelSide,
    onSelect: (CircuitLabelSide) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Label",
            style = MaterialTheme.typography.bodyMedium,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (side in CircuitLabelSide.entries) {
                GlassFilterChip(
                    selected = side == labelSide,
                    onClick = { onSelect(side) },
                    label = { Text(side.label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}

/** The words the four sides are offered under — the user's own names, not the enum's. */
private val CircuitLabelSide.label: String
    get() = when (this) {
        CircuitLabelSide.ABOVE -> "Above"
        CircuitLabelSide.BELOW -> "Below"
        CircuitLabelSide.LEFT -> "Left"
        CircuitLabelSide.RIGHT -> "Right"
    }

@Composable
private fun CircuitRotationControl(
    rotation: Double,
    onRotate: () -> Unit,
    onStraighten: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "Rotation: ${rotation.roundToInt()}°",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onStraighten, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Outlined.Straighten,
                    contentDescription = "Straighten (multiple of 90°)",
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onRotate, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.AutoMirrored.Outlined.RotateRight,
                    contentDescription = "Rotate 90°",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
