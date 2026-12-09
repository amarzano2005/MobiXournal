# The window's action controls and row shapes

> Read when you add or change a control, a row or a group in the desktop window.
> For the task: [Where a setting lives](guide-settings-and-shortcuts.md).

_One spoke of the architecture docs; the index is [architecture.md](architecture.md)._

- **No literal corner radii outside `DesktopTheme.kt` (and parametric `GlassEdge.kt`).** Every desktop control, row, preview box, and surface reads `DesktopTheme.controlShape` (`4 dp`), `DesktopTheme.surfaceShape` (`8 dp`), or `PropertyControlShape` (`4 dp`).
  `capsuleShape` (`16 dp`) and `railSlotShape` (`10 dp`) are forbidden in desktop dialogs, menus, and Settings; `DesktopShapeContractTest` enforces this with a shrinking legacy allowlist.
- **Boolean and choice controls follow interaction semantics:**
  - **Deferred-commit forms & modals (`DesktopDialogFrame`):** boolean options use **`DesktopCheckboxRow`** (a square `4 dp` checkbox) and mutually exclusive options **`DesktopRadioRow`** (never `SettingsSwitch` or ad-hoc `capsuleShape` circles); both live in `tools/DesktopButtons.kt`.
  - **Immediate-effect preferences (Settings & live Inspector):** boolean toggles use `SettingsSwitch` / `SwitchRow`, and groups stay flat with hairlines (no `12 dp` mobile cards or `56 dp` oversized buttons).
- **One group heading, and no group folds.** A group's name is `tools/GroupHeading.kt`: the **accent** at 14 sp Medium, introduced by a 3 dp accent bar as tall as the title's capitals, with an optional summary line in the secondary ink.
  Settings, the inspector lane, the Pages menu, the Layers panel, the page sidebar, a dialog's group and the entry screen all read it, and each surface supplies only its own padding and line height.
  The heading is a **sign, not a control**: there is no chevron, no collapsed state and no hidden field, because the lane's fold was the window's only one and promised a behaviour the other headings did not have.
  `DesktopTextFeedbackContractTest` holds every surface to this.
  **One rhythm and one ladder reach every surface, dialogs included.** A dialog's second line is the 12 sp label one `LANE_LABEL_GAP` under its 20 sp title, and its body starts one group-gap down; the Settings page's groups take the lane's own measures (16 dp between groups, 8 over a name, 8 under it) and its name's bar starts on the edge its rows start on.
  **One rule, above the group.** A group carries its own hairline above it (`SectionCard`, `SettingsGroup`) and nothing inside it, so a boundary between two groups reads the same in the lane and on the Settings page; only the first group of a body has none, because the panel's header already closed with a line.
  The flag belongs to the group that **actually** opens the body: a panel whose first group is conditional — a conic without a frame draws no Geometry — hands it to whichever group stands first, or a rule lands in the middle of the panel and two groups lose theirs.
  **A command inside a group is a filled button.** The lane's in-group commands — add a row, clear a fill, make a circle — wear the Secondary face with all five states, because a word sitting among values taught nothing about being pressable until it was clicked.
  The only Primary box is the footer's answer that closes something (Cancel, Place, Done, Close).
  The group that read as a dialog held three **choices** wearing a button's clothes — "Rotate 90°", "Straighten", "Label: Above" — and a choice is the select now, which is what leaves the commands' fill standing alone as an action.
  A four-way answer is the window's select, never a row of chips and never a button that cycles.
  **A header's ink is balanced, not just its box.** A 20 sp line carries more space over its capitals than a 12 sp line carries under its baseline, so a block centred by measurement still looks high; the lane's title rides 2 dp up, which turns 12 dp of air over it and 8 under it into 10 and 10.
  **A panel's header closes with its own line.** The lane's header is its 56 dp band plus a hairline at its foot, so the title and its summary have 2 dp more air above and below them than the 52 dp band gave, and the first group's name stands one heading-gap under that line with no rule of its own — a group gap there would put 32 dp between the line and the name.
  The first group's rule used to be the only line under the title, so the band a reader saw ran to it and the title hung high in the space — 11 dp over, 28 under.
  **The lane's distances are tokens too**, in `tools/InspectorControls.kt`: 16 dp between two groups, 8 dp between a group's rule and its name, 8 dp under the name, 12 dp between two fields, 8 dp between a name and its control, 6 dp between a switch's word and its mark, 4 dp between a field's label and its control, and 2 dp inside a row over and under its words, so a group's rows are not bands that touch.
  A name sits closer to its own fields than to the group above it, and two fields of one group are further apart than a label and its control — the eye groups by distance before it reads a word.
  **The type ladder has three steps** and no more, and each step is at least a quarter larger than the one under it: a panel's title (`DesktopTheme.title`, 20 sp — the lane's header, a dialog's, the Settings page's, a section's), then the group heading at 14 sp, then the field — its label at `12 sp` in the muted ink and its value at `12 sp` in the ink.
  18 sp against 15 sp differed by three points and read as one level, which is why a panel title needed the step.
- **Every row of a group has one shape: the name on the left and its control where the name ends.** The name takes its own width and the control starts `LANE_NAME_GAP` after it, so a row reads as one sentence — `Bold [ ]`, `family Sans ▾` — and a value that needs the width (a field, a select's capsule) still reaches the row's edge.
  A fixed name column is the wrong tool here: it set the gap by the longest name in the panel, so a short word left a switch looking like another row's control.
  **Two rows of single values share a line, and the group decides which.** A group's body is a flow (`SectionCard`) with at most two rows to a line, and what a row's answer is decides it: a mark, a select's capsule or a number at `LANE_NUMBER_FIELD_WIDTH` is measured at its own width, so two of them stand beside each other (`Critical points [ ] Derivative [ ]`, `x from [-10] x to [10]`), while free text, a multiline block, a colour strip and a command have no natural width and claim the line.
  No call site names a pair — the rule is the answer's kind, so a new row joins the flow without a decision, and the same rule packs a shape's side with its angle and leaves a table's two counts alone.
  The row folds back to a name over its control under 120 dp.
- **A name over its control is the shape of a phone form.** The lane wore it at the 380 dp column, where it cost a label line and a `LANE_LABEL_GAP` for every value: the circuit editor's five values stood 55 to 65 dp apart where a name beside its control needs 34.
  A choice is the window's select (`ChoiceField`, over `SettingsChoiceChip`) — the answer in hand on a capsule, the rest in its menu — because a row of text chips reads as four commands standing among values.
  Swatches are `COLOUR_SWATCH_SIZE` squares, a colour field is still a named row (`colour`), and a reported value is a field with no box in the same row shape as an editable one.
- **A row folds back to the stacked shape under `LANE_ROW_MIN_WIDTH`** (280 dp of the row, so a lane dragged under about 345 dp), because a name and a field cannot share a 320 dp lane.
  Two related numbers are two rows, not one row of two labelled boxes: at 212 dp of control width neither box would hold its number.
- **Consistent dialog action model:** a `DesktopDialogFrame` with selectable options pairs selection with an explicit primary commit button in the footer (or uses explicit `DesktopButton` commands), never click-to-execute rows beside a `Cancel`-only footer.
