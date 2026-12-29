package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.render.HudSlot
import com.mobixournal.render.RadialHud
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import java.util.Locale

/**
 * **Ring**: the ring itself, drawn between its settings, and what each of its faces holds.
 *
 * The page shows the ring **as it is drawn at the pen** — one disc, the same faces, the same order — because a
 * list of rows cannot answer the question this page exists for: *what does my ring look like?* A tap picks a
 * face, and the row under the drawing says what that position holds.
 *
 * That row is a **select** ([OptionGroup]), the app's one grammar for a choice: the answer in hand at the end
 * of one line, the rest in a list under it. The face used to open a dialog of three headed columns, which was
 * the radio-column shape this screen has moved away from everywhere else — a page that answered its one
 * question in the old language read as an older screen.
 *
 * Its answers keep the window's **three families** — *Colours*, *Tools* and *Widths* — under their own heads,
 * with *Remove* under *Leave it out* (`RingFaceMenu`), so the list that opens here is the list the PC opens.
 *
 * The first change **pins** the ring: an untouched ring is the factory one (`RadialHud.factorySlots`, the same
 * ring the window draws) and a ring arranged here is the reader's until *Restore to defaults*. The stored shape is
 * one line (`AppSettings.ringSlots`, `RadialHud.encodeSlots`), which is the line the window writes too.
 *
 * What opens it is not here: on a tablet the ring is the barrel button's (Settings → Stylus).
 */
@Composable
fun RingSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val faces = ringFaces(settings)
    // The face in hand: the first one until a tap says otherwise, so the select always has a subject and the
    // page has no state a reader can be stuck in.
    var picked by remember { mutableStateOf(0) }
    val index = picked.coerceIn(0, (faces.size - 1).coerceAtLeast(0))

    SettingsGroup("Ring") {
        SettingsNote(
            "Ring as it appears at the pen tip. Tap a face, then choose what it holds; the pen " +
                "side button opens it (Settings → Input).",
        )
        if (faces.isNotEmpty()) {
            RingDrawing(faces, index) { tapped -> picked = tapped }
            SettingsDivider()
            OptionGroup<HudSlot?>(
                title = "Face ${index + 1} of ${faces.size}",
                subtitle = "What this position holds.",
                options = ringAnswers(settings),
                selected = faces[index],
                label = ::ringAnswerLabel,
                section = ::ringAnswerSection,
                onSelect = { answer -> onChange(ringWithFace(settings, index, answer)) },
            )
        }
        if (faces.size < RadialHud.MAX_SLOTS) {
            SettingsActionBar(top = 8.dp, bottom = 4.dp) {
                OutlinedButton(
                    onClick = { onChange(ringWithPosition(settings)) },
                    shape = SettingsActionShape,
                    contentPadding = SettingsCommandPadding,
                ) {
                    Text("Add a position")
                }
            }
        }
        SettingsResetFooter(
            enabled = settings.ringSlots != null,
            onReset = {
                picked = 0
                onChange(settings.copy(ringSlots = null))
            },
        )
    }
}

/**
 * Every answer a face can hold, then the one that takes it off the ring — in the **window's order**
 * (`RingFaceMenu`): the palette's colours, the tools the rail puts in hand ([RING_TOOL_CHOICES]), the pen's
 * widths, and `null` for *Remove*.
 *
 * One control, three families: a face *is* one of these things, so the select that answers it stays one
 * "one line per choice" row, and the families are its [ringAnswerSection] heads.
 */
internal fun ringAnswers(settings: AppSettings): List<HudSlot?> {
    val colours = (settings.penColors + listOfNotNull(settings.customColor)).distinct()
    return colours.map { HudSlot.Colour(it) } +
        RING_TOOL_CHOICES.map { HudSlot.ToolFace(it.name) } +
        PenPalette.DEFAULT_WIDTHS.map { HudSlot.Width(it) } +
        listOf(null)
}

/**
 * The head an answer sits under in the select: one of the three families a face can hold, or *Leave it out*
 * for the entry that takes the position off the ring.
 *
 * The names are the window's (`RingFaceMenu`'s own heads), because a list that reads the same on both shells
 * is the point of the section's grammar — and they are English like every other string the app shows.
 */
internal fun ringAnswerSection(answer: HudSlot?): String? = when (answer) {
    null -> "Leave it out"
    is HudSlot.Colour -> "Colors"
    is HudSlot.ToolFace -> "Tools"
    is HudSlot.Width -> "Widths"
}

/** An answer's name: a swatch is its name and hex, a width its points, a tool its own label. */
private fun ringAnswerLabel(answer: HudSlot?): String = when (answer) {
    null -> "Remove this position"
    is HudSlot.Colour -> faceLabel(answer.argb)
    is HudSlot.Width -> widthLabel(answer.pt)
    is HudSlot.ToolFace -> ringToolFor(answer.tool)?.label ?: answer.tool
}

