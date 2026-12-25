package com.mobixournal.desktop.shell
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.desktopTextFeedback
import com.mobixournal.desktop.tools.StripPill
import com.mobixournal.desktop.tools.bandSurface
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.FrameMeter
import com.mobixournal.desktop.ink.PenSource
import com.mobixournal.desktop.io.DesktopExportNotice
import com.mobixournal.desktop.io.DesktopPdfTextNotice
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.portability.PortabilitySummary
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.zoomLabel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.awt.GraphicsEnvironment
import java.util.Locale

/**
 * The window's two **read-only** bands: the status bar under the canvas, and the notice that owns the
 * empty window.
 *
 * They live here rather than in `DesktopShell.kt` for the module's structural ratchet
 * (`SourceStructureTest`): both are plain functions of the state they are given, with no decisions to
 * make about it, while the shell file holds the state and the commands.
 */

/**
 * What the window's pen is, in one label: `Windows Ink` when the device's own stream is open, `mouse`
 * when it is not, and `dial` when a radial controller is bound to the window.
 *
 * A separate function because it is a **claim** and a test can read it: the window must never say
 * `Windows Ink` on the strength of a driver that reported nothing.
 */
internal fun penLabel(source: PenSource, dial: Boolean): String = buildString {
    append("pen: ").append(source.label)
    if (dial) append(" · dial")
}

/**
 * The display's own rate, and the budget one frame of it allows: `120 Hz · 8.3 ms frame`.
 *
 * The window had no way to answer "is the refresh unlocked": the only number was the watchdog's
 * `paints/s`, which is written only under `--diagnose`. A refresh rate is the ceiling the loop cannot
 * beat, so it belongs on screen beside the pen source — a capped loop or a panel left at 60 Hz then
 * reads as a number instead of as a feeling. The budget is the same figure the ink-latency target is
 * stated in (`desktop-tablet.md`), so the two can be compared at a glance.
 *
 * A host that cannot say (headless, or a display mode that reports no rate) says so in one word rather
 * than showing a zero.
 */
internal fun refreshLabel(hz: Int?): String {
    if (hz == null || hz <= 0) return "refresh unknown"
    val budget = String.format(Locale.ROOT, "%.1f", 1_000.0 / hz)
    return "$hz Hz · $budget ms frame"
}

/**
 * **How long a frame takes**, as the status bar's own short label — or null when there is nothing to say.
 *
 * [refreshLabel] is the ceiling and [averageMs] is what the window reaches: a loop painting every other
 * frame on a 120 Hz panel reads `60.0 ms paint` next to `120 Hz · 8.3 ms frame`, which is the whole point
 * of putting the two side by side. A readout the reader has switched off, or a window that has not painted
 * a second frame yet, says nothing at all rather than `0.0` — a zero would be a claim about the frame.
 */
internal fun frameLabel(averageMs: Double, enabled: Boolean = true): String? =
    if (!enabled || averageMs <= 0.0) null else String.format(Locale.ROOT, "%.1f ms paint", averageMs)

/**
 * The refresh rate of the screen this JVM draws on, or null when the host cannot name one.
 *
 * Guarded twice on purpose: a headless run has no device to ask, and a mode can report `0` — neither is
 * an error, and a status bar that threw over it would take the window with it.
 */
internal fun displayRefreshHz(): Int? {
    if (GraphicsEnvironment.isHeadless()) return null
    return runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate
    }.getOrNull()?.takeIf { it > 0 }
}

/**
 * What the band says with nothing on screen: the file an open is waiting for, or that there is nothing.
 *
 * Its own composable rather than three lines inside the bar: the bar is at its function budget, and this is
 * the one sentence on it that is about *waiting* instead of about the document.
 */
@Composable
private fun WaitingSentence(opening: String?) {
    Text(
        text = opening?.let { "opening $it…" } ?: "no document",
        color = if (opening != null) DesktopTheme.inkSecondary else DesktopTheme.inkMuted,
        style = DesktopTheme.label,
    )
}

