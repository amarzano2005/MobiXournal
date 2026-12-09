package com.mobixournal.desktop.tools

import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * The accent bar's width, its height and the air between it and the title.
 *
 * The bar is **as tall as the title's capitals**, not as tall as its line. A 13 sp line is 18 dp and its
 * cap band runs from about 4.4 to 13.7 dp, so a 14 dp bar from 3 dp down hung past the baseline and read
 * as a line that missed the word it introduces. Ten dp, centred on the line's own height, lands on that
 * band: the bar is the word's height and answers to it.
 */
private val GROUP_BAR_WIDTH = 3.dp
private val GROUP_BAR_HEIGHT = 10.dp
private val GROUP_BAR_GAP = 8.dp

/**
 * **A group's heading — the window's one recipe**, used by the Settings page, the inspector lane, the
 * Pages menu, the dialogs that hold a group of answers, and the entry screen.
 *
 * It is the accent's word at the group role (`13 sp` Medium, one point over a field's label), introduced by a
 * 3 dp accent bar: the accent marks *this is a named group*, and it is the only place it does. The window had five recipes for this line — an accent
 * title with a bar in Settings, an ink title with a chevron in the inspector, a grey eyebrow in the Pages
 * menu, a grey label in the dialogs and a plain ink title on the entry screen — so the same kind of line
 * read as five different things. Each surface chose its own because each was built in its own week.
 *
 * **A group never folds.** The lane's chevron was the only fold in the window, and it promised a behaviour
 * the other four headings did not have; a reader who learns that one heading closes has to learn which
 * ones do not. Content is always shown, so a heading is a sign and not a control (`docs/interface-contract.md`).
 *
 * Geometry stays with the surface: a 236 dp popup and a 720 dp page cannot share a line height, so a caller
 * places and pads this row and the recipe is only its shape, colour and type.
 */
@Composable
internal fun GroupHeading(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    Column(modifier) {
        // The bar is centred against the **title's own line**, so it stays on the word when a summary line
        // follows: it used to be pinned 3 dp under the row's top, which put it past the baseline.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(GROUP_BAR_WIDTH)
                    .height(GROUP_BAR_HEIGHT)
                    .clip(DesktopTheme.controlShape)
                    .background(DesktopTheme.accent),
            )
            Spacer(Modifier.width(GROUP_BAR_GAP))
            // 13 sp: the group's name is the second step of the window's ladder, a quarter under the 20 sp
            // panel title and one point over the 12 sp field label. It was 15 sp, which sat two thirds of the
            // way up to the title and made a name read as another title. The recipe is unchanged — the accent
            // and the 3 dp bar are what mark a group; only the size takes its step.
            Text(title, color = DesktopTheme.accent, style = DesktopTheme.heading)
        }
        if (!summary.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                summary,
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                modifier = Modifier.padding(start = GROUP_BAR_WIDTH + GROUP_BAR_GAP),
            )
        }
    }
}
