package com.mobixournal.desktop.shell
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettingsBackup

import java.io.File

/**
 * One row of a file dialog's **type box**: the label a person reads and the suffixes it accepts.
 *
 * The picker speaks this rather than a Swing filter because both the shell's dialog and Java's fallback
 * take a label plus a list of `*.ext` patterns — and because a **save** row has to map back to the
 * container the window writes (`DesktopNewDocumentFormat`, `docs/data-path.md`).
 */
internal data class PickerType(val label: String, val extensions: List<String>) {

    /** The suffix the dialog fills in when a name has none — the first, without its dot. */
    val defaultExtension: String get() = extensions.first().removePrefix(".")

    /** Whether [name] carries one of the suffixes this row accepts. */
    fun matches(name: String): Boolean = extensions.any { name.endsWith(it, ignoreCase = true) }
}

/** The `*.ext` pattern a shell dialog wants, from a stored `.ext`. */
internal fun filterOf(extension: String): String = "*." + extension.removePrefix(".")

/** What a save answered: the file the reader named and the **row** of the type box that decided it. */
internal data class SaveAnswer(val file: File, val typeIndex: Int)

/** The two containers the Save As box writes: native `.mobix` and plain `.xopp`. */
internal val DOCUMENT_SAVE_TYPES: List<PickerType> =
    DesktopNewDocumentFormat.NEW_DOCUMENT_OPTIONS.map { PickerType(it.label, listOf(it.extension)) }

/**
 * One row for every file *Open* accepts: both native containers, a portable copy (a `.mobix` container
 * under its export suffix) and a PDF (which opens as a new tab after asking which pages to bring).
 *
 * `java.awt.FileDialog` ignores its filter on Windows, so the window could only ever test the suffix
 * itself; the shell's box filters for real, and one row covering all four keeps `.xopp`, `.mobix`,
 * `.pmobix` and `.pdf` visible together. The suffix only decides what the box lists — the read dispatch
 * is on the archive's own `mimetype`, so a portable copy opens exactly like the notebook it was made
 * from (`docs/mobix-assets.md`).
 */
internal val DOCUMENT_OPEN_TYPES: List<PickerType> =
    listOf(
        PickerType(
            "MobiXournal, Xournal++ and PDF (*.mobix, *.pmobix, *.xopp, *.pdf)",
            listOf(".mobix", ".pmobix", ".xopp", ".pdf"),
        ),
    )

/** A PDF, for the import and for the export that writes one. */
internal val PDF_TYPES: List<PickerType> = listOf(PickerType("PDF document (*.pdf)", listOf(".pdf")))

/** Supported image files for insertion as page elements. */
internal val IMAGE_TYPES: List<PickerType> = listOf(
    PickerType("Images (*.png, *.jpg, *.jpeg, *.webp, *.gif)", listOf(".png", ".jpg", ".jpeg", ".webp", ".gif")),
    PickerType("PNG image (*.png)", listOf(".png")),
    PickerType("JPEG image (*.jpg, *.jpeg)", listOf(".jpg", ".jpeg")),
    PickerType("WebP image (*.webp)", listOf(".webp")),
    PickerType("GIF image (*.gif)", listOf(".gif")),
)

/** The settings backup's one file, whose suffix is the stamp its import reads. */
internal val BACKUP_TYPES: List<PickerType> =
    listOf(PickerType("MobiXournal settings (*.properties)", listOf(DesktopSettingsBackup.EXTENSION)))

/** The container a save row names; an answer outside the list is the default, never a crash. */
internal fun documentFormatOf(typeIndex: Int): DesktopNewDocumentFormat =
    DesktopNewDocumentFormat.NEW_DOCUMENT_OPTIONS.getOrNull(typeIndex) ?: DesktopNewDocumentFormat.DEFAULT

/**
 * The row of [DOCUMENT_SAVE_TYPES] that writes [format] — the picker opens on the document's own,
 * mapping a legacy zipped `.xopp` onto plain `.xopp`.
 */
internal fun documentTypeIndexOf(format: DesktopNewDocumentFormat): Int =
    DesktopNewDocumentFormat.NEW_DOCUMENT_OPTIONS.indexOf(
        if (format == DesktopNewDocumentFormat.ZIPPED) DesktopNewDocumentFormat.XOPP else format,
    ).coerceAtLeast(0)
