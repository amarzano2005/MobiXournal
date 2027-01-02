package com.mobixournal.desktop.ink

import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.PAGE_MARGIN_DP
import com.mobixournal.desktop.sheet.zoomLabel
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.zoomBy
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.selectTool
import java.util.Locale
import kotlin.math.exp

/**
 * What the dial's inputs do, as commands on the shell's state.
 *
 * They are extensions rather than members so the shell file stays the size of a shell
 * (`SourceStructureTest`), and they are **commands on the same state** the keyboard edits.
 */
internal fun DesktopShellState.dialFit() {
    val tab = tabs.active ?: return
    tab.fit = FitMode.AUTO
    tab.viewport = tab.viewport.copy(offsetX = 0f, offsetY = 0f)
}

/**
 * Zoom the active tab by [notches] using the exact same discrete step as `Ctrl + wheel`
 * (`prefs.navigation.zoomStepWheel`, default `0.12` per notch).
 */
internal fun DesktopShellState.dialWheelZoom(notches: Int) {
    if (notches == 0) return
    val tab = tabs.active ?: return
    val factor = exp(notches * prefs.navigation.zoomStepWheel).coerceIn(0.5f, 2f)
    zoomBy(tab, factor)
}

/** Last known hover pointer on the active canvas in dp, or null if unknown/outside the viewport. */
internal fun DesktopShellState.currentCanvasAnchorDp(): Pair<Float, Float>? {
    val tab = tabs.active ?: return null
    val anchor = ring.anchor ?: return null
    val density = tab.canvasDensity.takeIf { it > 0f } ?: 1f
    val x = anchor.x / density
    val y = anchor.y / density
    if (tab.viewWidth <= 0f || tab.viewHeight <= 0f) return null
    if (x !in 0f..tab.viewWidth || y !in 0f..tab.viewHeight) return null
    return x to y
}

private val DIAL_CYCLE_TOOLS = listOf(
    DesktopTool.PEN,
    DesktopTool.HIGHLIGHTER,
    DesktopTool.ERASER,
    DesktopTool.MARQUEE,
    DesktopTool.HAND,
)

/** Adapter exposing [DesktopShellState] commands to [DialActionEngine]. */
internal fun DesktopShellState.dialHost(): DialHost = object : DialHost {
    override fun zoomBy(factor: Float, anchorDp: Pair<Float, Float>?): String? {
        val tab = tabs.active ?: return null
        val page = runCatching { tab.document.page(tab.page) }.getOrNull()
        if (anchorDp != null && page != null && tab.viewWidth > 0f && tab.viewHeight > 0f) {
            val currentZoom = tab.fit.zoomFor(
                page.width.toFloat(), page.height.toFloat(),
                tab.viewWidth - tab.chrome.width, tab.viewHeight - tab.chrome.height,
            ) ?: tab.viewport.zoom
            tab.fit = FitMode.NONE
            tab.viewport = tab.viewport.copy(zoom = currentZoom).zoomBy(
                factor = factor,
                anchorX = anchorDp.first,
                anchorY = anchorDp.second,
                pageW = page.width.toFloat(),
                pageH = page.height.toFloat(),
                viewW = tab.viewWidth,
                viewH = tab.viewHeight,
                margin = PAGE_MARGIN_DP,
            )
        } else {
            zoomBy(tab, factor)
        }
        return zoomLabel(tab.viewport.zoom, tab.widthFitZoom)
    }

    override fun scrollBy(dyDp: Float): String? {
        val tab = tabs.active ?: return null
        val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return null
        if (tab.viewWidth <= 0f || tab.viewHeight <= 0f) return null
        val effective = tab.effectiveViewport(page)
        tab.viewport = effective.pannedBy(
            dx = 0f,
            dy = dyDp,
            pageW = page.width.toFloat(),
            pageH = page.height.toFloat(),
            viewW = tab.viewWidth,
            viewH = tab.viewHeight,
            margin = PAGE_MARGIN_DP,
        )
        return "Scroll"
    }

    override fun stepWidth(direction: Int): Triple<Float, String, String>? {
        this@dialHost.stepWidth(direction)
        val eraser = com.mobixournal.desktop.shell.isEraserSlot(tools.current)
        val w = if (eraser) eraserWidth else ink.width
        return Triple(w, String.format(Locale.ROOT, "%.1f pt", w), if (eraser) "Eraser size" else "Pen size")
    }

    override fun cycleWidthPreset(): Triple<Float, String, String>? {
        val eraser = com.mobixournal.desktop.shell.isEraserSlot(tools.current)
        val widths = when {
            eraser -> eraserWidths
            tools.current == DesktopTool.HIGHLIGHTER -> PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS
            else -> PenPalette.DEFAULT_WIDTHS
        }
        val currentSlot = when {
            eraser -> PenPalette.eraserWidthSlot(eraserWidth, eraserWidths)
            tools.current == DesktopTool.HIGHLIGHTER -> PenPalette.highlighterWidthSlot(ink.width)
            else -> PenPalette.widthSlot(ink.width)
        }
        val next = widths[(currentSlot + 1) % widths.size]
        pickWidth(next)
        return Triple(next, String.format(Locale.ROOT, "%.1f pt", next), if (eraser) "Eraser size" else "Pen size")
    }

    override fun undoRedo(redo: Boolean): Boolean =
        apply(if (redo) ShellCommand.REDO else ShellCommand.UNDO)

    override fun stepPage(delta: Int): String? {
        val tab = tabs.active ?: return null
        apply(if (delta > 0) ShellCommand.NEXT_PAGE else ShellCommand.PREVIOUS_PAGE)
        return "Page ${tab.page + 1} / ${tab.pageCount}"
    }

    override fun cycleTool(direction: Int): String? {
        val idx = DIAL_CYCLE_TOOLS.indexOf(tools.current)
        val next = if (idx < 0) {
            DIAL_CYCLE_TOOLS.first()
        } else {
            DIAL_CYCLE_TOOLS[(idx + direction + DIAL_CYCLE_TOOLS.size) % DIAL_CYCLE_TOOLS.size]
        }
        selectTool(next)
        return next.label
    }

    override fun fitPage() {
        dialFit()
    }

    override fun toggleEraser(): String? {
        apply(ShellCommand.TOGGLE_ERASER)
        return tools.current.label
    }
}

/**
 * Accumulates Windows' uneven `RotationChanged` degree bursts (`1°`, `4°`, `9°`, …) into
 * fixed [degreesPerNotch] steps so discrete turns fire cleanly.
 */
internal class DialNotchAccumulator(
    private val degreesPerNotch: Double = 10.0,
) {
    private var accumulated = 0.0

    /** Add signed [degrees] and return the number of whole notches crossed. */
    fun add(degrees: Double): Int {
        if (degrees == 0.0) return 0
        if (degrees * accumulated < 0.0) accumulated = 0.0
        accumulated += degrees
        val notches = (accumulated / degreesPerNotch).toInt()
        accumulated -= notches * degreesPerNotch
        return notches
    }

    /** Discard any partial degree remainder (e.g. when the dial button resets to fit). */
    fun reset() {
        accumulated = 0.0
    }
}