/** The bottom Classic GTK3 productivity bar: page spinbox, layer combo, status notices and zoom slider. */
@Composable
internal fun StatusBar(
    tab: DesktopTab?,
    tablet: DesktopTablet? = null,
    frameTime: Boolean = true,
    /** A command that was refused, in one sentence — a page that belongs to another PDF, today. */
    refusal: String? = null,
    /** The file an open is reading, by its name, or `null`. */
    opening: String? = null,
    layers: LayerMenuActions = LayerMenuActions(),
    onSelectPage: (Int) -> Unit = {},
    onSetZoomPercent: (Int) -> Unit = {},
    onCommand: (ShellCommand) -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().bandSurface(DesktopTheme.bandAlt)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
        Row(
            Modifier
                .fillMaxWidth()
                .height(DesktopTheme.statusHeight)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (tab == null) {
                WaitingSentence(opening)
                return@Row
            }
            val zoom = tab.viewport.zoom
            val page = remember(tab, tab.page) { runCatching { tab.document.page(tab.page) }.getOrNull() }
            val fit = page?.let { tab.fitFor(it.width.toFloat(), it.height.toFloat()) } ?: tab.fit
            StatusPageCluster(tab.page, tab.pageCount, onSelectPage)
            if (layers.canManage && layers.layers.isNotEmpty()) {
                StatusDivider()
                StatusLayerCluster(layers, tab.document.readOnly)
            }
            StatusDivider()
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusCenterReadings(tab, tablet, frameTime, refusal, fit)
            }
            StatusDivider()
            StatusZoomCluster(zoom, tab.widthFitZoom, fit, onCommand, onSetZoomPercent) {
                BandDoor(zoomLabel(zoom, tab.widthFitZoom), "Reset to 100%", "Ctrl+1") {
                    onCommand(ShellCommand.FIT_WIDTH)
                }
            }
        }
    }
}

@Composable
private fun RowScope.StatusCenterReadings(
    tab: DesktopTab,
    tablet: DesktopTablet?,
    frameTime: Boolean,
    refusal: String?,
    fit: FitMode,
) {
    tab.document.gateNote?.let { note ->
        BandReading(if (tab.document.readOnly) "read-only" else "kept as written", note)
        BandGap()
    }
    portabilityLabel(tab.document.portability)?.let { label ->
        BandReading(label, portabilityTip(tab.document.portability))
        BandGap()
    }
    refusal?.let { sentence ->
        RefusalBadge(sentence)
        BandGap()
    }
    DesktopPdfTextNotice.text?.let { message -> PdfTextBandNotice(message) }
    DesktopExportNotice.text?.let { message ->
        Text(message, color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1)
        Spacer(Modifier.width(12.dp))
    }
    BandReading(fitLabel(fit), fitTip(fit))
    if (frameTime) {
        BandGap()
        PenReading(tablet, frameTime = true)
    }
    Spacer(Modifier.weight(1f, fill = false))
    BandGap()
    Text(
        text = if (tab.isDirty) "Unsaved" else "Saved",
        color = DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        maxLines = 1,
    )
    Spacer(Modifier.width(8.dp))
    FileReading(tab)
}

/**
 * The container and the file name, in one reading that **gives way**: the name is elided at the band's own
 * width instead of pushing the progress bar off it, and the pointer gets the whole path in a pill.
 */
@Composable
private fun FileReading(tab: DesktopTab) {
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    Box {
        Text(
            text = "${tab.document.container.label} · ${tab.file.name}",
            color = if (hovered) DesktopTheme.ink else DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = FILE_NAME_MAX_WIDTH)
                .clip(BAND_READING_SHAPE)
                .hoverable(pointer)
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
        if (hovered) BandTip("${tab.file.absolutePath} · ${tab.document.container.label}", "")
    }
}

/**
 * A refused command on the band: the refusal red, held in a wash of its own colour so it reads as a notice
 * rather than as one more reading.
 */
