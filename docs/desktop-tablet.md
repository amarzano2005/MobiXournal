# The desktop tablet: Wintab packets, Windows Ink, and the dial

> Read when you change how the desktop window reads the pen or the dial: the two Windows streams, the packet path that draws a stroke, the ink-latency probe, or the radial controller's COM handler.
> For the task: [What works, and what is not there](guide-limitations.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md). The window that uses these readers is [desktop-workstation.md](desktop-workstation.md)._

## The tablet on Windows: Wintab, Windows Ink, and the dial

Five focused units sit beside Compose — `desktop/ink/Win32Subclass.kt` (composable `comctl32` window
subclass and HWND-thread messaging), `desktop/ink/WintabNative.kt` + `desktop/ink/TabletWintab.kt`
(the driver's packet stream), `desktop/ink/TabletLifecycle.kt` (pure hot-plug, focus and proximity state
machine), `desktop/ink/TabletInk.kt` (Windows Ink `WM_POINTER` stream and contact reader),
`desktop/ink/TabletWheel.kt` (Raw Input wheel attribution) and `desktop/ink/TabletDial.kt` (radial
controller, if bound) — coordinated by `DesktopTablet` from `DesktopApp`. The active stream **draws**
the stroke (`PenPacketStroke`) while the mouse keeps Compose's pointer events. `DesktopTablet` tries
**Wintab first** and reports `pen: Wintab` when open; in `Automatic` mode it promotes to `pen: Windows Ink`
only after real `PT_PEN` messages arrive, and otherwise reports `pen: mouse`. Users can also trigger a
manual reconnect from **Tools → Reconnect tablet** or **Settings → Input → Pen input** (which shows the
active device, pressure range, and packet rate).

**What was measured, not assumed** (`--probe-tablet`, `Main.kt`, writing `tablet-probe.csv`; every button
edge is one row, `buttons=0x… tip=… barrel=…`, because a 400 Hz stream read line by line buries the press
it is looking for):

- The pen reaches Compose as a **mouse** — `type=Mouse`, `pressure=1.0000`, no tilt — so no amount of
  Compose code can recover the pressure. AWT's pointer model has no pen in it.
- **Wintab is the stream this machine actually has, at 400 packets a second.** `wintab32.dll` in
  `System32` declares `x` 0…50800, `y` 0…31750, **pressure 0…16383** (14 bits) and orientation 0…3600
  tenths of a degree, opened with `CXO_MESSAGES`, mask `0x15C2` (correct `wintab.h` indices: `DVC_X = 12`,
  `DVC_NPRESSURE = 15`). That is also why Xournal++ reads this pen directly.
- **Windows Ink (`WM_POINTER`) is a first-class `PenPacketSource`.** `TabletInk` installs its hook via
  `Win32WindowHook` (`comctl32!SetWindowSubclass`, bootstrapped onto the HWND-owning thread
  `AWT-Windows` via a one-shot thread-local `WH_GETMESSAGE` hook when called cross-thread, with
  `SetWindowLongPtrW(GWLP_WNDPROC)` fallback and auto-unhook on `WM_NCDESTROY`) so it composes cleanly
  alongside JBR `CustomTitleBar`, AWT and IME.
  It handles `WM_POINTERENTER`, `WM_POINTERDOWN`, `WM_POINTERUPDATE`, `WM_POINTERUP`, `WM_POINTERLEAVE`
  and `WM_POINTERCAPTURECHANGED`, draining `GetPointerPenInfoHistory` in chronological order (Win32
  returns newest-first), converting to client pixels with `ScreenToClient`, and emitting `PenPacket`
  samples whenever Wintab is inactive (`emitPackets = (wintab == null)`). `POINTER_FLAG_INRANGE`,
  `POINTER_FLAG_INCONTACT`, `PEN_FLAG_BARREL`, and `PEN_FLAG_ERASER`/`PEN_FLAG_INVERTED` are mapped
  directly; a sample stays "fresh" for 120 ms on `System.nanoTime`.
- **No `WM_POINTER` arrived on the test machine** (driver emits mouse moves only), so `TabletInk` installs
  and watches without claiming `pen: Windows Ink` until a real `PT_PEN` event arrives.
