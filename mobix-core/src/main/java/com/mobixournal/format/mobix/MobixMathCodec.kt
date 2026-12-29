package com.mobixournal.format.mobix

import com.mobixournal.format.json.JsonNode
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor

/**
 * The `.mobix` spelling of a living math block (`docs/mobix-elements.md`): its **source** in its own
 * language, its colour and its box.
 *
 * There is deliberately no rendered payload here. A formula's drawing is a function of its source,
 * so a file that carried a bitmap would carry two answers to one question — and the stale one would
 * be the one a reader sees. The canvas (through the LaTeX renderer) and the exports (through
 * [com.mobixournal.render.MathBlockInk]) derive the drawing from [MathBlockElement.source] alone.
 *
 * `flavor` is omitted for LaTeX, `align` is omitted for `CENTER`, and `fontSizePt`/`backgroundColor`
 * are omitted when null so existing documents keep their minimal shape.
 */
object MobixMathCodec {

    /** The `type` value this codec owns. */
    const val TYPE: String = "mathBlock"

    private const val SOURCE = "source"
    private const val FLAVOR = "flavor"
    private const val COLOR = "color"
    private const val FONT_SIZE_PT = "fontSizePt"
    private const val ALIGN = "align"
    private const val BG_COLOR = "backgroundColor"

    private val MATH_KEYS = setOf(
        "type", "id", SOURCE, FLAVOR, COLOR, FONT_SIZE_PT, ALIGN, BG_COLOR, MobixJson.BOUNDS, MobixJson.ATTRS,
    )

    fun encode(block: MathBlockElement): JsonNode.Obj = MobixJson.obj { out ->
        out["type"] = JsonNode.of(TYPE)
        block.id?.let { out["id"] = JsonNode.of(it) }
        out[SOURCE] = JsonNode.of(block.source)
        if (block.flavor != MathFlavor.LATEX) out[FLAVOR] = JsonNode.of(block.flavor.name)
        out[COLOR] = MobixJson.colour(block.color)
        block.fontSizePt?.takeIf { it.isFinite() && it > 0.0 }?.let { out[FONT_SIZE_PT] = JsonNode.of(it) }
        if (block.align != MathAlign.CENTER) out[ALIGN] = JsonNode.of(block.align.name)
        block.backgroundColor?.let { out[BG_COLOR] = MobixJson.colour(it) }
        out[MobixJson.BOUNDS] = MobixJson.box(block.left, block.top, block.right, block.bottom)
        if (block.extraAttrs.isNotEmpty()) out[MobixJson.ATTRS] = MobixJson.attrsNode(block.extraAttrs)
        MobixJson.putUnknown(out, block.unknown)
    }

    /**
     * The block [node] describes, or null when the object is not one this build can read **whole** —
     * a missing source or box falls back to the element codec's verbatim preservation rather than
     * inventing a formula at the page origin.
     */
    fun decode(node: JsonNode.Obj, mint: (String) -> String): MathBlockElement? {
        val source = node.getStrOrNull(SOURCE) ?: return null
        val box = MobixJson.readBox(node) ?: return null
        val flavor = node.getStrOrNull(FLAVOR)?.let { name ->
            MathFlavor.entries.firstOrNull { it.name == name } ?: return null
        } ?: MathFlavor.LATEX
        val align = node.getStrOrNull(ALIGN)?.let { name ->
            MathAlign.entries.firstOrNull { it.name == name } ?: MathAlign.CENTER
        } ?: MathAlign.CENTER
        val fontSizePt = node.getDoubleOrNull(FONT_SIZE_PT)?.takeIf { it.isFinite() && it > 0.0 }
        val backgroundColor = MobixJson.colourOrNull(node, BG_COLOR)
        val id = node.getStrOrNull("id") ?: mint(com.mobixournal.format.model.ElementId.MATH)
        return MathBlockElement(
            left = box.left,
            top = box.top,
            right = box.right,
            bottom = box.bottom,
            source = source,
            color = MobixJson.colour(node, COLOR),
            flavor = flavor,
            extraAttrs = MobixJson.readAttrs(node),
            id = id,
            unknown = MobixJson.unknownFields(node, MATH_KEYS),
            fontSizePt = fontSizePt,
            align = align,
            backgroundColor = backgroundColor,
        )
    }
}
