# Audio replay: the playhead and the karaoke

> Read when you touch playback, the playhead, seeking, the audio tap, or the karaoke that follows the ink.
> For the task: [Recording audio while you write](guide-audio.md), [The words this guide uses](guide-glossary.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

## The playhead

Playback publishes **where it is**: `AudioSession.playheadMs` (null while no clip is on),
`clipDurationMs`, `nowPlaying` and `seek(ms)`, all reading the one `Playhead` beside the player. A clip is
on in one of two ways, and the difference is why the playhead is a class of its own — every rule it
enforces is ours, not the platform's. **Sounding:** the position is the media stack's, a seek is clamped
to the clip's own length so a drag past the end lands on it, and a seek reads as the position it asked for
until the stack gets there, since `MediaPlayer.seekTo` is asynchronous and `currentPosition` reports where
playback *was* for a moment after it. **Held:** nothing is sounding — a pause, or a position scrubbed with
the sound off — so the position is ours and moves only when we seek it, over the same one player (a scrub
never opens a second). Pausing therefore keeps the clip *on* and shows the writing where it stopped, while
**Stop** lets it go and lets the page paint itself again. None of that needs a device to exercise, which
is the point of the seam (`audio/Playhead.kt`, JVM-tested).

*Which side the recording has to suit.* A `.xopp` and a `.mobix` want opposite things from a codec, so the
format decides: **size** for the container, which bundles the audio and can afford Opus, and
**compatibility** for the interchange file, whose `fn` has to name a file desktop Xournal++ plays. Nothing
transcodes, so a compressed recording that does reach a `.xopp` export — a `.mobix` saved as one — is
written out beside the file **as itself** and reported to the user, rather than renamed to a `.wav` holding
Opus bytes.

## Replay: the karaoke

**Mode 1 — playback.** The clock, the loop and the painting are live: `AudioSession.playheadMs`/`seek`/
`nowPlaying` publish where a clip is, `render/KaraokeFrameDriver.kt` posts a `Choreographer` frame per
vsync while one sounds and puts the state onto the surface (`KaraokeStrokeAnimator.State`, read as
`DrawingSurfaceView.karaokeState`), and the paint loop applies that state's directive per stroke
(`render/DrawingSurfaceKaraoke.kt`): a stroke the recording has not reached is drawn **dimmed**, the one
being written is drawn as its visible prefix with a glowing tip at the nib, and every other stroke is
drawn exactly as it is. A page painted at the playhead **cannot come out of the ink cache** — the cached
bitmap holds the recording's strokes as finished, and no blit can un-draw writing that has not happened —
so one page is drawn directly for as long as a clip sounds — and only a page that carries that recording: a page with none of it resolves every stroke to `Normal`, so it keeps the cache blit instead of being redrawn stroke by stroke every frame. The driver owns its frames rather than asking
for a repaint per tick, because the surface's own `render()` no-ops while a fling is running; it publishes
`null` on completion, on a stop and when the editor goes away, so a page never freezes at its last dimmed
frame. A **pause** is the one stop that clears nothing: the clip is *held*, the state stays published and
the loop ends.

**Mode 2 — the interactive half.** The Audio pop-up plays, pauses and stops the clip that is on, and
carries a **scrubber** over the clip's own length. Dragging it moves the playhead (`AudioSession.seek`,
which walks a held clip and seeks a sounding one, reusing the one player), and the canvas repaints where
it landed — one publish per drag step rather than a frame per vsync, since nothing moves between the
drag's events.

*The ink-to-audio direction is the Play object tap.* `AudioTap.pickStroke` says which stroke the point
landed on, and the stroke's **ink** decides it: a box rule is the right tolerance for grabbing
an element and the wrong one for asking where in a recording a tap landed, because a diagonal
stroke's rectangle covers everything around its ink. So the pick takes the topmost stroke whose
**path** passes within reach of the point (its own half-width or `ElementBounds.TAP_PAD`, whichever
is greater); when that ink carries no recording it falls back to the recorded stroke whose ink is
nearest, so a stroke drawn over a recording never makes that recording unreachable; and it answers
null when the point hit no ink at all, so the shell can say in one sentence why nothing plays instead
of leaving the tap looking broken. With finger drawing off, a finger still pans the page and only the
pen picks (`InputClassifier.playModePans`).

