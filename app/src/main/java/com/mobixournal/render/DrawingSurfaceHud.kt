/**
 * The pen-tip radial HUD's state and its half of the input path: the summon, the flick that tracks a
 * slot, and the release that commits one or cancels.
 *
 * The HUD is a **hover** gesture (docs/ui-modernization.md, *The pen-tip HUD*): the barrel button is
 * pressed with the tip off the glass, the pen moves until the slot it wants is under it, and the
 * release commits that slot. Nothing is drawn at the nib while the tip is down, so a flick can never
 * leave a stroke; a tip that lands while the ring is open cancels it instead (see `handleTouch`).
 *
 * The geometry itself lives in [RadialHud] — plain Kotlin, tested on the JVM — and this file is the
 * view's adapter over it: pixels from the view's density, a repaint, and a haptic tick per boundary.
 */
package com.mobixournal.render

import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import com.mobixournal.design.MotionTokens
import com.mobixournal.design.ToolGlyph
import com.mobixournal.ui.catalogueGlyph
import com.mobixournal.ui.ringToolFor
import kotlin.math.sqrt

/**
 * How the ring was opened, which decides how it closes.
 *
 * - [HOLD] — the barrel is **held** (Settings → Barrel button → *While held* = HUD): a hover gesture,
 *   so letting the button go commits the slot under the pen and a tip landing cancels.
 * - [TAP] — a **double-click** opened it (Settings → Barrel button → *Double-click* = Ring).
 *   There is no held button to release, so the ring is a picker: it stays on screen until the user
 *   taps a slot, and only that tap (or a tap well outside the ring) takes it away. The press that
 *   completed the double-click used to be the release that committed it, which is why the ring
 *   flashed open and shut before a single slot could be reached.
 */
enum class HudTrigger { HOLD, TAP }

/** The open ring: where its centre is, the slot the pen is over, and how it was opened. */
internal data class HudState(
    val cx: Float,
    val cy: Float,
    val active: Int? = null,
    val trigger: HudTrigger = HudTrigger.HOLD,
)

/** True when Settings → Stylus → Barrel button → *While held* is set to the HUD. */
internal val DrawingSurfaceView.barrelSummonsHud: Boolean
    get() = inputSettings.barrelAction == BarrelAction.HUD

/**
 * Where the ring is anchored: the nib as the last hover reported it. A pen that only sends key
 * events has no hover position, so the last one is still the best answer — and the view centre is
 * the fallback for a session where the pen has never hovered.
 */
internal fun DrawingSurfaceView.nibAnchor(): Pair<Float, Float> =
    if (hovering) hoverX to hoverY else if (hoverX != 0f || hoverY != 0f) hoverX to hoverY
    else width / 2f to height / 2f

/**
 * Open the ring at the nib, or close it without committing when it is already open — the "second
 * press dismisses" half of the gesture. A press that arrives while the tip is on the glass is
 * ignored: the ring is a hover surface, and opening it mid-stroke would steal the pen from the page.
 */
internal fun DrawingSurfaceView.summonRadialHud(trigger: HudTrigger = HudTrigger.HOLD) {
    if (hud != null) {
        dismissRadialHud(commit = false)
        return
    }
    if (hudSlots.isEmpty()) return
    if (ink.current != null || erasing || placing || scroll.active) return
    val (x, y) = nibAnchor()
    hud = HudState(x, y, trigger = trigger)
    radialHudAnimator().startOpen()
}

/**
 * A touch that lands while the ring is **open as a picker** ([HudTrigger.TAP]): the slot under the
 * finger is chosen and the ring goes away; inside the ring but off a slot nothing happens (the tap
 * was aimed at the ring, not through it); well outside it the tap is a deliberate "not now" and the
 * ring closes without changing anything.
 *
 * Returns true when the touch belonged to the ring, so the caller consumes it instead of starting a
 * stroke under the picker.
 */
internal fun DrawingSurfaceView.tapRadialHud(x: Float, y: Float): Boolean {
    val open = hud ?: return false
    val density = resources.displayMetrics.density
    val ringRadius = RadialHud.RING_RADIUS_DP * density
    val slotRadius = RadialHud.SLOT_DIAMETER_DP * density / 2f
    val index = RadialHud.slotIndexAt(
        cx = open.cx,
        cy = open.cy,
        x = x,
        y = y,
        count = hudSlots.size,
        ringRadiusPx = ringRadius,
        slotRadiusPx = slotRadius,
        deadZonePx = RadialHud.DEAD_ZONE_DP * density,
    )
    if (index != null) {
        hud = open.copy(active = index)
        dismissRadialHud(commit = true)
        return true
    }
    val distance = sqrt((x - open.cx) * (x - open.cx) + (y - open.cy) * (y - open.cy))
    if (distance <= ringRadius + slotRadius + HUD_AIR_DP * density) {
        render()
        return true
    }
    dismissRadialHud(commit = false)
    return true
}

