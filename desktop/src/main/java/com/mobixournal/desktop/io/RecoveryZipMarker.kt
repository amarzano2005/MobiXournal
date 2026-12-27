package com.mobixournal.desktop.io

import com.mobixournal.format.mobix.ZipCommentWatermark
import java.io.File

/** Delegates to shared [ZipCommentWatermark] in `mobix-core`. */
internal object RecoveryZipMarker {
    fun read(file: File): Long = ZipCommentWatermark.read(file)
    fun write(file: File, sequence: Long) = ZipCommentWatermark.write(file, sequence)
}
