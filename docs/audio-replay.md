# Audio replay: the playhead and the karaoke

> Read when you touch playback, the playhead, seeking, or the karaoke that follows the ink.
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
drag's events. The **ink-to-audio** direction is the Play object tap, and the clip it starts **always begins at 0:00**: a
stroke's offset records when it was drawn — telemetry about the ink — and is not a place the user asked
playback to begin, so neither a tap nor the Play control seeks into the recording. `KaraokeStrokeAnimator.seekTimeMs`
still lands a point-precise start for a caller that wants one, and is library code in both shells. **Which** stroke that is comes from `AudioTap.pickStroke`, and the stroke's **ink** decides
it: a box rule is the right tolerance for grabbing an element and the wrong one for asking where in a
recording a tap landed, because a diagonal stroke's rectangle covers everything around its ink — so the
tap takes the topmost stroke whose **path** passes within reach of the point, falls back to the recorded
stroke whose ink is nearest when the ink under the pointer carries no recording, and never lets a stroke
drawn over a recording make that recording unreachable. Reading a timeline is the same question on the desktop: a stroke with no
deltas — a `.xopp` import, a `.mobix` written before the telemetry landed — has no times to be precise
with, and a gap *inside* one has its earlier points trusted and its later ones not, because summing a
missing delta as zero would start a clip too early rather than say it does not know.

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