/** Track the pen over the open ring: the slot under it lights up, with a tick per boundary crossed. */
internal fun DrawingSurfaceView.trackRadialHud(x: Float, y: Float) {
    val open = hud ?: return
    val density = resources.displayMetrics.density
    val index = RadialHud.slotIndexAt(
        cx = open.cx,
        cy = open.cy,
        x = x,
        y = y,
        count = hudSlots.size,
        ringRadiusPx = RadialHud.RING_RADIUS_DP * density,
        slotRadiusPx = RadialHud.SLOT_DIAMETER_DP * density / 2f,
        deadZonePx = RadialHud.DEAD_ZONE_DP * density,
    )
    if (index == open.active) return
    hud = open.copy(active = index)
    // A tick on each boundary crossing is what makes the ring readable without looking at it; a
    // release into the dead zone or off the ring has no slot to tick. `performHapticFeedback`
    // already answers the device's own haptics preference, so there is no second switch to keep.
    if (index != null && hudHaptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    render()
}

/**
 * Take the ring off screen. [commit] is the release: the slot under the pen runs, through the one
 * callback the editor owns; a cancelled gesture passes false and changes nothing.
 *
 * The ring is cleared and repainted *before* the callback runs, so a tool switch's own repaint
 * cannot draw a stale ring over the page.
 */
internal fun DrawingSurfaceView.dismissRadialHud(commit: Boolean) {
    val open = hud ?: return
    hud = null
    radialHudAnimator().startClose(open)
    if (!commit) return
    val slot = open.active?.let { hudSlots.getOrNull(it) } ?: return
    onHudPick?.invoke(slot)
}

// --- the pen-tip radial HUD ---------------------------------------------------------------

/**
 * Paint the open ring: the floating glass disc, the hairline ring, one face per slot and the accent
 * ring around the slot the pen is over. Everything rides the canvas chrome ([CanvasChrome]) and the
 * theme's floating fill and ink, so the HUD is the same material as a menu — it is a floating
 * surface that happens to be round, not a scrim laid over the page.
 *
 * Faces are read at a glance, which is the point of the ring: a swatch is its own colour, a width is
 * a dot whose radius is the width, and a tool is its catalogue glyph ([drawToolGlyph]).
 */
internal fun DrawingSurfaceView.drawRadialHud(canvas: Canvas) {
    val animator = existingRadialHudAnimator()
    val open = hud ?: animator?.closingHud ?: return
    val count = hudSlots.size
    if (count == 0) return
    val progress = (animator?.progress ?: 1f).coerceIn(0f, 1f)
    if (progress <= 0.01f && hud == null) return
    val density = resources.displayMetrics.density
    val slotRadius = RadialHud.SLOT_DIAMETER_DP * density / 2f
    val ringRadius = RadialHud.RING_RADIUS_DP * density
    chrome.hudActive.strokeWidth = 2.5f * density
    chrome.hudRim.strokeWidth = 1f * density
    val discRadius = ringRadius + slotRadius + HUD_AIR_DP * density
    val scale = MotionTokens.Canvas.RADIAL_HUD_START_SCALE +
        (1f - MotionTokens.Canvas.RADIAL_HUD_START_SCALE) * progress
    val useLayerAlpha = progress < 0.999f
    val layerSave = if (useLayerAlpha) {
        canvas.saveLayerAlpha(
            open.cx - discRadius - 4f * density,
            open.cy - discRadius - 4f * density,
            open.cx + discRadius + 4f * density,
            open.cy + discRadius + 4f * density,
            (progress * 255f).toInt().coerceIn(0, 255),
        )
    } else {
        canvas.save()
    }
    canvas.scale(scale, scale, open.cx, open.cy)
    canvas.drawCircle(open.cx, open.cy, discRadius, chrome.hudSurface)
    canvas.drawCircle(open.cx, open.cy, discRadius - chrome.hudRim.strokeWidth / 2f, chrome.hudRim)
    for (index in 0 until count) {
        drawRadialHudSlot(canvas, open, index, count, ringRadius, slotRadius, density)
    }
    // The nib marker: the ring is anchored *here*, which is what makes it a control at the pen
    // rather than a palette somewhere on the screen.
    canvas.drawCircle(open.cx, open.cy, 3f * density, chrome.hudInk)
    canvas.restoreToCount(layerSave)
}

private fun DrawingSurfaceView.drawRadialHudSlot(
    canvas: Canvas,
    open: HudState,
    index: Int,
    count: Int,
    ringRadius: Float,
    slotRadius: Float,
    density: Float,
) {
    val (x, y) = RadialHud.slotCenter(open.cx, open.cy, index, count, ringRadius)
    val picked = open.active == index
    // The picked slot sits on the contract's steel plate, so an ink-coloured glyph or a thin
    // width dot still reads against the glass.
    if (picked) canvas.drawCircle(x, y, slotRadius, chrome.hudPlate)
    when (val slot = hudSlots[index]) {
        is HudSlot.Colour -> {
            chrome.hudSwatch.color = slot.argb
            canvas.drawCircle(x, y, slotRadius - 2f * density, chrome.hudSwatch)
            canvas.drawCircle(x, y, slotRadius - 2f * density, chrome.hudSwatchRim)
        }
        is HudSlot.Width -> canvas.drawCircle(x, y, widthDotRadius(slot.pt, density), chrome.hudInk)
        is HudSlot.ToolFace -> drawToolGlyph(
            canvas,
            glyphOf(slot.tool),
            x,
            y,
            slotRadius,
            chrome.hudGlyph,
            chrome.hudGlyphPath,
        )
    }
    if (picked) canvas.drawCircle(x, y, slotRadius + 3f * density, chrome.hudActive)
}

/** Air between the slot band and the glass disc's edge, in dp. */
private const val HUD_AIR_DP = 10f

/** A width slot's dot: 2.5 dp at the thinnest tip, about 12 dp at the widest. */
private fun widthDotRadius(pt: Float, density: Float): Float =
    (2.5f + 9.5f * sqrt((pt / 15f).coerceIn(0.1f, 1f))) * density

/**
 * The catalogue glyph for a ring face, read from the app's own table (`EditorTool.catalogueGlyph`): the ring
 * can hold any tool the rail does, so its picture has to come from the one place that answers what a tool
 * looks like — a second table here is how the ring and the rail would drift apart.
 */
private fun glyphOf(name: String): ToolGlyph = ringToolFor(name)?.catalogueGlyph() ?: ToolGlyph.PEN
