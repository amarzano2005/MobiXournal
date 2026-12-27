# Audio: recording, bundling and what leaves the file

> Read when you touch audio recording, bundling, or the sidecar files a `.xopp` refers to.
> For the task: [Recording audio while you write](guide-audio.md), [The words this guide uses](guide-glossary.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

This page owns recording and storage in both shells. What a recording does to the page while it sounds — the playhead, seeking and the karaoke — is [audio-replay.md](audio-replay.md)'s. Strokes carry Xournal++'s `fn`/`ts` link; `.mobix` also preserves each point's time for precise replay.

## Recording (`audio/`)

The **Audio** rail slot toggles capture. `AudioSession.startRecording(compressed)` names the file with the
desktop's local-time `yyyy-MM-ddTHH-mm-ss` convention plus the extension of the container the recorder it
picked writes, and **the document's own format picks the recorder**: a `.mobix` records compressed audio —
**Ogg/Opus** (`audio/OpusAudioRecorder.kt`: `AudioRecord` at 48 kHz mono, `MediaCodec`'s `audio/opus` at
32 kbps into the platform's Ogg muxer) with an **M4A/AAC** fallback (`audio/AacAudioRecorder.kt`: 44.1 kHz
mono, 32 kbps, `audio/mp4a-latm` into an MP4 muxer), $\approx 15\text{ MB}$ an hour against
$> 300\text{ MB}$ of WAV — while a `.xopp` records the WAV sidecar the desktop plays (`AudioRecorder`:
44.1 kHz mono 16-bit PCM into `WavWriter`, which frames the RIFF header itself because Android has no WAV
encoder and patches its two length fields on close).

**Nothing is transcoded or renamed.** An `.ogg` stream from another writer keeps `.ogg`, and the sniffed
container is what an entry is named after (`MobixAssetSink.suffixFor` — `RIFF`/`WAVE` -> `wav`, `OggS` ->
`ogg`, `ftyp` -> `m4a`). The codec follows the document's format at the moment recording starts, so a
recording made while the document was a `.xopp` is WAV, and a later **Save As `.mobix`** bundles those WAV
bytes untouched (~5.3 MB a minute, so ~160 MB for half an hour): because nothing is transcoded, that file
is as big as its WAV rather than as small as an Opus recording would have been. A `.mobix` on a device
with no compressed encoder falls back to the WAV path rather than failing, and the file's name always says
which container it holds. All three recorders ask for `MediaRecorder.AudioSource.VOICE_RECOGNITION` first
— the source Android tunes for speech (automatic gain, noise suppression) — and fall back to
`MIC`/`DEFAULT` when a device does not offer it. `RECORD_AUDIO` is requested the first time Record is
pressed; everything else in the app works without it.

### Bundled audio (`assets/`)

- A take the recorder is **still writing** is not bundled by a save: its entry would be named by a hash computed before
  the file stopped growing, so the archive's own asset check would refuse the write. The stroke keeps its sidecar name and
  the next save bundles the finished file (`audio/AudioBundleRule.kt`).
- A recording the app's stores hold is **bundled** into the archive by content hash
  (`assets/aud_<sha256>.<ext>`, [mobix-assets.md](mobix-assets.md)), so the same recording
  referenced twice is stored once: a save and an open go through
  `MobixAssetSink.add(bytes, AssetKind.AUDIO)` and `io/BundledPageAssets.kt` respectively.
- Page reads register bundled audio without copying it (`io/BundledPageAssets.kt`). Workers resolve independent payloads through `DeferredRecordings` before playback/export, retaining sidecar names, and **the archive they read is the session's**: `io/MobixOpenSessions.kt` keeps the staged copy until the document is released, because sweeping it with the open left every bundled recording unplayable and every repack save without its entries. Atomic publication preserves an old file if extraction fails and allows retry.
- **A recording is streamed, never held.** `format/mobix/MobixPayload.kt` describes how to open it;
  hashing, deflating and copying read 64 KiB chunks. Bundling a 30-minute WAV formerly needed three
  lecture-sized buffers and could exhaust memory. Adoption also streams (`io/BundledAudio.kt`),
  keeping memory independent of the recording's duration.
- The audio is bound to the document and cannot be detached when sharing or syncing; a `.xopp` exported
  from it is the one shape that still needs a sidecar file on disk.

### Android audio work and frame pacing

Composition reads published preview state (`MainActivityAudioPreview.kt`) without scanning pages. Compressed waveforms decode via `audio/CompressedWaveform.kt` (sampling 3 windows per block for takes > 1 min via `audio/WaveformScan.kt`), cached in a tiny `audio/WaveformSidecar.kt`. Local recordings (`AudioSession.localRecording`) decode eagerly; bundled clips resolve only when a player is visible.
`AudioReferenceIndex` caches page-scoped (`read(only = …)`) references; `audio/AudioSeekIndex.kt` builds the stroke timeline once per clip; unedited `.mobix` opens snapshot the staged archive (`MobixTabSnapshots`) instead of re-encoding pages.
Background indexing and seek navigation use independent ZIP readers (`AudioPreviewReader.kt`), avoiding the canvas reader lock and its five-page LRU. Tab-owned lifecycle jobs reject stale results and check cancellation between pages.
Sidecar discovery and SAF copies run off main (`MainActivityAudioSidecars.kt`); bundled recordings are not imported from a sidecar folder. `AudioWaveformExtractor` keeps 16 file versions keyed by path, length, timestamp and sample count; cache locks never cover cancellable chunked reads.
The canvas follows vsync; `AudioUiCadence` limits moving player-chrome updates to 10 Hz, with immediate pause/stop publication. UI playback awaits asynchronous decoder preparation and then uses a prepared-only entry point; pause/resume retains that player.

### A take, and its tab

**A take belongs to the tab it started in** (`com.mobixournal.audio.ownsRecording`). Switching tabs does
not hand the microphone to the new document: the running take keeps its owner, ink drawn elsewhere carries
no `fn`, and the other tab's capsule shows a disabled microphone naming the tab that is recording. The
shade's Stop ends it wherever it was started, and closing its tab finishes it.

### Background capture and a standalone copy

- **Background capture (`AudioRecordingService`)** — an Android foreground service
  (`FOREGROUND_SERVICE_MICROPHONE`) holding a partial wake lock and showing an ongoing notification with
  an elapsed chronometer and two actions, **Pause/Resume** and **Stop**. The shade is the recording's
  remote control for a lecture written elsewhere in the app: both buttons call the same session methods
  the mini capsule calls (`AudioSession.pauseRecording`/`resumeRecording`, and the editor's Stop), and the
  notification is rebuilt from that one state (`AudioRecordingService.notifyPaused`), so it never says
  "recording" for a paused session or the reverse. The capsule's resume button reads as a **record dot**,
  not the play triangle beside it. A paused recording keeps the microphone open — the capture is muted,
  not closed — so resuming costs no new file and no gap. **The service outlives nobody**: it answers
  `START_STICKY` so a recording survives the app leaving the screen, but a sticky restart after the
  process was killed arrives with a null intent and the take died with that process, so the service stops
  itself (`START_NOT_STICKY`) instead of lingering with no notification. Stopping from the editor or
  teardown calls `stopService` rather than `startService`, so tapping Stop from the shade in the
  background never throws `IllegalStateException`, and recording and playback are mutually exclusive
  (starting a take stops active playback, while playback is blocked during recording).
- **Standalone export (`AudioStandaloneExporter`)** — an option (`saveStandaloneAudio` in settings and the
  audio pop-up) that exports an independent copy of each completed recording into the device's public
  `Music/MobiXournal` or `Recordings/MobiXournal` collection via MediaStore. **What leaves is `.m4a`,
  never the recorded container**: outside the app Ogg/Opus is the format uploaders most often refuse, and
  a lecture-length WAV is hundreds of megabytes. `audio/AudioTranscoder.kt` decodes the recording
  (`MediaExtractor` + `MediaCodec`) and re-encodes it mono at 48 kbps into MP4/AAC — the one encoder
  every Android device must provide — writing `<same timestamp>.m4a` in the cache. Nothing is lost to the
  conversion: a recording already in M4A is copied as it is, and a transcode that fails (unsupported
  source stream, no encoder, a busy codec) exports the original bytes under their own name and media type.
- **The `.m4a` is encoded during the lecture (`audio/StandaloneAudioTap.kt`)** — the same PCM feeds a
  second sink, which encodes MP4/AAC (`MediaCodec` + `MediaMuxer`, 48 kbps mono) into
  `audio-standalone/<recording stem>.m4a` on its own thread, so Stop costs a copy instead of a conversion
  and the moment the user closes the app is not the moment a transcode has to run. The sink is bounded:
  an encoder that falls behind drops chunks rather than slowing the microphone, and one that cannot open
  at all leaves the work to `audio/AudioTranscoder.kt`.
- **What the closing process did not finish resumes next launch (`audio/AudioPendingWork.kt`)** — the
  export leaves an entry in `audio-pending.txt` when it starts and removes it when it finishes, and
  `resumePendingAudioWork` copies the pre-encoded `.m4a` out on the next launch. A job whose recording
  and pre-encoded copy are both gone is dropped rather than retried forever; a line an older build wrote
  for a job this one no longer runs is skipped.

## Stamping a stroke

The surface's `audioStamp` hook is read **inside `appendStroke`**, the single funnel every committed
stroke passes through — so freehand and shapes are both stamped, and the audio machinery stays out of the
drawing hot path. The `ts` it stamps comes from the *bytes written so far* (`WavWriter.durationMs`), not
wall time, so a stroke's offset points at the sample it was really drawn over even if the capture thread
stalls.

Every `StrokePoint` in a synchronized stroke also records a relative time delta $\Delta t$ in milliseconds:
$$t_{\text{abs}}(P_i) = T_{\text{stroke\_start}} + \sum_{k=0}^{i} \Delta t_k$$

```json
"audioRef": { "filename": "2026-08-02T09-14-33.wav", "assetId": "assets/aud_7a9f1c0e…wav", "startMs": 14250 },
"points": [ { "x": 120.4, "y": 80.2, "dtMs": 0 }, { "x": 121.0, "y": 81.5, "dtMs": 12 } ]
```

## The window's audio (`desktop/`)

**The window's audio (`desktop/`).** The three facts both shells must agree on live in `mobix-core/audio/`:
the `fn`/`ts` link (`AudioFiles.kt` — `withAudio`, `documentAudioFiles`, `audioFileName`), the RIFF writer
a `.xopp` sidecar needs (`WavWriter`), and the playhead's rules (`Playhead`, which
[audio-replay.md](audio-replay.md) owns). The window is a client of
them, so a stroke stamped on the PC replays on the tablet and a position means the same thing on both
screens. **Playing a clip back** — the decoder, the seek, the clock and the transport — is
[audio-replay.md](audio-replay.md)'s.

*Where a recording lives.* `DesktopAudioStore` uses a private folder per document under
`%APPDATA%\MobiXournal\audio`, keyed by its origin path. Stroke references keep their original bare
names; playback, recording, saving and recovery use that document's store. Rehoming keeps a running
take's store; per-document bindings resolve immutable hashed copies, so reopening the old path cannot
overwrite a moved tab's recording. Sidecar comparisons check content rather than lengths. **Every open adopts what the document carries**: a `.mobix` bundles its recordings as
`assets/aud_*` entries and they are copied out under the name the strokes call them by, a `.xopp`'s
sidecars are pulled out of the document's folder, and a save writes them back — bundled into the archive
(`DocumentEncoder`'s `audioFiles` seam) or pushed beside the `.xopp`. That adoption is what makes editing
on the PC safe: a `.mobix` rewrite names `assets/` entries, so without a local copy the entry is dropped
and the document loses its audio. A recording a document names and this machine does not have is reported
once, in one sentence, naming the files.

*Recording.* The header's pill records through `javax.sound.sampled` into the WAV the `.xopp` convention
wants (44.1 kHz, mono, 16-bit signed little-endian), pausing by **muting** the open line so `elapsedMs` —
the offset a stroke is stamped with — stays the writer's own timeline. A line that cannot open answers one
sentence and leaves no file behind.

*The pill.* The audio controls adapt to the active mode on both shells (`AudioMiniCapsule` on Android,
`HeaderAudioPill` left of Save on Desktop): **Idle** offers `[Mic]` and `[Play]` (with no disabled
pause button); **Recording** switches to `[Stop]` and `[Pause / Resume recording]` (plus the take's
`mm:ss` and level bar on Desktop), while Play also **picks the audio tap** since the tool strip carries
no slot for it. **Playback** — `[Play / Pause]`, `[Close]`, the scrubber and the speed — is the
transport, which [audio-replay.md](audio-replay.md) states. The status bar carries the take indicator (a
record dot, the clock and the level) and the one sentence a failure has to say.

*One document's audio, not the window's.* A machine has one microphone and one output, but a take belongs
to the **tab it was started in** — `ownsRecording` in `mobix-core/audio/` is that rule, asked by both
shells at the one place a stroke is committed. Its `fn`/`ts` land only on its own tab's ink; it is paused
and stopped only from that tab, whose capsule shows the red stop while every other tab shows a disabled
microphone naming the recording tab (`DesktopTabAudio.takeElsewhere`, `AudioUiState.recordingElsewhere`);
and closing that tab finishes the take.

*The devices.* **Settings → Audio** picks the microphone and the output by the platform's own names, with
**System default** first; the choice is stored as `audio.inputDevice` / `audio.outputDevice` and reaches
the engines through one route object, so a take or a clip opens the picked device without either engine
reading the settings ([desktop-settings.md](desktop-settings.md) owns the page). A device that has gone is
dropped to the default with the row saying so, and the open call falls back as well — a headset unplugged
mid-session costs a default take, not a failure.

*Sidecars.* A `.xopp` never carries its audio, and SAF grants access to the single document the user picked
— not to its folder — so we can't write a sibling from a `CreateDocument` URI alone. Instead recordings
are captured into an app-private directory (always available, no permission needed), and the user
nominates an **audio folder** once from the Audio pop-up; that persisted `OpenDocumentTree` grant is the
sidecars' home on disk. Opening a document pulls the files it references in; saving (and stopping a
recording) pushes them back out. Without a nominated folder audio still records and plays for the session
— only the hand-off to and from the desktop is missing, and the app says so. The `.xopp` audio-folder
prompt appears only on manual saves when unexported local recordings exist, once per recording set
(`AudioFolderPromptGate`). `fn` is reduced to a bare file
name before use, so a hand-edited path in a document can't escape that folder.

## Leaving the app

- **To `.xopp`**: the stroke-level `<stroke fn="..." ts="...">` pair is written exactly as the stroke
  carries it, so `fn` names the file really beside the document, and the sidecar is pushed out to the
  nominated audio directory on save. There is **no transcode**, so a recording captured for a `.mobix` and
  exported inside a `.xopp` travels as the Ogg/Opus file it is, and the editor **reports** the gap instead
  of naming a `.wav` that does not exist: "N recording(s) here are compressed — desktop Xournal++ plays WAV
  only". A `.xopp` document records WAV from the start, so a `.xopp` authored here never hits it.
- **To PDF**: audio does not travel. Neither shell writes PDF annotation dictionaries — the page is its ink
  and nothing else ([pdf.md](pdf.md)) — so a recording lives in the `.mobix` or `.xopp` beside the
  document, never in the exported PDF.
