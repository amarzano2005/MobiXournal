package com.mobixournal.render

import kotlin.math.max

/**
 * Pure-Kotlin vector geometry and spacing helpers shared by [LatexLayout] across Android,
 * Desktop, PDF, and SVG exporters.
 *
 * Smooth curves (parentheses, braces, radical hooks) are sampled into compact polylines
 * ([MathPath]) so every painter renders identical curves with rounded caps and joins — no
 * jagged 3-segment brackets and no font-dependent detached Unicode `√` signs.
 */
internal object MathGeometry {

    /** Inter-atom gap categories matching TeX math-list spacing rules (simplified). */
    private val BINARY_OPS: Set<Char> = setOf('+', '-', '±', '∓', '×', '·', '÷', '∪', '∩', '⊕', '⊖', '⊗', '∧', '∨', '∖')
    private val RELATIONS: Set<Char> = setOf(
        '=', '≠', '<', '>', '≤', '≥', '≈', '≃', '≡', '∼', '≅', '∝', '≐', '≍', '≪', '≫',
        '∈', '∉', '∋', '⊂', '⊃', '⊆', '⊇', '⊊', '⊋', '⊥', '∥', '∦', '⊢', '⊨',
        '→', '←', '↔', '⇒', '⇐', '⇔', '⟶', '⟵', '⟷', '⟹', '⟸', '⟺', '↦', '⟼', '↪',
    )
    private val OPEN_DELIMS: Set<Char> = setOf('(', '[', '{', '⟨', '⌊', '⌈')
    private val CLOSE_DELIMS: Set<Char> = setOf(')', ']', '}', '⟩', '⌋', '⌉', ',', ';', ':', '!', '?')
    private val PUNCT: Set<Char> = setOf(',', ';')

    /**
     * Extra gap in em placed between adjacent siblings in a [Row]. Binary operators take medium
     * space only when preceded by an operand (so unary `-b` and `(-b)` stay tight); relations
     * take thick space on both sides; punctuation takes thin space after.
     */
    fun gapAfterEm(prevLast: Char?, prevPrevLast: Char?, nextFirst: Char?): Double {
        if (prevLast == null || nextFirst == null) return 0.0
        if (prevLast.isWhitespace() || nextFirst.isWhitespace()) return 0.0
        val prevIsUnaryOp = prevLast in BINARY_OPS && (prevPrevLast == null || prevPrevLast in OPEN_DELIMS || prevPrevLast in RELATIONS || prevPrevLast in BINARY_OPS || prevPrevLast in PUNCT)
        return when {
            prevLast in RELATIONS && nextFirst !in CLOSE_DELIMS -> 0.24
            nextFirst in RELATIONS && prevLast !in OPEN_DELIMS -> 0.24
            prevLast in PUNCT && nextFirst !in CLOSE_DELIMS -> 0.16
            prevLast in BINARY_OPS && !prevIsUnaryOp && nextFirst !in CLOSE_DELIMS -> 0.17
            nextFirst in BINARY_OPS && prevLast !in OPEN_DELIMS && prevLast !in RELATIONS && prevLast !in BINARY_OPS && prevLast !in PUNCT -> 0.17
            else -> 0.0
        }
    }

    /** Sample a quadratic Bézier curve from `p0` through `p1` to `p2`. */
    fun quadBezier(
        p0: MathPt,
        p1: MathPt,
        p2: MathPt,
        steps: Int = 8,
    ): List<MathPt> = List(steps + 1) { i ->
        val t = i.toDouble() / steps
        val u = 1.0 - t
        MathPt(
            u * u * p0.x + 2 * u * t * p1.x + t * t * p2.x,
            u * u * p0.y + 2 * u * t * p1.y + t * t * p2.y,
        )
    }

    /** Sample a cubic Bézier curve from `p0` to `p3` with control points `p1`, `p2`. */
    fun cubicBezier(
        p0: MathPt,
        p1: MathPt,
        p2: MathPt,
        p3: MathPt,
        steps: Int = 10,
    ): List<MathPt> = List(steps + 1) { i ->
        val t = i.toDouble() / steps
        val u = 1.0 - t
        MathPt(
            u * u * u * p0.x + 3 * u * u * t * p1.x + 3 * u * t * t * p2.x + t * t * t * p3.x,
            u * u * u * p0.y + 3 * u * u * t * p1.y + 3 * u * t * t * p2.y + t * t * t * p3.y,
        )
    }

    /**
     * Continuous radical sign (`√`) whose upper-right tip lands exactly at `(radicalWidth, overlineY)`,
     * meeting the vinculum rule seamlessly at every radicand height.
     */
    fun radicalPath(
        radicalWidth: Double,
        overlineY: Double,
        bottomY: Double,
        ruleW: Double,
    ): MathPath {
        val serifY = bottomY - (bottomY - overlineY) * 0.40
        val hookStart = MathPt(radicalWidth * 0.06, serifY + (bottomY - overlineY) * 0.08)
        val hookKnee = MathPt(radicalWidth * 0.24, serifY)
        val valley = MathPt(radicalWidth * 0.50, bottomY - ruleW * 0.25)
        val topJoin = MathPt(radicalWidth, overlineY)
        return MathPath(listOf(hookStart, hookKnee, valley, topJoin), ruleW)
    }

