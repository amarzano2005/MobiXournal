package com.mobixournal.render

/**
 * Insert [data] centred on [pageIndex] (default: the visible page), then hand the canvas to Select
 * and leave the new image selected. The host installs the Select hand-off through
 * [setOnImageInserted], so the tool switch runs before the selection is made and the handles are
 * live at once for moving and resizing. Read-only documents still refuse the edit.
 */
fun DrawingSurfaceView.insertImageCentered(data: ByteArray, pageIndex: Int? = null) {
    if (!EditAdmission.allowsElementEdit(isReadOnly)) {
        notifyReadOnlyBlocked()
        return
    }
    val target = pageIndex?.takeIf { it in doc.pages.indices } ?: visiblePageIndex()
    if (pageAt(target) == null) return
    textEdits.insertImageCentered(target, data)
    textEdits.onImageInserted?.invoke(target)
    selectInsertedElement(target)
    render()
}

/** Install the host's hand-off to Select that runs before a centred image is selected. */
internal fun DrawingSurfaceView.setOnImageInserted(handler: (Int) -> Unit) {
    textEdits.onImageInserted = handler
}
