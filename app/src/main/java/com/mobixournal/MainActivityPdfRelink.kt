package com.mobixournal

import com.mobixournal.format.SaveFormat
import com.mobixournal.render.PdfOutlineCache
import com.mobixournal.render.PdfPageCache
import com.mobixournal.render.PdfTextIndexCache
import com.mobixournal.ui.PdfImportPrompt

/**
 * Re-link a picked PDF onto an open document whose PDF background was missing, keeping every
 * existing page, layer, and annotation intact instead of appending duplicate pages.
 */
internal fun MainActivity.confirmPdfRelink(prompt: PdfImportPrompt) {
    val source = prompt.file
    val p = pane
    val tabId = p.tabs.active?.id
    inBackground("Re-linking ${prompt.name}…", {
        val copy = io.adoptPdf(source)
        PdfTextIndexCache.forget(copy)
        PdfOutlineCache.forget(copy)
        copy
    }) { result ->
        source.delete()
        result.onSuccess { copy ->
            val owner = ownerPaneForTab(tabId) ?: return@onSuccess
            if (tabId != null) {
                val targetTab = owner.tabs.tabs.firstOrNull { it.id == tabId } ?: return@onSuccess
                val targetFormat = resolvePdfImportTargetFormat(targetTab.format, prompt.embedPdf)
                owner.tabs.updateMatching({ it.id == tabId }) {
                    it.copy(embedPdf = prompt.embedPdf, format = targetFormat)
                }
                val index = owner.tabs.tabs.indexOfFirst { it.id == tabId }
                if (index < 0) return@onSuccess
                if (owner.tabs.active?.id != tabId) selectTab(index, owner)
                owner.surface?.embedPdf = prompt.embedPdf
                owner.saveFormat = targetFormat
            }
            val view = owner.surface ?: return@onSuccess
            view.setPdfSource(PdfPageCache.shared(copy))
            view.clearPdfAnalysis()
            view.relinkPdfReference(prompt.reference)
            analyzePdfInBackground(copy, view)
            toast("PDF background re-linked")
        }.onFailure { failure ->
            toast("Could not re-link PDF: ${failure.message ?: "the file could not be read"}. Nothing was changed — try again.")
        }
    }
}