    /** Emit a height-matched delimiter into [paths] / [rules]. */
    fun emitTallDelimiter(
        delim: String,
        x: Double,
        top: Double,
        height: Double,
        width: Double,
        ruleW: Double,
        size: Double,
        rules: MutableList<MathRule>,
        paths: MutableList<MathPath>,
    ) {
        val bot = top + height
        val mid = (top + bot) * 0.5
        when (delim) {
            "|" -> rules += MathRule(x + width * 0.5, top, x + width * 0.5, bot, ruleW)
            "‖" -> {
                rules += MathRule(x + width * 0.3, top, x + width * 0.3, bot, ruleW)
                rules += MathRule(x + width * 0.7, top, x + width * 0.7, bot, ruleW)
            }
            "[" -> {
                rules += MathRule(x + width * 0.28, top, x + width * 0.28, bot, ruleW)
                rules += MathRule(x + width * 0.28, top, x + width * 0.92, top, ruleW)
                rules += MathRule(x + width * 0.28, bot, x + width * 0.92, bot, ruleW)
            }
            "]" -> {
                rules += MathRule(x + width * 0.72, top, x + width * 0.72, bot, ruleW)
                rules += MathRule(x + width * 0.08, top, x + width * 0.72, top, ruleW)
                rules += MathRule(x + width * 0.08, bot, x + width * 0.72, bot, ruleW)
            }
            "⌊" -> {
                rules += MathRule(x + width * 0.28, top, x + width * 0.28, bot, ruleW)
                rules += MathRule(x + width * 0.28, bot, x + width * 0.92, bot, ruleW)
            }
            "⌋" -> {
                rules += MathRule(x + width * 0.72, top, x + width * 0.72, bot, ruleW)
                rules += MathRule(x + width * 0.08, bot, x + width * 0.72, bot, ruleW)
            }
            "⌈" -> {
                rules += MathRule(x + width * 0.28, top, x + width * 0.28, bot, ruleW)
                rules += MathRule(x + width * 0.28, top, x + width * 0.92, top, ruleW)
            }
            "⌉" -> {
                rules += MathRule(x + width * 0.72, top, x + width * 0.72, bot, ruleW)
                rules += MathRule(x + width * 0.08, top, x + width * 0.72, top, ruleW)
            }
            "(" -> paths += MathPath(
                cubicBezier(
                    MathPt(x + width * 0.88, top),
                    MathPt(x + width * 0.08, top + height * 0.20),
                    MathPt(x + width * 0.08, bot - height * 0.20),
                    MathPt(x + width * 0.88, bot),
                ),
                ruleW,
            )
            ")" -> paths += MathPath(
                cubicBezier(
                    MathPt(x + width * 0.12, top),
                    MathPt(x + width * 0.92, top + height * 0.20),
                    MathPt(x + width * 0.92, bot - height * 0.20),
                    MathPt(x + width * 0.12, bot),
                ),
                ruleW,
            )
            "⟨" -> paths += MathPath(
                listOf(MathPt(x + width * 0.85, top), MathPt(x + width * 0.15, mid), MathPt(x + width * 0.85, bot)),
                ruleW,
            )
            "⟩" -> paths += MathPath(
                listOf(MathPt(x + width * 0.15, top), MathPt(x + width * 0.85, mid), MathPt(x + width * 0.15, bot)),
                ruleW,
            )
            "{" -> paths += curlyBraceVertical(x, top, height, width, pointLeft = true, ruleW = ruleW, size = size)
            "}" -> paths += curlyBraceVertical(x, top, height, width, pointLeft = false, ruleW = ruleW, size = size)
        }
    }

    /** Horizontal curly brace used by `\underbrace` / `\overbrace`. */
    fun horizontalBrace(
        width: Double,
        y: Double,
        height: Double,
        pointDown: Boolean,
        ruleW: Double,
    ): MathPath {
        val mid = width * 0.5
        val dir = if (pointDown) 1.0 else -1.0
        val curl = height * 0.55 * dir
        val tip = height * dir
        val shoulder = max(width * 0.05, height * 0.65)
        val left = quadBezier(MathPt(0.0, y), MathPt(0.0, y + curl), MathPt(shoulder, y + curl), steps = 5)
        val leftMid = quadBezier(MathPt(mid - shoulder, y + curl), MathPt(mid, y + curl), MathPt(mid, y + tip), steps = 5)
        val rightMid = quadBezier(MathPt(mid, y + tip), MathPt(mid, y + curl), MathPt(mid + shoulder, y + curl), steps = 5)
        val right = quadBezier(MathPt(width - shoulder, y + curl), MathPt(width, y + curl), MathPt(width, y), steps = 5)
        return MathPath(left + leftMid + rightMid.drop(1) + right, ruleW)
    }

    private fun curlyBraceVertical(
        x: Double,
        top: Double,
        height: Double,
        width: Double,
        pointLeft: Boolean,
        ruleW: Double,
        size: Double,
    ): MathPath {
        val mid = top + height * 0.5
        val bot = top + height
        val openX = if (pointLeft) x + width * 0.92 else x + width * 0.08
        val spineX = x + width * 0.50
        val tipX = if (pointLeft) x + width * 0.08 else x + width * 0.92
        val curl = (size * 0.16).coerceAtMost(height * 0.22)
        val topArc = quadBezier(MathPt(openX, top), MathPt(spineX, top), MathPt(spineX, top + curl), steps = 5)
        val midTop = quadBezier(MathPt(spineX, mid - curl), MathPt(spineX, mid), MathPt(tipX, mid), steps = 5)
        val midBot = quadBezier(MathPt(tipX, mid), MathPt(spineX, mid), MathPt(spineX, mid + curl), steps = 5)
        val botArc = quadBezier(MathPt(spineX, bot - curl), MathPt(spineX, bot), MathPt(openX, bot), steps = 5)
        return MathPath(topArc + midTop + midBot.drop(1) + botArc, ruleW)
    }
}