/**
 * The ring at its own size: one face per slot, on the same angles the pen commits with (`RadialHud.slotCenter`),
 * which is what makes this a faithful drawing rather than an illustration of one.
 *
 * The face in hand is lit, and tapping another hands it the row below. A face with no mark is a tool this build
 * has not got: it is drawn as an empty position, and choosing for it is how it is replaced.
 */
@Composable
private fun RingDrawing(faces: List<HudSlot>, picked: Int, onPick: (Int) -> Unit) {
    val board = BOARD
    val slot = RadialHud.SLOT_DIAMETER_DP.dp
    val discFill = MaterialTheme.colorScheme.surfaceContainerLow
    val hairline = ModernTheme.hairlineBorder(chromeIsDark())
    val nibDot = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val pickedBorder = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(board)) {
            Canvas(Modifier.fillMaxSize()) {
                val centre = Offset(size.width / 2f, size.height / 2f)
                val ringRadius = RadialHud.RING_RADIUS_DP.dp.toPx()
                val slotRadius = slot.toPx() / 2f
                val discRadius = (ringRadius + slotRadius + 10.dp.toPx()).coerceAtMost(size.minDimension / 2f)
                val strokePx = 1.dp.toPx()
                drawCircle(color = discFill, radius = discRadius, center = centre)
                drawCircle(
                    color = hairline,
                    radius = discRadius - strokePx / 2f,
                    center = centre,
                    style = Stroke(width = strokePx),
                )
                drawCircle(color = nibDot, radius = 3.dp.toPx(), center = centre)
            }
            faces.forEachIndexed { index, face ->
                val (ux, uy) = RadialHud.slotCenter(0f, 0f, index, faces.size, 1f)
                val centreX = board / 2f + RadialHud.RING_RADIUS_DP.dp * ux
                val centreY = board / 2f + RadialHud.RING_RADIUS_DP.dp * uy
                val isPicked = picked == index
                val slotDescription = "Slot ${index + 1}: ${ringAnswerLabel(face)}"
                Box(
                    Modifier
                        .offset(x = centreX - slot / 2f, y = centreY - slot / 2f)
                        .size(slot)
                        .clip(CircleShape)
                        .semantics {
                            contentDescription = slotDescription
                            selectedSemantics = isPicked
                        }
                        .clickable(role = Role.RadioButton) { onPick(index) }
                        .background(
                            if (isPicked) MaterialTheme.colorScheme.secondaryContainer
                            else Color.Transparent,
                        )
                        .then(
                            if (isPicked) Modifier.border(2.dp, pickedBorder, CircleShape)
                            else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    RingFaceMark(face)
                }
            }
        }
    }
}

/** The ring's own size: the disc (116 dp radius, a 40 dp face) and a little margin, as the window draws it. */
private val BOARD = 292.dp

/** One face's mark, read without a label: a swatch is its colour, a width is a dot of that width, a tool is its glyph. */
@Composable
private fun RingFaceMark(face: HudSlot) {
    when (face) {
        is HudSlot.Colour -> Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(face.argb))
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
        )
        is HudSlot.Width -> Box(
            Modifier.size(widthDot(face.pt)).clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface),
        )
        is HudSlot.ToolFace -> {
            val tool = ringToolFor(face.tool)
            if (tool != null) {
                Icon(tool.icon, contentDescription = tool.label, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A width's dot: 6 dp at the thinnest slot, 14 dp at the widest — S, M and L told apart before a label is read. */
private fun widthDot(pt: Float): Dp {
    val smallest = PenPalette.DEFAULT_WIDTHS.min()
    val largest = PenPalette.DEFAULT_WIDTHS.max()
    val t = ((pt - smallest) / (largest - smallest)).coerceIn(0f, 1f)
    return (6f + 8f * t).dp
}

/** The factory palette's own names, so a list of colours reads as colours and not as hex codes. */
private val SWATCH_NAMES: Map<Int, String> = mapOf(
    PenPalette.BLACK to "Black",
    PenPalette.RED to "Red",
    PenPalette.GREEN to "Green",
    PenPalette.BLUE to "Blue",
    PenPalette.ORANGE to "Orange",
    PenPalette.YELLOW to "Yellow",
    PenPalette.MAGENTA to "Magenta",
    PenPalette.WHITE to "White",
)

/** A swatch: its name when it is one of the factory eight, then its hex. */
private fun faceLabel(argb: Int): String {
    val hex = String.format(Locale.ROOT, "#%06X", argb and 0xFFFFFF)
    return SWATCH_NAMES[argb]?.let { name -> "$name · $hex" } ?: hex
}

/** A width face, in the points the pen draws with. */
private fun widthLabel(pt: Float): String = String.format(Locale.ROOT, "%.2f pt", pt)
