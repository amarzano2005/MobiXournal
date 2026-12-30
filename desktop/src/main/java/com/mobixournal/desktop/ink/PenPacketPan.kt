package com.mobixournal.desktop.ink
import com.mobixournal.desktop.settings.LocalNavigationState
import com.mobixournal.desktop.sheet.EdgeBumpState
import com.mobixournal.desktop.sheet.EdgeHit
import com.mobixournal.desktop.sheet.FLING_SECONDS
import com.mobixournal.desktop.sheet.edgeRefusal
import com.mobixournal.desktop.sheet.PEN_GAIN
import com.mobixournal.desktop.sheet.PAGE_MARGIN_DP
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.sheet.flingBy
import com.mobixournal.desktop.sheet.penScrollGain
import com.mobixournal.desktop.sheet.panByDrag
import com.mobixournal.desktop.sheet.rememberSmoothScroller
import com.mobixournal.desktop.shell.DesktopDiagnostics
import com.mobixournal.desktop.tools.PointerOwnership

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.channels.Channel

/**
 * The **hand**, driven by the tablet's own packets.
 *
 * Windows hands this pen to the window as a *coalesced mouse copy* (`docs/desktop-workstation.md`: this
 * tablet sends no `WM_POINTER` at all), so a pan built on Compose's pointer moved the sheet at the rate
 * the mouse emulation bothered to report — the hand crawled while the stylus moved normally, and the
 * gap was visible as a page that arrived a beat late. The driver's packets carry the position 400 times
 * a second, so the pan is taken from those instead.
 *
 * It is **not a second input path**: the packets are the same contact the mouse message describes, and
 * the Compose pan therefore stands aside while they own the drag (`PageCanvasInput.panByDrag`). The
 * mapping is the canvas's own — a pixel delta divided by the density is the dp the viewport moves by —
 * so a HiDPI screen pans at the same speed as a 1× one.
 *
 * Threading is [PenPacketStroke]'s, for the same reason: [packet] runs on the message thread and does
 * nothing but append to a lock-free queue; everything that writes state happens in [flush], on the frame
 * thread, woken once per batch by a conflated channel. No monitor is taken on either side, so the
 * driver's thread never waits on a frame and a frame never waits on the driver.
 */