- **The queue is read, not the message.** `WT_PACKET` arrives ~400 times/s without a usable serial in its
  arguments, so `TabletWintab.open()` explicitly sets `moveMask = pktData`, `btnDnMask`/`btnUpMask = -1`,
  and raises the driver queue (`WTQueueSizeSet` trying 128 → 64 → 32), while `TabletWintab.drain()` reads
  via `WTPacketsGet` after verifying `lParam` matches the context handle (and self-healing a stale
  `windowFocused = false` when `GetForegroundWindow()` agrees). Queue overflows (`TPS_QUEUE_ERR`) are
  logged to `tablet-events.log`. Two probe strokes decoded 328 samples with `raw` pressure **106–15 156** of 16 383.
- **Single-threaded HWND ownership and hot-plug.** Every native Wintab call (`WTOpenA`, `WTClose`,
  `WTEnable`, `WTOverlap`, `WTPacketsGet`, `WTGetA`, `WTSetA`) and lifecycle timer runs exclusively on
  `AWT-Windows` via `PostMessageW` (`WM_APP_*`) and Win32 `SetTimer`/`KillTimer` — never on Swing's
  `Timer`/EDT. Compose snapshot fields (`DesktopTablet.ink`/`wintab`/`wheel`/`source`/`status`) update
  strictly through `EventQueue.invokeLater`, guarded by a generation counter so a rebuild reaches
  `PageCanvas` cleanly and commits any in-flight stroke (`PenPacketStroke.finish`).
  `TabletLifecycle` handles driver notifications deterministically:
  - `WT_INFOCHANGE` (0x7FF6): 250 ms debounced probe and reopen even if a previous handle existed with
    provisional parameters (e.g. `16383 -> 8191`, `400 -> 266 Hz`).
  - `WT_CTXCLOSE` (0x7FF2): guarded against our own `WTClose` and mismatched handles; external closes
    trigger immediate synthetic lift, close, fallback, and recovery schedule.
  - `WT_CTXOVERLAP` (0x7FF4): restores top overlap (`WTEnable` + `WTOverlap`) while foregrounded.
  - `WT_PROXIMITY` (0x7FF5): filtered to the active context handle; exit emits immediate synthetic
    lift/hover-leave instead of waiting for `STALE_MS` (and executes any deferred signature reopen),
    entry probes the full `WintabDeviceSignature` — reopening the context when it drifts (e.g. a slow
    `266 Hz / 0..8191 -> 400 Hz / 0..16383` handshake), or refreshing `DVC_NPRESSURE` mid-stroke.
  - Bounded post-open signature settle (`TIMER_SIGNATURE_SETTLE`): verifies `WintabDeviceSignature`
    at `1.0 s`, `2.5 s`, and `5.0 s` after opening (then stops with zero idle timer) so drivers that
    finish initializing after `WTOpenA` without sending `WT_INFOCHANGE` automatically reopen to the
    full rate and pressure range. Mid-stroke drift defers the reopen until lift; an anti-loop cap
    (`MAX_AUTO_SIGNATURE_REOPENS = 3`) prevents thrashing and resets on `WM_DEVICECHANGE`,
    `WT_INFOCHANGE`, `WT_CTXCLOSE`, or manual reconnect.
  - `WM_ACTIVATE` / focus: ignores deactivation to same-process popups/dropdowns (`PointerOwnership`
    handles barrier blocking); otherwise `WTEnable` + `WTOverlap` on gain (and signature-drift
    reopen if an open context drifted), synthetic lift + disable on loss; no Alt-Tab retry storm when
    no tablet is connected.
  - `WM_DEVICECHANGE`: compares a lightweight `WintabDeviceSignature` (`deviceCount`, `deviceIndex`,
    `deviceName`, `pressureMax`, `pktRate`, `sysOrgY`, `sysExtY`) so unrelated USB/Bluetooth
    `DBT_DEVNODES_CHANGED` broadcasts never tear down a healthy context.
  - `WM_SIZE` / `WM_DISPLAYCHANGE` / `WM_DPICHANGED`: refreshes `ScreenYMapping` and window-space `lcOut`
    via `WTSetA`, skipping minimized windows (`IsIconic`) so `[-25600, -25600]` is never sampled.
