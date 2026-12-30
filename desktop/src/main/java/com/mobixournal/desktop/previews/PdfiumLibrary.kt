package com.mobixournal.desktop.previews

import com.sun.jna.Library
import com.sun.jna.Pointer

/**
 * Minimal JNA binding to PDFium's C API (`fpdfview.h`) for page and tile rasterisation.
 *
 * PDFium is not thread-safe across arbitrary threads: every call through this interface is serialised
 * under [PdfiumRasterizer.lock].
 */
internal interface PdfiumLibrary : Library {

    fun FPDF_InitLibrary()

    fun FPDF_DestroyLibrary()

    fun FPDF_LoadMemDocument(dataBuf: Pointer, size: Int, password: String?): Pointer?

    fun FPDF_CloseDocument(document: Pointer)

    fun FPDF_GetPageCount(document: Pointer): Int

    fun FPDF_LoadPage(document: Pointer, pageIndex: Int): Pointer?

    fun FPDF_ClosePage(page: Pointer)

    fun FPDF_GetPageWidth(page: Pointer): Double

    fun FPDF_GetPageHeight(page: Pointer): Double

    fun FPDFBitmap_Create(width: Int, height: Int, alpha: Int): Pointer?

    fun FPDFBitmap_FillRect(bitmap: Pointer, left: Int, top: Int, width: Int, height: Int, color: Int): Int

    fun FPDFBitmap_GetBuffer(bitmap: Pointer): Pointer?

    fun FPDFBitmap_GetStride(bitmap: Pointer): Int

    fun FPDFBitmap_Destroy(bitmap: Pointer)

    fun FPDF_RenderPageBitmap(
        bitmap: Pointer,
        page: Pointer,
        startX: Int,
        startY: Int,
        sizeX: Int,
        sizeY: Int,
        rotate: Int,
        flags: Int,
    )

    companion object {
        /** Render page annotations alongside content (matches `FPDF_ANNOT` in `fpdfview.h`). */
        const val FPDF_ANNOT = 0x01
    }
}