*What that tap starts.* The clip begins at the **stroke's own offset**, never at 0:00 — the Play
button is the one that plays a recording from its head. The tablet hands the stroke's `AudioRef` over
(`AudioSession.play`, whose contract is the stroke's own offset), and the window goes one step finer:
`DesktopAudioSession.tapAt` starts at the point touched, through `KaraokeStrokeAnimator.seekTimeMs`,
which adds the stroke's own deltas up to the nearest point. A stroke with no deltas — a `.xopp`
import, a `.mobix` written before the telemetry landed — has no times to be precise with, so the
point is unavailable and the stroke's stamp is all either shell can promise; and a gap *inside* one
keeps its earlier points trusted and its later ones unknown, because summing a missing delta as zero
would start a clip too early rather than say it does not know. **The point touched is the rule both
shells should keep** — it is what makes a tap on the fifth word play the fifth word — and the tablet
still starts at the stroke's head, the one place where the two shells answer a tap differently.

**The window runs both modes from the same objects.** `DesktopKaraoke` publishes the player's own position
— once per vsync while sound is coming out, once when it is held — and `PageCanvas` paints the page
**directly** for as long as a clip is on, because a `PagePicture` holds the recording as finished;
`PageView`'s element loop applies `KaraokeStrokeAnimator.resolve` per stroke, so the dimming, the cut
prefix and the glowing nib are the tablet's own rules. When the clip is let go, the recorded picture is
replayed again. The transport is the header's audio capsule: its scrubber walks a held or sounding clip
through the same `seek`, and its speed button resamples in the player's feeder while the clock keeps
counting the *recording's* frames, so the karaoke stays in the clip's own time at every speed.

**Finding the writing, and the pill that sits over it.** `AudioInkAligner` answers one question: which
strokes were being written at a given moment of a named recording (`findStrokesAtTime`, a `startMs` plus
the stroke's own $\Delta t$ sum, with a three-second tolerance), and the mini-player uses it to scroll the
canvas to the writing the playhead has reached. There is no speech recognition and no transcript: the
words spoken over a lecture are not turned into text, so search covers typed text, PDF text and handwriting
only. The **HUD pill (`AudioMiniPlayer`)** is a draggable frosted pill over the canvas with the waveform
(`AudioWaveformExtractor` decodes normalized amplitudes with in-memory caching), the inking density map,
±5 s skips and a speed selector (0.8× · 1.0× · 1.25× · 1.5× · 2.0×, pitch preserved). Its width is fixed
(300 dp), so the header is a weighted `Row`: the controls are measured first and the clip title — which
carries the document's name — gets the leftover space and ellipsizes there, where before an uncapped name
pushed the speed selector out of the pill.


## The window's playback (`desktop/`)

The window has one player: the `Playhead` rules above, over the JVM's own decoders, so a clip behaves on
the PC as those rules say it does on the tablet.

*Playing back.* `DesktopAudioSources` reads a `.wav` as seekable PCM and an `.ogg` as Ogg pages
(`OggOpus`, the container layer, pure Kotlin and tested without a device) around Opus packets decoded by
**Concentus**, a pure-Java decoder, so the packaged window ships no native codec. An `.m4a`/AAC recording
is refused in words — a plain JVM has no AAC decoder, and renaming it would be a lie. The player streams a
few kilobytes at a time (a lecture is never a `ShortArray`), writes them to a `SourceDataLine`, and
reports its position through the shared `Playhead`, so a seek reads as where it was asked for until the
sound arrives.

*The transport.* A clip on screen turns the header's audio pill into the **transport**, because the window
has no second surface for it: the pill's **Playback** state offers `[Play / Pause]` (accented) and `[Close]`
(its Idle and Recording states are [audio.md](audio.md)'s), the readout becomes `position / length`, the
buttons are joined by a **scrubber** (a hairline whose drag calls `seek`, landing on the clip's ends rather
than past them — `scrubMs`), a **speed** button walks `1× · 1.25× · 1.5× · 2×`, and a **close** (the × after the speed)
lets the clip go — nothing else in the window can, so without it a recording stayed on the header for
good. A pause **holds** the streamed feeder rather than reading on: the loop waits at the held clip and a
stopped line's empty write is never taken for the end of the take, which used to jump the playhead to its
last word and close the transport on the pause. The speed is the feeder's own resample (`resample`,
linear, applied per chunk), while the clock keeps counting the *recording's* frames — a clock counting
written samples would run at half speed at 2× and put the karaoke a word behind. The transport's controls
are the pill's, not a floating panel: the owner asked for the tablet's capsule in the window's header, and
a second transport over the page would be a second place where "where am I" can be wrong. **Play starts
the take, not a stroke**: the button plays the recording from its head, because a stroke's `ts` links that
stroke to the sound rather than marking where the take begins — starting at the last stroke's stamp, which
is what the page's last element answers, dropped the first seconds of any take written over more than one
stroke. A clip already on screen resumes where it stands instead, and one that has ended plays again from
its head.

*What a seek costs.* A tap or a scrub is a **seek**, never a second open: the window keeps the decoder and
the output line for the clip it already holds, and tapping that recording again repositions them, where
reopening cost a device handshake and a full re-read of the file before the first sample sounded — a
click that looks like a click that missed. On an `.ogg` the seek is a **jump**: `OpusSource` builds the
packet timeline at open, so the packet holding the millisecond asked for is a binary search away and a tap
near the end of a minute-long take decodes two packets (~0.2 ms) instead of every packet from the head
(measured 78–121 ms on that clip, and linear in its length) — which a 100 ms device buffer hears as a gap
and a stutter. On a `.wav` it is arithmetic.

*What the clock counts.* The position is the frames written **minus the line's own backlog**
(`PcmLine.queuedFrames`), so the readout and the karaoke follow the sound being heard rather than the
sound already handed over; and the feeder finishes a chunk even when `SourceDataLine.write` accepts only
part of it, because a dropped tail is a hole in the sound.

*A clip belongs to its tab, like a take.* Switching documents lets the sound go, so the pill, the
transport and the karaoke always describe the document on screen (`DesktopAudioSession.of` answers per
tab); [audio.md](audio.md) states the same rule for the take.