- **One window procedure, shared across readers.** `TabletInk`'s hook dispatches `WT_*` lifecycle messages
  and `WM_DEVICECHANGE` to `DesktopTablet`, `WM_INPUT` to `TabletWheel`, and forwards everything else
  untouched through `DefSubclassProc` / `CallWindowProcW`. `WintabButtons` reads `pkButtons`' low word
  (tip = bit 0, barrel = any other bit; high change-mask word ignored). Both `TabletWintab` and
  `TabletInk` implement `PenContactStream` and `PenPacketSource`.
- **Both ends of the stroke are the packets', not the mouse emulation's.** `PenPacketStroke` takes
  tip-down, moves and lift straight from the packet stream, standing Compose's pointer aside
  (`penActive`) and keeping **separate drafts** so a cancelled mouse gesture never wipes packet ink. A
  resting pen sends no packets, so `STALE_MS` (2 s) finishes silent strokes cleanly. `PointerOwnership`
  and `pointerBarrier` keep dialogs, popups and compact bars from inking or panning the sheet underneath,
  and a `CONTACT_IGNORED_GAP_NANOS` (150 ms) gap outside any barrier clears a latched `contactIgnored`
  flag if a lift packet was dropped. `DragView` uses a conflated wakeup channel so idle canvases never
  spin at display refresh rate (`PenPacketStrokeTest`, `PenPacketSceneTest`, `PenOverlayIsolationTest`).
- **One publish per frame, and the latency measured** (`--probe-ink`, `InkProbe.kt`, writing
  `ink-probe.csv`). `PenPacketStroke` buffers packets in a lock-free `ConcurrentLinkedQueue` and flushes
  once per wakeup; `packet()` never takes a lock or writes Compose snapshot state
  (`PenPacketStrokeConcurrencyTest`). A conflated channel wakes the ticker only when packets arrive (0
  paints/s when idle), flushes immediately on wakeup for 1-frame ink/pan latency, and then waits on
  `withFrameNanos { }` to pace continuous 400 Hz bursts cleanly to one flush per display frame. A silent
  200 ms `delay` loop handles dwell and `STALE_MS` without requesting frames.

  The **watchdog** (`MobiXournal.exe --diagnose`) writes `mobix-diagnose.log` with `paints/s`, worst
  interval, rebuild count and thread names; an idle sheet reports `paints/s=0`.

  On a blank A4 sheet vs `udiff.xopp`, recording the sheet into a Skia `Picture` (`PagePicture.kt`)
  avoided per-frame Kotlin rebuilds (replacing an earlier CPU bitmap cache that stalled on commit):

  | sheet painting | paint per frame (mean / worst) |
  |---|---|
  | direct, every frame | **3,8 ms / 8,8–10,2 ms** |
  | recorded picture, replayed | **0,1–0,3 ms / 1,0 ms** |

  `PagePictureTest` checks replay pixel identity and that live strokes do not re-record the base.
  Graph sheet ruling stops at `sheet.width` (`DesktopPaperRulingTest`).

  With the batch applied immediately on wakeup (before `withFrameNanos { }`, avoiding the extra frame
  wait), packet → painted latency on a 120 Hz display (3440 × 1440, `--probe-ink`, 400 Hz synthetic)
  dropped from 12.45 ms median / 16.82 ms p95 to:

  | page | packet → painted (median / p95 / max) |
  |---|---|
  | blank A4 | **1.48 ms / 5.22 ms / 7.82 ms** |
  | `udiff.xopp`, dense first page | **1.96 ms / 5.10 ms / 7.48 ms** |

  Scrolling and zooming apply the viewport as a canvas transform over the document-scale `Picture`
  (`--probe-scroll`, `PagePictureTest`):

  | scrolling / zooming `udiff.xopp` | paint per frame (mean / worst) |
  |---|---|
  | recorded per viewport | **3.6–4.3 ms / 6.8–22.2 ms** |
  | recorded once, replayed | **0.0–0.2 ms / 0.2 ms** |

  A lift appends to a **tail** picture rather than re-recording the whole sheet, and sidebar thumbnails
  repaint only after 600 ms quiet (`DesktopShellState.thumbnailRevision`, `DesktopShellTest`).
