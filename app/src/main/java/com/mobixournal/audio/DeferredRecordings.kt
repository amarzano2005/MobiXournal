package com.mobixournal.audio

import com.mobixournal.format.mobix.MobixPayload
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.NoSuchFileException
import java.util.concurrent.ConcurrentHashMap

/** Registering a page's recording performs no I/O. Only a worker resolves its independent payload. */
internal class DeferredRecordings(private val local: (String) -> File,
    private val adopt: (String, java.io.InputStream) -> Unit) {
    private class Entry(val token: String, val payload: MobixPayload) { @Volatile var ready = false }
    private val entries = ConcurrentHashMap<String, Entry>()
    private val locks = ConcurrentHashMap<String, Any>()

    fun register(name: String, token: String, payload: MobixPayload) {
        entries.compute(name) { _, old -> if (old?.token == token) old else Entry(token, payload) }
    }
    fun known(name: String): Boolean = entries.containsKey(name) || local(name).isFile

    /** Drop deferred entries whose source archive path was released during pruning. */
    fun pruneForArchives(archivePaths: Collection<String>) {
        if (archivePaths.isEmpty()) return
        val prefixes = archivePaths.map { "$it:" }
        entries.entries.removeIf { (_, entry) -> prefixes.any { entry.token.startsWith(it) } }
    }

    fun resolve(name: String): File? {
        synchronized(locks.computeIfAbsent(name) { Any() }) {
            val entry = entries[name]
            if (entry != null) {
                if (!entry.ready || !local(name).isFile) {
                    try {
                        entry.payload.open().use { adopt(name, it) }
                        entry.ready = true
                    } catch (missing: Exception) {
                        if (missing is FileNotFoundException || missing is NoSuchFileException) {
                            entries.remove(name, entry)
                            if (local(name).isFile) return local(name)
                        }
                        throw missing
                    }
                }
            }
        }
        return local(name).takeIf(File::isFile)
    }
}