internal class PenPacketPan(
    private val viewport: () -> Viewport,
    private val pageW: Float,
    private val pageH: Float,
    private val viewW: Float,
    private val viewH: Float,
    private val density: Float,
    private val onViewport: (Viewport) -> Unit,
    /** Called when this path takes the contact and when it lets it go. */
    private val onOwnership: (Boolean) -> Unit = {},
    /**
     * dp the sheet travels per dp the pen does: [penScrollGain], over Settings ▸ Scrolling's distance.
     */
    private val gain: Float = PAN_GAIN,
    /** The side a batch's travel was refused on, so the window can flash it (`EdgeBump`). */
    private val onEdge: (EdgeHit) -> Unit = {},
    /** The release glide, in dp of projected travel: the Scrolling section's *Smooth scrolling*. */
    private val onRelease: (Float, Float) -> Unit = { _, _ -> },
    /** The canvas's top-left corner and pixel size; packets outside are ignored in split view. */
    private val origin: () -> Offset = { Offset.Zero },
    private val size: () -> Size = { Size(Float.MAX_VALUE, Float.MAX_VALUE) },
    /** Invoked on tip-down inside bounds so stylus panning focuses the target pane. */
    private val onFocusPane: () -> Unit = {},
) {

    private val inbox = java.util.concurrent.ConcurrentLinkedQueue<PenPacket>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Where the contact was last seen, in the window's client pixels. Frame-thread only. */
    private var lastX = 0f
    private var lastY = 0f

    /** True between the tip's first packet and its lift. Frame-thread only. */
    var dragging: Boolean = false
        private set

    /** True while the current contact started on a surface over the sheet: it pans nothing until the lift. */
    private var contactIgnored = false
    private var contactIgnoredAtNanos = 0L

    /** When the previous reading arrived, and the release speed it implies in dp/s. Frame-thread only. */
    private var lastNanos = 0L
    private var velocityX = 0f
    private var velocityY = 0f

    /** One packet, from the driver's thread: no state, no lock, no viewport. */
    fun packet(packet: PenPacket) {
        inbox.add(packet)
        wake.trySend(Unit)
        DesktopDiagnostics.packet()
    }

    /** Suspend until the driver has something newer — what asks for the next frame. */
    suspend fun awaitPacket() {
        wake.receive()
    }

    /**
     * Everything the driver sent since the last frame, applied in its own order.
     *
     * The batch is **one** viewport write, not one per packet: a packet is a reading, not a frame, and 400
     * writes a second would recompose the window far more often than it can paint. The movement is the sum
     * of the batch's deltas, so the sheet still travels exactly as far as the pen did.
     */
    fun flush() {
        var dx = 0f
        var dy = 0f
        while (true) {
            val packet = inbox.poll() ?: break
            val moved = apply(packet) ?: continue
            dx += moved.first
            dy += moved.second
        }
        // Applied even when the batch ended the drag: a lift is not a reason to throw away the travel
        // that arrived with it, and the last frame of a pan is the one the eye follows.
        if (dx == 0f && dy == 0f) return
        val before = viewport()
        val after = before.pannedBy(dx, dy, pageW, pageH, viewW, viewH, margin = PAGE_MARGIN_DP)
        // A hand that has reached the paper's edge is told so by the flash, not by a page that stops.
        edgeRefusal(before, after, dx, dy)?.let(onEdge)
        DesktopDiagnostics.panPackets(dy)
        onViewport(after)
    }

    /**
     * One packet's effect on the pan: the dp the sheet moves by, or null when it moved nothing.
     *
     * A tip-down opens the pan and only records where it landed (a press with no movement is a click, not
     * a scroll); every later tip-down packet reports the distance the contact travelled; the lift ends the
     * drag and hands the contact back.
     */
    private fun apply(packet: PenPacket): Pair<Float, Float>? {
        // A full surface over the page owns the pointer: end a pan already in flight and ignore this contact.
        if (!PointerOwnership.pageIsLive) {
            if (dragging) release()
            contactIgnored = packet.tip
            if (packet.tip) contactIgnoredAtNanos = packet.atNanos
            return null
        }
        if (contactIgnored) {
            if (!packet.tip) {
                contactIgnored = false
                return null
            }
            val gap = packet.atNanos - contactIgnoredAtNanos
            val recovered = gap >= PenPacketStroke.CONTACT_IGNORED_GAP_NANOS &&
                !PointerOwnership.blocksAt(Offset(packet.x, packet.y))
            if (!recovered) {
                contactIgnoredAtNanos = packet.atNanos
                return null
            }
            contactIgnored = false
        }
        if (!packet.tip) {
            // The lift carries a position too, and the reach travelled just before it belongs to this
            // pan: dropping it would end every pan a few points short of where the hand stopped.
            val moved = if (dragging) deltaTo(packet) else null
            if (dragging) release()
            lastX = packet.x
            lastY = packet.y
            return moved
        }
        if (!dragging) {
            val localX = packet.x - origin().x
            val localY = packet.y - origin().y
            val box = size()
            if (localX < 0f || localY < 0f || localX > box.width || localY > box.height) {
                contactIgnored = true
                contactIgnoredAtNanos = packet.atNanos
                return null
            }
            // A tip-down on a surface over the sheet belongs to that surface, not to the page underneath.
            if (PointerOwnership.blocksAt(Offset(packet.x, packet.y))) {
                contactIgnored = true
                contactIgnoredAtNanos = packet.atNanos
                return null
            }
            onFocusPane()
            dragging = true
            onOwnership(true)
            lastX = packet.x
            lastY = packet.y
            return null
        }
        val moved = deltaTo(packet)
        lastX = packet.x
        lastY = packet.y
        return moved
    }

    /** The dp the sheet moves by for one reading, or null when the contact did not travel. */
    private fun deltaTo(packet: PenPacket): Pair<Float, Float>? {
        val dx = packet.x - lastX
        val dy = packet.y - lastY
        if (dx == 0f && dy == 0f) return null
        // A stylus pans **further than it travels**: a pen is moved by the wrist across a tablet's own
        // working area, not by the arm across a desk, so a 1:1 pan reads as a page that crawls under a
        // hand which is plainly moving. [gain] is that rule ([penScrollGain]) over Settings ▸ Scrolling's
        // distance, so the one setting that says how far a scroll goes governs the pen too — and the rule is
        // the sheet's own, so a notch, a hand and a pen are one distance with one extra.
        val moved = (dx / density * gain) to (dy / density * gain)
        // The hand's own readings arrive 400 a second, so a flick's last sliver is measurable here with
        // no clock of our own; a gap the driver swallowed does not get to invent a speed.
        val elapsed = packet.atNanos - lastNanos
        if (lastNanos != 0L && elapsed in NANOS_PER_READING..NANOS_PER_PAUSE) {
            val seconds = elapsed / 1_000_000_000f
            velocityX = SPEED_KEEP * velocityX + (1f - SPEED_KEEP) * (moved.first / seconds)
            velocityY = SPEED_KEEP * velocityY + (1f - SPEED_KEEP) * (moved.second / seconds)
        }
        lastNanos = packet.atNanos
        return moved
    }

    /**
     * End the pan where it is — the canvas's ticker also calls this when the packets go quiet.
     *
     * The lift is also the only moment the hand's speed is known, so the release glide is asked for here:
     * the same eased scroll a notch uses, projected from what the pen was doing when it left the glass. A
     * hand that stopped before lifting carries nowhere, and one that never moved asks for nothing.
     */
    fun release() {
        if (!dragging) return
        dragging = false
        onOwnership(false)
        if (velocityX != 0f || velocityY != 0f) {
            onRelease(velocityX * FLING_SECONDS, velocityY * FLING_SECONDS)
        }
        resetSpeed()
    }

    /** A new contact starts from no speed: the last flick's must not carry the next pan's release. */
    private fun resetSpeed() {
        lastNanos = 0L
        velocityX = 0f
        velocityY = 0f
    }
}

