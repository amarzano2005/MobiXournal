package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.save

import androidx.compose.runtime.Composable
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.TextElement

/**
 * The **text box's section of the inspector lane**: its face, its size and its ink.
 *
 * These are the tablet's text dialog's own controls — family, bold, italic, point size, colour — offered
 * where this shell offers an element's values, one committed field at a time. The *words* are not here:
 * the Text tool writes them in place on the sheet, which is the one thing a field in a 300 dp column could
 * not do better (`docs/drawing-tools.md`).
 *
 * Every control writes a `TextElement` the file already understands — a Pango font description, a size in
 * pt, an ARGB colour — so a restyle survives a save, reopens on the tablet with the same face, and composes
 * to the same `<text>` element Xournal++ reads. Nothing is offered that the format would drop: underline is
 * not representable (`FontDescription`'s header says why), so there is no underline control.
 */
@Composable
internal fun TextBody(text: TextElement, commit: (Element) -> Unit) {
    val face = FontDescription.parse(text.font)
    SectionCard("Face", first = true) {
        val families = TEXT_FAMILIES + if (face.family in TEXT_FAMILIES) emptyList() else listOf(face.family)
        ChoiceField(
            label = "Family",
            options = families,
            picked = face.family,
            optionLabel = { it },
        ) { family ->
            if (family != face.family) commit(text.withFamily(family))
        }
        InspectorPair(
            left = { SwitchRow("Bold", face.bold) { on -> commit(text.withBold(on)) } },
            right = { SwitchRow("Italic", face.italic) { on -> commit(text.withItalic(on)) } },
        )
    }
    SectionCard("Size") {
        CompactNumberField("Size", text.size, suffix = "pt") { value ->
            if (value != text.size) commit(text.copy(size = value.coerceIn(TEXT_MIN_SIZE_PT, TEXT_MAX_SIZE_PT)))
        }
        Readout("Face", face.compose())
    }
    SectionCard("Ink") {
        ColourRow(current = text.color) { colour -> commit(text.copy(color = colour)) }
    }
}
