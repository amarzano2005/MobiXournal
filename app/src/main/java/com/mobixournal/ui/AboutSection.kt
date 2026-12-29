package com.mobixournal.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mobixournal.BuildConfig
import com.mobixournal.R
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ProjectLinks
import com.mobixournal.ui.theme.SmoothExpandVisibility
import com.mobixournal.update.AppUpdates
import com.mobixournal.update.UpdatePhase
import kotlinx.coroutines.delay

/** Where the About page sends people; the repository's address has one home, `ProjectLinks` (mobix-core). */
object AboutLinks {
    /** This app's own source repository (the owner's) — read from the shared home both shells use. */
    const val SOURCE = ProjectLinks.GITHUB
    /** The licence this app ships under — GPL-2.0-or-later, inherited from Xournal++. */
    const val LICENSE = "https://www.gnu.org/licenses/old-licenses/gpl-2.0.html"
    /** The desktop project this app is built for and based on. */
    const val XOURNALPP = "https://github.com/xournalpp/xournalpp"
    const val XOURNALPP_ICON = "https://github.com/xournalpp/xournalpp/blob/master/ui/pixmaps/com.github.xournalpp.xournalpp.png"
    const val CC_BY_SA_4 = "https://creativecommons.org/licenses/by-sa/4.0/"
    /** The Android `.xopp` editor this codebase continues. */
    const val NEXOPP = "https://github.com/bamonroe/NeXopp"
    /** Public privacy policy for the app and Play Store listing. */
    const val PRIVACY = "https://amarzano2005.github.io/MobiXournal/privacy.html"
}

/**
 * About: **one page, not two.** The build in hand, the two doors to the project, and the credits owed —
 * an identity card rather than a list of settings.
 *
 * The page is the whole area: there is no *About* row opening an *About* page, and no separate Feedback
 * entry to find, because the two questions a reader arrives with here — *which build is this* and *where
 * do I say something about it* — are asked at the same moment. Its shape is deliberately not the other
 * pages': a hero that names the app and the version and carries the update check beside a compact GitHub
 * door, a pair of action cards aimed at GitHub's issue forms with *Copy app details* in a card under them,
 * and one card holding the credits and the licence behind two disclosures.
 *
 * The doors go to the repository's **issue forms** (`ProjectLinks`, `.github/ISSUE_TEMPLATE`) rather than
 * to a blank issue box: the form asks for the build and the platform in fields, and the answer lands
 * where anyone meeting the same problem can search it. Nothing is sent from here — a card opens the
 * browser and the reader writes the report signed in as themselves.
 */
@Composable
fun AboutSection() {
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    val open: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            showToast("No browser app is available to open this link.")
        }
    }

    // The sentence under the number is the check's state and the button under it is the command: nothing on
    // the card is a hidden hit area, so reading the build never starts a network check. "Already the latest"
    // also raises a notification at the bottom, because an answer printed only inside the card is an answer
    // the reader may never see (`docs/updates.md`).
    var askedHere by remember { mutableStateOf(false) }
    LaunchedEffect(AppUpdates.phase) {
        if (askedHere && AppUpdates.phase == UpdatePhase.UP_TO_DATE) {
            showToast(latestSentence())
        }
        if (askedHere && AppUpdates.phase != UpdatePhase.CHECKING) askedHere = false
    }

    // The clipboard answer stays on the row for a moment: a toast over a settings page is easy to miss, and
    // the reader's next move is to paste these three lines somewhere.
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2500)
            copied = false
        }
    }

    BuildIdentity(
        version = "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
        status = AppUpdates.statusLine(),
        platform = platformLine(),
        checking = AppUpdates.phase == UpdatePhase.CHECKING,
        onCheck = {
            askedHere = true
            AppUpdates.offerOrCheck(context)
        },
        onOpenProject = { open(AboutLinks.SOURCE) },
    )

    Spacer(Modifier.height(SettingsGroupGap))
    SettingsGroupTitle("Feedback")
    ProjectDoors(open)
    // The facts a report asks for sit **under the doors they are pasted into**, in a card of their own so
    // the pill has the card's edge to sit against instead of floating a few dp wider than every other
    // pill on the page. The press itself is the whole answer — `Copied` for a moment, then back to the
    // command — so there is no toast over it saying the same thing twice.
    Spacer(Modifier.height(SettingsHeaderGap))
    SettingsActionBar(
        modifier = Modifier.padding(horizontal = SettingsRowInset),
        top = 0.dp,
        bottom = 0.dp,
    ) {
        OutlinedButton(
            onClick = { copied = copyAppDetails(context, showToast) },
            shape = SettingsActionShape,
        ) {
            Icon(ChromeGlyph.COPY.imageVector(), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (copied) "Copied" else "Copy app details")
        }
    }

    Spacer(Modifier.height(SettingsGroupGap))
    SettingsGroup("Credits & License") {
        // The credits and the licence are long, and neither is what a reader came for: a disclosure keeps
        // them one tap away instead of spending half the page on text that is read once.
        DisclosureRow("Credits", icon = Icons.Outlined.Group) {
            SettingsNote(
                "Continues NeXopp by Brian Monroe (bamonroe), licensed under GNU GPL v2 or later. " +
                    "Original portions copyright Brian Monroe.",
            )
            LinkRow("NeXopp on GitHub") { open(AboutLinks.NEXOPP) }
            SettingsNote(
                "Interoperable with Xournal++, which defines the .xopp format. " +
                    "Unofficial; not affiliated with or endorsed by Xournal++ authors.",
            )
            LinkRow("Xournal++ desktop app") { open(AboutLinks.XOURNALPP) }
            SettingsNote("Xournal++ format icon © 2020 Luya Tshimbalanga, licensed under CC BY-SA 4.0.")
            LinkRow("Original Xournal++ icon") { open(AboutLinks.XOURNALPP_ICON) }
            LinkRow("Read the CC BY-SA 4.0 license") { open(AboutLinks.CC_BY_SA_4) }
        }
        SettingsDivider()
        DisclosureRow("License", icon = Icons.Outlined.Gavel) {
            SettingsNote(
                "Free software licensed under GNU General Public License v2 or later. " +
                    "Provided without warranty.",
            )
            LinkRow("Read the GPL v2 License") { open(AboutLinks.LICENSE) }
            LinkRow("Read the Privacy Policy") { open(AboutLinks.PRIVACY) }
        }
    }
}

