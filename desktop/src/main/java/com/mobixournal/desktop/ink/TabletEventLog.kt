package com.mobixournal.desktop.ink

import com.mobixournal.desktop.settings.DesktopHome
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Lightweight persistent log for tablet lifecycle, reconnect, pressure-range and input-mode events.
 *
 * Written only on discrete state transitions (device changes, context opens/closes, source switches,
 * pressure range changes, reconnect resets) — never per packet or per stroke sample — so it has zero
 * overhead during normal drawing while preserving evidence when a random reconnect glitch happens in
 * the packaged desktop executable where stdout has no console.
 */
internal class TabletEventLog(
    val file: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private val lock = Any()

    fun append(message: String) {
        val line = "${TIMESTAMP.format(Instant.now())} $message${System.lineSeparator()}"
        synchronized(lock) {
            runCatching {
                file.parentFile?.mkdirs()
                if (file.exists() && file.length() >= maxBytes) {
                    val backup = File(file.parentFile, "${file.name}.prev")
                    if (backup.exists()) backup.delete()
                    file.renameTo(backup)
                }
                file.appendText(line)
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 256L * 1024L
        private val TIMESTAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

        val shared: TabletEventLog by lazy {
            TabletEventLog(File(DesktopHome.dir(), "tablet-events.log"))
        }

        fun log(message: String) = shared.append(message)
    }
}
