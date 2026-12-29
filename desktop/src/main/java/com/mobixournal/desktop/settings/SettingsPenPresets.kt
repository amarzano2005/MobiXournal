package com.mobixournal.desktop.settings
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.ink.DesktopPenPreset
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.ink.of

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * **Stylus → Pressure: the preset carousel** — the named pairs of the pen's two numbers, as one strip of
 * chips the reader scrolls through.
 *
 * A preset is a *name* for the floor and the multiplier and nothing else, so this strip is the page's
 * selection control, not a list of settings: one click on a chip applies that pair, and the two rows under
 * it then write the numbers **of the chip that is lit**. That is why the strip and those sliders share one
 * group — a reader should never have to work out which preset a slider edits.
 *
 * The strip's two marks are **on the thing they act on**: the red × sits beside the preset it removes, and
 * the `+` caps the last chip, where a new one will land. That replaced a *New preset* word and a *Delete
 * preset* row, both of which asked the reader to name a target in a list of six. The × is drawn only while
 * a second preset exists — the pen always draws with one, so the last chip has nothing to lose — and the
 * `+` is dimmed while a name is being written, because one name is written at a time.
 *
 * Picking a chip drops the draft: a name being typed belongs to the pair that was live when it was opened.
 * The chips are the window's own [SettingsPill] — 28 dp, the 4 dp corner, the accent's rim and wash while a
 * chip is the pair in hand — Tab reaches one and `Enter`/`Space` takes it; the two marks keep the tab
 * strip's glyph-button recipe
 * ([ChromeGlyph.ADD], [ChromeGlyph.CLOSE]) rather than the rows' five states, because they are chrome on a
 * control, not controls of their own.
 */
@Composable
internal fun StylusPresetCarousel(
    policy: DesktopSettingsState,
    /** The strip's horizontal inset: `ROW_INSET` on a page, `0.dp` in the Pen menu. */
    inset: Dp = ROW_INSET,
    /** Vertical breathing room around the preset block. */
    verticalPadding: Dp = DesktopSpacing.space3,
    /** Called after a chip is applied — the menu puts itself away, the page stays where it is. */
    onApplied: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = verticalPadding)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Presets",
                color = DesktopTheme.ink,
                style = DesktopTheme.body,
                modifier = Modifier.weight(1f),
            )
            com.mobixournal.desktop.tools.DesktopButton(
                label = "+ New",
                onClick = policy::beginPresetSave,
                variant = com.mobixournal.desktop.tools.DesktopButtonVariant.Secondary,
                enabled = policy.presetDraft == null,
                minHeight = PRESET_MARK_SIZE,
                style = DesktopTheme.label,
            )
        }
        Spacer(Modifier.height(DesktopSpacing.space2))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val live = policy.selectedPenPresetId
            val multiPreset = policy.penPresets.size > 1
            for (preset in policy.penPresets) {
                val selected = preset.id == live
                val deletable = multiPreset && preset.id != DesktopPenPreset.DEFAULT_ID
                val rim = if (selected) DesktopTheme.accent else DesktopTheme.borderStrong
                val fill = if (selected) DesktopTheme.accent.copy(alpha = 0.14f) else DesktopTheme.control
                Row(
                    modifier = Modifier
                        .height(PRESET_MARK_SIZE)
                        .border(1.dp, rim, DesktopTheme.controlShape)
                        .background(fill, DesktopTheme.controlShape),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsPill(text = preset.name, selected = selected) {
                        policy.applyPenPreset(preset.id)
                        policy.cancelPresetSave()
                        onApplied()
                    }
                    PresetRenameMark(
                        name = preset.name,
                        enabled = policy.presetDraft == null,
                        onRename = { policy.beginPresetRename(preset.id) },
                    )
                    if (deletable) {
                        PresetDeleteMark(name = preset.name) { policy.deletePreset(preset.id) }
                    }
                }
            }
        }
        if (policy.presetDraft != null) {
            PresetNameBlock(policy, inset = 0.dp)
        }
    }
}

/**
 * **The line a preset is named on**: the label and its note above, the field and its two words below.
 *
 * It is a block of its own rather than a [SettingsRow], because a row gives its control a *share* of the
 * line: the field plus *Save* and *Cancel* are wider than that share in a 320 dp menu — where this same
 * carousel is drawn — so the last word landed on top of the field. Full width, the field takes exactly
 * what the two words leave.
 */
@Composable
private fun PresetNameBlock(policy: DesktopSettingsState, inset: Dp) {
    Column(Modifier.fillMaxWidth().padding(start = inset, end = inset, top = DesktopSpacing.space2, bottom = DesktopSpacing.space1)) {
        Text("Preset name", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
        Spacer(Modifier.height(DesktopSpacing.space1))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PresetNameField(
                value = policy.presetDraft.orEmpty(),
                onValue = policy::typePresetName,
                onCommit = policy::commitPresetSave,
                modifier = Modifier.weight(1f),
                onCancel = policy::cancelPresetSave,
            )
            Spacer(Modifier.width(DesktopSpacing.space2))
            com.mobixournal.desktop.tools.DesktopButton(
                label = "Save",
                onClick = policy::commitPresetSave,
                variant = com.mobixournal.desktop.tools.DesktopButtonVariant.Primary,
                enabled = !policy.presetDraft.isNullOrBlank(),
                minHeight = PRESET_MARK_SIZE,
                style = DesktopTheme.label,
            )
            Spacer(Modifier.width(DesktopSpacing.space1))
            com.mobixournal.desktop.tools.DesktopButton(
                label = "Cancel",
                onClick = policy::cancelPresetSave,
                variant = com.mobixournal.desktop.tools.DesktopButtonVariant.Ghost,
                minHeight = PRESET_MARK_SIZE,
                style = DesktopTheme.label,
            )
        }
        Text(
            "Enter saves, Esc cancels.",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            modifier = Modifier.padding(top = DesktopSpacing.space1),
        )
    }
}

/** The strip's one mark measure: a chip, its rename pencil and its **×** are all 28 dp tall. */
private val PRESET_MARK_SIZE = 28.dp

/** Inline pencil icon beside the delete mark to rename a preset in place. */
@Composable
private fun PresetRenameMark(name: String, enabled: Boolean, onRename: () -> Unit) {
    com.mobixournal.desktop.tools.DesktopIconButton(
        description = "Rename $name",
        onClick = onRename,
        enabled = enabled,
        size = PRESET_MARK_SIZE,
        tooltip = "Rename $name",
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawDesktopChromeGlyph(
                DesktopChromeGlyph.EDIT,
                if (enabled) DesktopTheme.inkSecondary else DesktopTheme.inkSecondary.copy(alpha = 0.5f),
            )
        }
    }
}

/**
 * The **× beside one preset**: removes that pair while more than one preset exists.
 */
@Composable
private fun PresetDeleteMark(name: String, onDelete: () -> Unit) {
    com.mobixournal.desktop.tools.DesktopIconButton(
        description = "Delete $name",
        onClick = onDelete,
        size = PRESET_MARK_SIZE,
        tooltip = "Delete $name",
    ) {
        Canvas(Modifier.size(11.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.danger) }
    }
}
