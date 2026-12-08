package com.mobixournal.desktop.tools

import androidx.compose.runtime.Composable

/**
 * A command of the properties lane, in the window's four-command hierarchy: the lane's commit is Primary,
 * every other answer Secondary.
 *
 * The lane used to rewrite one label in place, prefixing a plus to a single caller's words, so a component
 * decided what its callers said. The plus belongs to the command that adds a row, which spells it at its
 * own call site, and this file states nothing but the variant.
 *
 * **[quiet] is the lane's own form.** A property group holds fields, and a filled box inside a group reads as
 * a dialog's answer standing among the values it edits — three of them in one group ("Rotate 90°",
 * "Straighten", "Label: Above") made the group look like a dialog. A quiet command is the same control with
 * the Ghost face: no fill and no border until the pointer or the keyboard arrives, so an in-group command
 * reads as a word and still has its five states. The boxed variants stay for answers that close something —
 * Cancel, Place, Done, Close — which live in the footer.
 */
@Composable
internal fun InspectorButton(
    label: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    quiet: Boolean = false,
) {
    DesktopButton(
        label = label,
        onClick = onClick,
        variant = when {
            quiet -> DesktopButtonVariant.Ghost
            primary -> DesktopButtonVariant.Primary
            else -> DesktopButtonVariant.Secondary
        },
        enabled = enabled,
    )
}
