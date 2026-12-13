package com.mobixournal.format.model

import com.mobixournal.format.json.JsonNode

/** A drawable inside a [Layer]: stroke, text, image, or LaTeX image. */
sealed interface Element

/** The tool that produced a [`<stroke>`][Stroke]: pen, highlighter, or eraser. */
enum class Tool(val xml: String) {
    /** A standard pen stroke (the default). */
    PEN("pen"),
    /** A highlighter stroke (semi-transparent). */
    HIGHLIGHTER("highlighter"),
    /** An eraser stroke (removes content beneath). */
    ERASER("eraser");

    companion object {
        /** Parses the tool from the `tool` attribute; returns [PEN] for unknown values. */
        fun fromXml(value: String?): Tool =
            entries.firstOrNull { it.xml == value } ?: PEN
    }
}

/**
 * One vertex of a stroke: position (pt) and the pen width there (pt).
 *
 * The four nullable fields are the **stylus telemetry** `.xopp` has nowhere to put and the native
 * `.mobix` format exists to keep (`docs/mobix-schema-spec.md`, `docs/stylus.md`): the raw reported
 * pressure, the pen's tilt and azimuth in degrees, and the milliseconds since the previous point.
 * They are null for a `.xopp` load and for a stroke drawn before the telemetry capture landed —
 * "not reported" and "reported as zero" are different facts, which is why they are nullable rather
 * than defaulted. [width] stays what the app *draws* with (the pressure filter's output), so a
 * document renders identically whether or not the raw pressure was recorded.
 */
data class StrokePoint(
    val x: Double,
    val y: Double,
    val width: Double,
    val pressure: Float? = null,
    val tilt: Float? = null,
    val azimuth: Float? = null,
    val dtMs: Int? = null,
    /**
     * JSON keys a newer writer put on this point and this build did not read, re-emitted in order.
     * `docs/mobix-elements.md` owns the retention rule; `docs/mobix-format.md` the table of what a
     * v1 file keeps.
     */
    val unknown: Map<String, JsonNode> = emptyMap(),
)

/** A `<stroke>`'s line pattern (`style` attribute); [PLAIN] is a solid line and omits the attr. */
enum class LineStyle(val xml: String) {
    /** A solid line (the default; no `style` attribute emitted). */
    PLAIN("plain"),
    /** A dashed line. */
    DASHED("dash"),
    /** A dash-dot pattern. */
    DASH_DOT("dashdot"),
    /** A dotted line. */
    DOTTED("dot");

    companion object {
        /** Parses the line style from the `style` attribute; returns [PLAIN] for unknown values. */
        fun fromXml(value: String?): LineStyle =
            entries.firstOrNull { it.xml == value } ?: PLAIN
    }
}

/**
 * A `<stroke>`. The on-disk `width` attribute is either a single value (constant width) or one
 * value per vertex (pressure). [uniformWidth] records which form the source used so we re-emit
 * it faithfully. [lineStyle] mirrors the desktop `style` attribute (dashed/dotted patterns);
 * [fill] is the desktop `fill` alpha (0..255) painted inside a closed stroke, or null for no fill.
 * [extraAttrs] preserves attributes we don't interpret (`ts`, `fn`, future ones) in their
 * original order.
 */
data class Stroke(
    val tool: Tool,
    val color: Int,
    val capStyle: String?,
    val points: List<StrokePoint>,
    val uniformWidth: Boolean,
    val lineStyle: LineStyle = LineStyle.PLAIN,
    val fill: Int? = null,
    val extraAttrs: Map<String, String> = emptyMap(),
    /** The element's stable identity; see [ElementId]. Null until one is minted (a `.xopp` has none). */
    val id: String? = null,
    /**
     * The `assets/aud_<sha256>.<ext>` entry this stroke's recording is bundled in, or null when the
     * recording is an external sidecar (`fn` names a file beside the document, as in a `.xopp`).
     *
     * Kept in the model for the same reason a background's `bundledAsset` is: a page read out of a
     * `.mobix` carries no bytes of its own, so this is the only thing that can tell the adoption step
     * where the recording lives — and dropping it on a rewrite would orphan the entry while the stroke
     * still pointed at a sidecar that is not there. It is **not** an extra attribute: `extraAttrs` is
     * re-emitted into `.xopp` verbatim, and a `.xopp` has nowhere to keep this.
     */
    val bundledAudio: String? = null,
    /** JSON keys a newer writer put on this stroke and this build did not read, re-emitted in order. */
    val unknown: Map<String, JsonNode> = emptyMap(),
) : Element

/** Horizontal paragraph alignment inside a wrapped [TextElement]. */
enum class TextAlign {
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY,
}

/** Paragraph list style for a [TextElement]. */
enum class TextListKind {
    NONE,
    BULLET,
    NUMBERED,
}

/**
 * A styled inline span inside a [TextElement]. Null styling properties inherit from the parent
 * [TextElement]'s `font`, `size`, and `color`.
 */
data class TextRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val color: Int? = null,
    val highlightColor: Int? = null,
    val font: String? = null,
    val size: Double? = null,
)

/**
 * A `<text>` box: content anchored at (x, y) top-left, in the given font/size (pt)/colour.
 * [extraAttrs] preserves attributes we don't interpret — desktop text boxes can carry the same
 * audio `fn`/`ts` pair strokes do, so dropping them would lose an audio link on save.
 *
 * Rich formatting and word-wrap fields ([widthPt], [runs], [align], [lineSpacing], [listKind])
 * default to null / plain values so legacy `.xopp` and v1 `.mobix` text boxes remain unchanged.
 */
