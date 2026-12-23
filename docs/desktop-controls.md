# The window's action controls and row shapes

> Read when you add or change a control, a row or a group in the desktop window.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

- **No literal corner radii outside `DesktopTheme.kt` (and parametric `GlassEdge.kt`).** Every desktop control, row, preview box, and surface reads `DesktopTheme.controlShape` (`4 dp`), `DesktopTheme.surfaceShape` (`8 dp`), or `PropertyControlShape` (`4 dp`).
  `capsuleShape` (`16 dp`) and `railSlotShape` (`10 dp`) are forbidden in desktop dialogs, menus, and Settings; `DesktopShapeContractTest` enforces this with a shrinking legacy allowlist.
- **Boolean and choice controls follow interaction semantics:**
  - **Deferred-commit forms & modals (`DesktopDialogFrame`):** boolean options use **`DesktopCheckboxRow`** (a square `4 dp` checkbox) and mutually exclusive options **`DesktopRadioRow`** (never `SettingsSwitch` or ad-hoc `capsuleShape` circles); both live in `tools/DesktopButtons.kt`.
  - **Immediate-effect preferences (Settings & live Inspector):** boolean toggles use `SettingsSwitch` / `SwitchRow` — both render a `16 dp` square checkbox (`PropertyCheckmark`) — and groups stay flat with hairlines (no `12 dp` mobile cards, mobile pill switches, or `56 dp` oversized buttons).
- **Six button variants & crisp motion:** `DesktopButtonVariant` defines `Primary`, `Secondary`, `Ghost`, `Destructive`, `DestructiveOutline` and `DestructiveFilled`. Docked bands snap without layout animations, native popups open immediately without `GlassPresence`, and in-shell transitions use `GlassMotion.kt` helpers backed by `DesignTokens` (`DesktopMotionContractGuardTest`).
- **One group heading, and no group folds.** A group's name is `tools/GroupHeading.kt`: neutral `DesktopTheme.ink` (or `inkSecondary` in the compact inspector lane) at `13 sp` Medium (`DesktopTheme.heading`), with an optional summary line in muted ink and an optional trailing action slot.
  Settings, the inspector lane, the Pages menu, the Layers panel, the page sidebar, dialogs and the entry screen all read it, keeping content visible without fold chevrons.
  `DesktopTextFeedbackContractTest` holds every surface to this.
  **Strict 4 dp spacing scale (`DesktopSpacing`) and neutral hierarchy.** Settings groups place a neutral heading above an `8 dp` `groupSurface` tonal container (`1 dp` hairline border + automatic `1 dp` dividers between consecutive visible rows). Inspector sections stay flat on the `296 dp` lane's band (`16 dp` uniform padding, full-bleed `1 dp` hairline between sections, `56 dp` header, `48 dp` sticky footer with top hairline).
  **The desktop type ladder uses four clean steps**: panel title (`18 sp` Medium, `16 sp` Medium for compact inspector headers), section/body (`13 sp` Medium/Regular), field/label/tabular numeric (`12 sp`, `tnum`), and eyebrow (`11 sp` Medium).
  **Paired inspector properties use a 2-column grid (`InspectorPair`) and integrated input affixes.** Numeric pairs (`From`/`To`, `S1…S4`/`∠1…∠4`, `Cols`/`Rows`, `Rx`/`Ry`) align in equal 50/50 columns with muted prefixes and unit suffixes inside `28 dp` `DesktopTextField`s (`TextAlign.End` tabular values), while boolean inspector flags (`SwitchRow`) render left-aligned `16 dp` square checkboxes in `2×2` rows.
  **Swatches and fills.** Colour rows use `22 dp` `4 dp`-corner squares with a double-separation selection ring; `Fill` places a diagonal-slash `None` swatch first. Plot previews wrap in an `8 dp` `settingsPanel` surface with `1 dp` hairline border.
- **Consistent dialog action model:** a `DesktopDialogFrame` with selectable options pairs selection with an explicit primary commit button in the footer (or uses explicit `DesktopButton` commands), never click-to-execute rows beside a `Cancel`-only footer.