/** The sentence the bottom notification repeats when the check finds nothing newer. */
private fun latestSentence(): String =
    "MobiXournal ${BuildConfig.VERSION_NAME} is the latest version."

/** The device and release a report is asked about, on one line under the build number. */
private fun platformLine(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    return "$maker ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"
}

/** The three facts a report asks for, one per line — what *Copy app details* puts on the clipboard. */
private fun appDetails(): String = buildString {
    append("MobiXournal ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})\n")
    append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
    append("${Build.MANUFACTURER} ${Build.MODEL}")
}

/**
 * Hand [appDetails] to the clipboard and say whether it worked.
 *
 * A device without a clipboard service is told so rather than failing quietly: the row is a command, and a
 * command that does nothing when pressed reads as a broken page. A **successful** copy says nothing here —
 * the row turns to `Copied` itself, and a toast on top of that was the same answer twice, one of them
 * already on its way out.
 */
private fun copyAppDetails(context: Context, showToast: (String) -> Unit): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (clipboard == null) {
        showToast("This device has no clipboard to copy to.")
        return false
    }
    clipboard.setPrimaryClip(ClipData.newPlainText("MobiXournal app details", appDetails()))
    return true
}

/**
 * The two **doors**, side by side: the page's main business after the hero.
 *
 * Cards rather than rows because on this page the doors are the point, so they are the largest targets
 * after the hero; the shared [IntrinsicSize.Min] height keeps the pair reading as one choice instead of a
 * list whose second item is shorter than the first.
 */
@Composable
private fun ProjectDoors(open: (String) -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = SettingsRowInset)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DoorCard(
            icon = ChromeGlyph.DESCRIPTION.imageVector(),
            title = "Report a problem",
            note = "Report what you did, what happened, and your version details.",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { open(ProjectLinks.newIssue(ProjectLinks.BUG_TEMPLATE)) }
        DoorCard(
            icon = ChromeGlyph.ADD.imageVector(),
            title = "Suggest an idea",
            note = "Suggest a feature or improvement.",
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) { open(ProjectLinks.newIssue(ProjectLinks.FEATURE_TEMPLATE)) }
    }
}

/**
 * The page's **hero**: the app's own mark, its name, the build in hand, the machine it is on — and the
 * **Check for updates** button, in the same card as the number it asks about.
 *
 * The card used to be the command, with the build number as its hit area. That was invisible: a reader had
 * to guess the number was tappable, and a tap meant for reading started a network check. The sentence under
 * the version still reports the state ([com.mobixournal.update.AppUpdates.statusLine]), the button says what
 * the sentence is about, and while a check runs the button is disabled and reads *Checking…* rather than
 * looking pressable and doing nothing.
 */
