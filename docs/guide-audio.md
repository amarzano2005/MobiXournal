# Recording audio while you write

> Read when you want to record voice notes linked to your handwriting and play them back later.

_A guide page for Android and Windows: recording voice notes and playing them back from strokes. The internal map is [architecture.md](architecture.md)._

This page is true for Android **2.6.0** and desktop **1.6.0**.

## Record a voice note

1. Tap the **Audio** control in the toolbar/header to start recording (grant microphone permission the first time).
2. Write normally on the page — every stroke is timestamped to the exact moment in the recording.
3. Use **Pause** / **Resume** if you need a break, or **Stop** to finish and save the clip.

- In a `.mobix` notebook, audio is stored inside the file as compact Ogg Opus (~15 MB/hour, falling back to WAV if Opus encoding is unavailable).
- In a `.xopp` notebook, audio is saved as a WAV sidecar file next to the document.

## Play back from your handwriting

1. Tap the **Audio** tool/mode (**Play object**) and tap any recorded stroke to play its recording.
   [audio-replay.md](audio-replay.md) owns what the tap picks and what it starts, and what a tap on a
   blank spot answers.
2. While playing, future ink is dimmed and the active stroke grows in sync with the audio. Use the
   scrubber to seek anywhere in the clip.

> **Tip:** With finger drawing turned off, you can scroll and pan the page with your finger while listening.

## Export and Xournal++ compatibility

- **PDF export:** audio is not included in exported PDFs (only ink and pages are exported).
- **`.xopp` export:** `.xopp` keeps audio references as external files beside the document. Desktop Xournal++ plays WAV files only; if your `.mobix` used Opus, the app warns you on export.

## How it works

- [audio.md](audio.md) — audio capture, stroke timestamps, and where a recording goes when the file leaves.
- [audio-replay.md](audio-replay.md) — the playhead, the audio tap, seeking, and the karaoke that follows the ink.
