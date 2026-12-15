package com.mobixournal.render

/** Shared admission rules for edits that do not arrive through the pointer gesture router. */
internal object EditAdmission {
    /** External drops edit the document, so a read-only document refuses them before reading bytes. */
    fun allowsDrop(isReadOnly: Boolean): Boolean = !isReadOnly

    /** Element commits (image placement, text edits) obey the same read-only barrier. */
    fun allowsElementEdit(isReadOnly: Boolean): Boolean = !isReadOnly

    /** Outcome of a dropped image whose bytes were read and normalised off the UI thread. */
    enum class ImageDropCompletion { INSERT, READ_ONLY, CANCELLED }

    /**
     * Decides what a background-read image drop may do when its normalised bytes come back:
     * cancel if the source tab is gone or changed, refuse if the target turned read-only, else insert.
     */
    fun finishImageDrop(
        sourceTabId: String?,
        currentTabId: String?,
        isReadOnly: Boolean,
    ): ImageDropCompletion = when {
        sourceTabId == null || currentTabId != sourceTabId -> ImageDropCompletion.CANCELLED
        isReadOnly -> ImageDropCompletion.READ_ONLY
        else -> ImageDropCompletion.INSERT
    }
}