@Composable
private fun RefusalBadge(sentence: String) {
    Text(
        text = sentence,
        color = DesktopTheme.danger,
        style = DesktopTheme.label,
        maxLines = 1,
        modifier = Modifier
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.danger.copy(alpha = REFUSAL_WASH))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/**
 * The PDF text slot's sentence on the band, with the action a failed read offers.
 *
 * A sentence that can be acted on carries its own action: **Try again** sits in the same line rather than
 * sending the reader to a menu (`PdfTextAvailability`).
 */
@Composable
private fun RowScope.PdfTextBandNotice(message: String) {
    Text(message, color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1)
    DesktopPdfTextNotice.retry?.let { action ->
        Spacer(Modifier.width(6.dp))
        DesktopTextAction("Try again", action, tone = DesktopTheme.accent,
            minHeight = 20.dp, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ghostFill = true)
    }
    Spacer(Modifier.width(14.dp))
}

/** The gap two readings keep on the band: closer than a card's, because a band is one line of them. */
@Composable
private fun BandGap() = Spacer(Modifier.width(10.dp))

/** A status reading brightens its ink under the pointer and offers its explanatory tooltip. */
@Composable
private fun BandReading(text: String, tip: String, accent: String = "", numeric: Boolean = false) {
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    Box {
        Text(
            text = text,
            color = if (hovered) DesktopTheme.ink else DesktopTheme.inkMuted,
            style = if (numeric) DesktopTheme.numeric else DesktopTheme.label,
            modifier = Modifier
                .clip(BAND_READING_SHAPE)
                .hoverable(pointer)
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
        if (hovered) BandTip(tip, accent)
    }
}

/** A tooltip-bearing text command uses the global unfilled feedback while preserving the compact status band. */
@Composable
private fun BandDoor(text: String, tip: String, accent: String, onCommand: () -> Unit) {
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    Box {
        Text(
            text = text,
            color = DesktopTheme.accent,
            style = DesktopTheme.numeric,
            modifier = Modifier
                .clip(BAND_READING_SHAPE)
                .desktopTextFeedback()
                .hoverable(pointer)
                .clickable(interactionSource = pointer, indication = null) { onCommand() }
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
        if (hovered) BandTip(tip, accent)
    }
}

/** The tip itself: the window's hover pill, lifted clear of the band it belongs to. */
@Composable
private fun BandTip(label: String, accent: String) {
    val lift = with(LocalDensity.current) { BAND_TIP_LIFT.roundToPx() }
    StripPill(label = label, accent = accent, offset = IntOffset(0, -lift))
}

/**
 * The window's own two facts in one reading: which stream the pen is, and — while the reader keeps the frame
 * time on — the screen's rate against what the window reaches. The words behind them are [penTip].
 */
@Composable
private fun PenReading(tablet: DesktopTablet?, frameTime: Boolean) {
    val source = tablet?.source ?: PenSource.MOUSE
    val hz = remember { displayRefreshHz() }
    val paint = if (frameTime) FrameMeter.averageMs.takeIf { it > 0.0 } else null
    BandReading(
        text = listOfNotNull(source.label, bandMetrics(hz, paint)).joinToString(" · "),
        tip = penTip(source, tablet?.dial == true, hz, paint),
    )
}

/** `free zoom`, `fit width`, `fit page`: the mode the canvas is in, as the band's own three words. */
/**
 * The band's word for a document with parts it does not carry: `2 not inside`, or null when there is
 * nothing to say. Null for a `.xopp` (its [com.mobixournal.desktop.io.DesktopDocument.portability] is null)
 * and for a portable file, so the band only grows a reading when there is a fact in it.
 */
internal fun portabilityLabel(summary: PortabilitySummary?): String? = when {
    summary == null || summary.isPortable -> null
    summary.count == 1 -> "1 not inside"
    else -> "${summary.count} not inside"
}

/** The sentence behind [portabilityLabel]: one line per missing reference, in page order. */
internal fun portabilityTip(summary: PortabilitySummary?): String =
    summary?.takeIf { !it.isPortable }?.sentence().orEmpty()

internal fun fitLabel(fit: FitMode): String = when (fit) {
    FitMode.NONE -> "free zoom"
    FitMode.WIDTH -> "fit width"
    FitMode.PAGE, FitMode.AUTO -> "fit page"
}

/** What that mode means, in one sentence — the band's tip rather than a second label on it. */
internal fun fitTip(fit: FitMode): String = when (fit) {
    FitMode.NONE -> "Free zoom (last scale used)"
    FitMode.WIDTH -> "The page's width fills the window"
    FitMode.PAGE, FitMode.AUTO -> "The whole page is in view"
}

/**
 * The band's compact pair — `120 Hz · 3.2 ms` — the rate alone, or nothing when the host cannot name one: the
 * numbers a reader compares at a glance, with the words kept for the tip ([penTip]).
 */
internal fun bandMetrics(hz: Int?, paintMs: Double?): String? {
    if (hz == null || hz <= 0) return null
    if (paintMs == null || paintMs <= 0.0) return "$hz Hz"
    return String.format(Locale.ROOT, "%d Hz · %.1f ms", hz, paintMs)
}

/**
 * The sentence behind [PenReading]: the pen's own claim, and — when the host can name one — the display's
 * ceiling with what the window reaches of it. A machine that cannot say its rate says nothing about it rather
 * than `refresh unknown`: a tip is a sentence about the window, not a field of one.
 */
internal fun penTip(source: PenSource, dial: Boolean, hz: Int?, paintMs: Double?): String = buildString {
    append(penLabel(source, dial))
    if (hz != null && hz > 0) {
        append(" · ").append(refreshLabel(hz))
        frameLabel(paintMs ?: 0.0, true)?.let { append(" · ").append(it) }
    }
}

/** The hollow a reading's hover sits in, and how far above the band its tip stands. */
private val BAND_READING_SHAPE = DesktopTheme.controlShape
private val BAND_TIP_LIFT = 26.dp

/** The refusal badge's wash: its own colour, thin enough that the sentence is still the ink. */
private const val REFUSAL_WASH = 0.14f

/** How much of the band a file name may take before it is elided: the bar and its air keep the rest. */
private val FILE_NAME_MAX_WIDTH = 260.dp

/** The empty window's message, or the card standing in for it: a title and a sentence that says what to do. */
@Composable
internal fun Notice(title: String, detail: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = DesktopTheme.ink, style = DesktopTheme.title)
            Spacer(Modifier.height(8.dp))
            Text(detail, color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
    }
}