- **The pen gets a pen's pointer, and the arrow always stays.** `DesktopCursor.kt` paints a tool-width
  ring at the pointer (`PointerIcon.Default` stays visible on every tool) and a dual-contrast hollow circle
  at the exact erase diameter for erasers (solid for partial, dashed for whole-stroke).
  `PenPacketStroke.publishHover` drives the ring from driver readings (one update per frame); proximity
  exit clears it, and mouse moves resume once readings go quiet (`HOVER_STALE_NANOS`).
- **The dial is a wheel, not a pointer.** Turning it sends `WM_MOUSEWHEEL` (or `WM_MOUSEHWHEEL` on some
  rings). `TabletWheel` registers foreground-only raw mouse input (`dwFlags = 0`, zero background CPU
  overhead on high-polling mice) and decodes `WM_INPUT` via `GetRawInputData(hRawInput, RID_INPUT, ...)`
  into a reusable buffer (never dereferencing `HRAWINPUT` as a pointer). It preserves fractional
  high-resolution deltas (`data / 120f`), caches `hDevice -> path` from `GetRawInputDeviceInfoW`
  (cleared on `WM_DEVICECHANGE`), and matches vendor HID hints across Huion, Gaomon, Wacom, XP-Pen,
  Ugee, Veikk, Xencelabs, Artisul, Parblo, Bosto and Simbans (`isTabletDevice`). `WheelEventCorrelator`
  pairs each `WM_INPUT` stamp with Compose's `PointerEventType.Scroll` in FIFO order so interleaved
  dial/mouse turns and heavy-frame stalls never misattribute a notch (`WheelEventCorrelatorTest`,
  `TabletWheelRawInputTest`, `DialWheelSceneTest`).

`TabletDial` binds Windows' `RadialController` over COM vtables (`windows.ui.input.h` /
`RadialControllerInterop.h`, `IUnknown` + `Invoke` at slot 3, free-threaded marshaler) on a dedicated
STA thread (`DialStaLoop`). `TabletDialConfig.kt` clears built-in tools, populates a 6-tool native
radial menu (**Zoom**, **Pen size**, **Scroll**, **Undo / Redo**, **Tools**, **Pages**), wires
`Invoked`, `ControlAcquired` and `ControlLost` (delegate IIDs verified against `Windows.UI.winmd`),
switches rotation resolution and automatic haptic feedback per mode (`1°` continuous for Zoom/Scroll,
detented clicks for stepped modes), and participates in both `Tools → Reconnect tablet` and automatic
reconnects via non-blocking `resyncToolAsync()` (restoring resolution and haptics after replug). `Default mode` is
applied on initial `ControlAcquired`/focus at launch (and live for Raw Input wheels) without
overriding an active Windows radial-menu selection during a session.

Both channels route through the unified JVM-testable `DialActionEngine` (`DialModel.kt`,
`DesktopDial.kt`): continuous analog zoom anchored to the cursor or page centre, scroll, pen width,
rate-limited Undo/Redo, page navigation, tool cycling, rotation inversion, sensitivity multiplier, and
4 configurable centre-button actions (default **Fit page**). Users configure everything under
**Settings → Input → Wheel & Dial** (`DesktopDialStore.kt`, `DialSettingsPage.kt`) with an honest
live status readout (`Radial Controller` / `Raw Input` vs `ready — turn dial to detect`), and a
click-through Classic GTK3 `DialHudOverlay` flashes briefly while turning or switching modes (`0 paints/s`
when idle). Tests: `DialStaLoopTest`, `DialActionEngineTest`, `DesktopDialSettingsTest`,
`WheelEventCorrelatorTest`, `TabletDialAbiTest`, `TabletDialTest`, `TabletLifecycleTest`,
`TabletInkPacketTest`, `TabletWintabTest`, `TabletReaderStateTest`.

The active area, the hand's pan and the measurement against Xournal++ are [desktop-pen-feel.md](desktop-pen-feel.md)'s.