data class TextElement(
    val font: String,
    val size: Double,
    val x: Double,
    val y: Double,
    val color: Int,
    val content: String,
    val extraAttrs: Map<String, String> = emptyMap(),
    /** The element's stable identity; see [ElementId]. */
    val id: String? = null,
    /** JSON keys a newer writer put on this text box and this build did not read. */
    val unknown: Map<String, JsonNode> = emptyMap(),
    /** Optional wrap width in points; null means auto-width (no word wrap). */
    val widthPt: Double? = null,
    /** Optional rich-text spans; null means plain [content]. */
    val runs: List<TextRun>? = null,
    /** Paragraph horizontal alignment (meaningful when [widthPt] is set or multi-line). */
    val align: TextAlign = TextAlign.LEFT,
    /** Line-height multiplier relative to the default line height. */
    val lineSpacing: Double = 1.0,
    /** Paragraph list decoration. */
    val listKind: TextListKind = TextListKind.NONE,
) : Element {
    /** True when this box uses any rich formatting, wrap width, alignment, spacing, or list style. */
    val isRichOrWrapped: Boolean
        get() = widthPt != null ||
            runs != null ||
            align != TextAlign.LEFT ||
            lineSpacing != 1.0 ||
            listKind != TextListKind.NONE

    /** Plain text content, derived from [runs] when present or [content] otherwise. */
    val plainText: String
        get() = runs?.joinToString(separator = "") { it.text } ?: content
}

/** True when [this] requires a `mobix:meta` claim to round-trip losslessly through `.xopp`. */
val Element.isBridgeClaimable: Boolean
    get() = isLivingEntity || (this is TextElement && isRichOrWrapped)

/**
 * A layer child we don't model — a vendor or future element in a desktop-written file, or a living
 * entity the native `.mobix` format can hold and this build has no editor for yet. Captured verbatim
 * ([attrs] in source order, [body] as the raw markup) and re-emitted untouched in document order, so
 * an unknown element survives a load/save round trip.
 *
 * [syntax] records which language [body] is in, because the two formats it can come from are not the
 * same language: XML from a `.xopp`, JSON from a `.mobix`. It decides where the element can be
 * written back — the `.xopp` writer has no `<table>` to emit for a JSON body, so a `.mobix`-only
 * element is skipped when exporting to `.xopp` (synthesizing it into ink is the export bridge's job,
 * `docs/mobix-format.md`) while a `.mobix` writer re-emits it and its `.xopp` siblings are simply not
 * written there.
 */
data class RawElement(
    val name: String,
    val attrs: Map<String, String> = emptyMap(),
    val body: String = "",
    val syntax: Syntax = Syntax.XML,
) : Element {

    /** The language the preserved [body] is written in. */
    enum class Syntax { XML, JSON }
}

/** An `<image>`: raw encoded bytes (PNG/JPEG) placed in a pt bounding box. */
data class ImageElement(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val data: ByteArray,
    /** Attributes on `<image>` we don't interpret, kept in source order so they round-trip. */
    val extraAttrs: Map<String, String> = emptyMap(),
    /** The element's stable identity; see [ElementId]. */
    val id: String? = null,
    /** Keys a newer writer put inside this element's `bounds` object, re-emitted there. */
    val boundsExtra: Map<String, JsonNode> = emptyMap(),
    /** JSON keys a newer writer put on this element and this build did not read. */
    val unknown: Map<String, JsonNode> = emptyMap(),
) : Element {
    override fun equals(other: Any?): Boolean =
        other is ImageElement &&
            left == other.left && top == other.top &&
            right == other.right && bottom == other.bottom &&
            data.contentEquals(other.data)

    override fun hashCode(): Int =
        31 * (31 * left.hashCode() + top.hashCode()) + data.contentHashCode()
}

/**
 * A `<teximage>`: LaTeX source (the `text` attribute) rendered into a pt bounding box.
 *
 * [data] is the desktop-rendered PNG carried in the element body, kept verbatim so a file
 * round-trips without losing its rendering; null when the source had no body.
 *
 * [latexInAttribute] records where the source *was*: newer files put it in the `text` attribute,
 * older ones in the element body. Like [Stroke.uniformWidth] it exists so we re-emit the shape the
 * file was authored in rather than silently converting it.
 */
data class TexImageElement(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val latex: String,
    val color: Int,
    val data: ByteArray? = null,
    val latexInAttribute: Boolean = true,
    /** Attributes on `<teximage>` we don't interpret, kept in source order so they round-trip. */
    val extraAttrs: Map<String, String> = emptyMap(),
    /** The element's stable identity; see [ElementId]. */
    val id: String? = null,
    /** Keys a newer writer put inside this element's `bounds` object, re-emitted there. */
    val boundsExtra: Map<String, JsonNode> = emptyMap(),
    /** JSON keys a newer writer put on this element and this build did not read. */
    val unknown: Map<String, JsonNode> = emptyMap(),
) : Element {
    override fun equals(other: Any?): Boolean =
        other is TexImageElement &&
            left == other.left && top == other.top &&
            right == other.right && bottom == other.bottom &&
            latex == other.latex && color == other.color &&
            (data ?: ByteArray(0)).contentEquals(other.data ?: ByteArray(0))

    override fun hashCode(): Int =
        31 * (31 * left.hashCode() + latex.hashCode()) + (data?.contentHashCode() ?: 0)
}
