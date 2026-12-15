package com.mobixournal.render

/** Shared admission rules for edits that do not arrive through the pointer gesture router. */
internal object EditAdmission {
    /** External drops edit the document, so a read-only document refuses them before reading bytes. */
    fun allowsDrop(isReadOnly: Boolean): Boolean = !isReadOnly

    /** Element commits (image placement, text edits) obey the same read-only barrier. */
    fun allowsElementEdit(isReadOnly: Boolean): Boolean = !isReadOnly
}