@Composable
private fun BuildIdentity(
    version: String,
    status: String,
    platform: String,
    checking: Boolean,
    onCheck: () -> Unit,
    onOpenProject: () -> Unit,
) {
    val reach = LocalSettingsCardInset.current
    SettingsCard {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(vertical = settingsCellInset(reach))) {
            val inlineActions = maxWidth >= 520.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val brandMark = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
                        R.drawable.ic_brand_symbol_dark
                    } else {
                        R.drawable.ic_brand_symbol_light
                    }
                    Image(
                        painter = painterResource(brandMark),
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("MobiXournal", style = MaterialTheme.typography.titleMedium)
                            Text(
                                version,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val subtitle = if (status.isBlank()) platform else "${status.trimEnd('.')} · $platform"
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    if (inlineActions) {
                        Spacer(Modifier.width(16.dp))
                        BuildIdentityActions(
                            checking = checking,
                            onCheck = onCheck,
                            onOpenProject = onOpenProject,
                        )
                    }
                }
                if (!inlineActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (BuildConfig.ENABLE_IN_APP_UPDATER) {
                            Button(
                                onClick = onCheck,
                                enabled = !checking,
                                shape = SettingsActionShape,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            ) {
                                Text(if (checking) "Checking…" else "Check for updates")
                            }
                            GitHubIconButton(onOpenProject)
                        } else {
                            StarOnGitHubButton(
                                onClick = onOpenProject,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuildIdentityActions(
    checking: Boolean,
    onCheck: () -> Unit,
    onOpenProject: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (BuildConfig.ENABLE_IN_APP_UPDATER) {
            Button(
                onClick = onCheck,
                enabled = !checking,
                shape = SettingsActionShape,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            ) {
                Text(if (checking) "Checking…" else "Check for updates")
            }
            GitHubIconButton(onOpenProject)
        } else {
            StarOnGitHubButton(onClick = onOpenProject)
        }
    }
}

@Composable
private fun StarOnGitHubButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(
            onClick = onClick,
            shape = SettingsActionShape,
            modifier = Modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        ) {
            Icon(
                Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("Star on GitHub")
            Spacer(Modifier.width(12.dp))
            Icon(
                ChromeGlyph.GITHUB.imageVector(),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "Follow the project",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GitHubIconButton(onOpenProject: () -> Unit) {
    // The **compact door out**, beside the check its releases answer: one glyph, one tap to the
    // repository (its source, its downloads and its issue list), with the name in the icon's
    // own label so a screen reader still says what the button is.
    OutlinedButton(
        onClick = onOpenProject,
        shape = SettingsActionShape,
        modifier = Modifier.size(40.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        Icon(
            ChromeGlyph.GITHUB.imageVector(),
            contentDescription = "Open the project on GitHub",
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * One **door** on the page: a glyph, its name and one sentence saying where it goes.
 *
 * It wears the list's own grammar — [SectionGlyph]'s tinted disc with the glyph at 20 dp, and the chevron a
 * [SectionRow] ends with — so a card here reads as something that opens rather than a panel of text, and
 * the mark is the same size it is on every other settings page. The glyph and the chevron share a header
 * row above the words instead of standing beside them: two of these sit side by side in half the width of
 * a phone, and a disc in the text column would leave the title a few characters wide.
 *
 * A card rather than a row because the doors are this page's main business; the glyph is the shared
 * chrome catalogue's, so the picture is the same on the window's page. The **card itself** is the control
 * ([SettingsCard]'s `onClick`), not a row inside it: a reader aims at the whole shape, and the card is the
 * one node whose clip is its own corner — the two doors are stretched to a shared height, so a row inside
 * them could light the sides but never the bottom.
 */
@Composable
private fun DoorCard(
    icon: ImageVector,
    title: String,
    note: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val reach = LocalSettingsCardInset.current
    SettingsCard(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = settingsCellInset(reach)),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionGlyph(icon)
                Spacer(Modifier.weight(1f))
                Icon(
                    ChromeGlyph.CHEVRON_RIGHT.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/**
 * A row that **opens in place**: a name and a chevron that turns when the content under it is shown.
 *
 * The content is the caller's, drawn on the card's own column so notes and links keep the insets they wear
 * elsewhere; the row itself is full-bleed, like every other cell, so its press reaches the card's edge.
 */
@Composable
private fun DisclosureRow(
    title: String,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reach = LocalSettingsCardInset.current
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fullBleedRow(reach)
                .fillMaxWidth()
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable { expanded = !expanded }
                .padding(horizontal = reach, vertical = settingsCellInset(reach)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                ChromeGlyph.CHEVRON_RIGHT.imageVector(),
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(if (expanded) 90f else 0f),
            )
        }
        SmoothExpandVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/**
 * A tappable line, with [note] as its own subtitle: the shape the outward links wear, so one card's rows
 * read as one list.
 *
 * The note is inside the row rather than a [SettingsNote] after it: a separate block carries a cell's air
 * above and below, so the sentence that explains the row sat a group's gap away from it and read as
 * belonging to whatever came next.
 */
@Composable
internal fun LinkRow(label: String, note: String? = null, onClick: () -> Unit) {
    val reach = LocalSettingsCardInset.current
    Column(
        modifier = Modifier
            .fullBleedRow(reach)
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = reach, vertical = settingsCellInset(reach)),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