/** The fastest a reading may arrive from its predecessor (a 400 Hz stream) — below is a clock's own jitter. */
private const val NANOS_PER_READING = 1_000_000L

/** A gap wider than this is not a speed: the driver stopped, and the flick it would invent is not the hand's. */
private const val NANOS_PER_PAUSE = 100_000_000L

/** Weight kept from the previous reading in the release speed — the same smoothing `panByDrag` applies. */
private const val SPEED_KEEP = 0.6f

/**
 * How much further the page travels than the pen does, on the pen's own packets — the sheet's one extra over
 * the distance a notch and a hand share ([PEN_GAIN]).
 *
 * A stylus is held like a pen: the hand moves it a few centimetres while the page has to cross a window that
 * may be forty wide, so matched 1:1 the pan reads as broken rather than precise. It was 1.6 and is now 1.25:
 * at 1.6 the pen ran visibly ahead of the wheel set beside it. The number lives in the sheet, next to the
 * hand's and the notch's, so the three inputs cannot drift into three rules.
 */
internal const val PAN_GAIN = PEN_GAIN

/**
 * The hand's packet pan, composed while the **Hand** slot is picked (or Space is held, which is the same
 * pan) on a host that has a packet stream.
 *
 * Nothing is drawn from it: the page itself moves, so a frame is asked for by a packet and the canvas
 * repaints the sheet at the new offset. A tool that inks is not composed here at all — its strokes are
 * [PenPacketStrokes]'s — so one contact is never claimed twice.
 *
 * [viewport] is a **reader**, not the viewport the composition was built with: a batch is applied to the
 * sheet where it is at that moment, for the reason `panByDrag` gives — two writers of one offset, and a
 * pan measured from a stale base puts the page back where the gesture began.
 */
@Composable
internal fun PenPacketPan(
    viewport: () -> Viewport,
    pageW: Float,
    pageH: Float,
    viewW: Float,
    viewH: Float,
    density: Float,
    onViewport: (Viewport) -> Unit,
    /** The canvas's shared ownership flag: what stands the Compose pan aside. */
    owns: MutableState<Boolean>,
    /** The canvas's edge reading: a pan that reaches the paper's side flashes it (`EdgeBump`). */
    edge: EdgeBumpState,
    packets: PenPacketSource?,
    origin: () -> Offset = { Offset.Zero },
    extent: () -> Size = { Size(Float.MAX_VALUE, Float.MAX_VALUE) },
    onFocusPane: () -> Unit = {},
) {
    // Settings ▸ Scrolling is the reader's answer to *how a scroll goes*, and the pen is a scroll: the
    // distance scales the pan, and the release carries on with the fluidity a notch glides with. The pan
    // keeps its own scroller so a flick never leaves a glide running over the next stroke.
    val navigation = LocalNavigationState.current
    val scroller = rememberSmoothScroller()
    // The latest reader, never the value it answered at composition: a flush happens on a packet, which
    // may land long after the frame that composed this.
    val live by rememberUpdatedState(viewport)
    val liveOrigin by rememberUpdatedState(origin)
    val liveExtent by rememberUpdatedState(extent)
    val liveFocus by rememberUpdatedState(onFocusPane)
    val pan = remember(density, pageW, pageH, viewW, viewH, navigation.scrollStepDp) {
        PenPacketPan(
            viewport = { live() },
            pageW = pageW,
            pageH = pageH,
            viewW = viewW,
            viewH = viewH,
            density = density,
            onViewport = onViewport,
            onOwnership = { owns.value = it },
            gain = penScrollGain(navigation.scrollStepDp),
            onEdge = edge::report,
            origin = { liveOrigin() },
            size = { liveExtent() },
            onFocusPane = { liveFocus() },
            onRelease = { dx, dy ->
                if (navigation.smoothScroll) {
                    scroller.flingBy(
                        dx = dx, dy = dy,
                        currentViewport = { live() },
                        pageW = pageW, pageH = pageH,
                        viewW = viewW, viewH = viewH,
                        fluidity = navigation.scrollFluidity,
                        onViewport = onViewport,
                    )
                }
            },
        )
    }
    // A page left behind must not keep gliding the sheet it panned.
    DisposableEffect(pan) { onDispose { scroller.cancel() } }
    DisposableEffect(packets, pan) {
        val stop = packets?.listen(pan::packet)
        // Leaving the hand (the next tool, another page) must hand the contact back: a stuck flag would
        // make the Compose pan of the *next* gesture do nothing at all.
        onDispose {
            stop?.invoke()
            pan.release()
            owns.value = false
        }
    }
    LaunchedEffect(pan) {
        while (true) {
            pan.awaitPacket()
            pan.flush()
            withFrameNanos { }
        }
    }
}
