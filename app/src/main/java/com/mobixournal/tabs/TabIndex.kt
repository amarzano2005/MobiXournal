package com.mobixournal.tabs

import com.mobixournal.format.SaveFormat

/**
 * The session index — the small text file that says which tabs were open, in what order, and which
 * one was showing. The documents themselves live beside it as `.xopp` snapshots ([TabStore]).
 *
 * Deliberately a hand-rolled line format rather than JSON: it keeps the app dependency-free (the
 * same rule the `.xopp` XML layer follows), stays diff-friendly, and is pure Kotlin, so the encode
 * and decode halves are unit-tested without an Android device.
 *
 * Layout — the first line is the selection, then one tab per line, tab-separated:
 * ```
 * active<TAB>1
 * <id><TAB><title><TAB><uri><TAB><format><TAB><pdfPath><TAB><page><TAB><docKey><TAB><isReadOnly>
 * ```
 * Trailing fields (`docKey`, `isReadOnly`) were added after the format shipped, so records without
 * them are still read with defaults. A record written by a build that still carried a canvas mode
 * has one extra field at the end; it is ignored.
 * Empty fields mean null. Field values are escaped ([escape]) so a title containing a tab or a
 * newline can never break the record structure.
 */
object TabIndex {

    /** The field separator — a tab character, since the format is tab-separated. */
    private const val SEP = '\t'
    /** The marker for the first line: `active<TAB>index` says which tab is showing. */
    private const val ACTIVE = "active"

    /** Render [session]'s tab records (documents excluded) as the index text. */
    fun encode(session: TabSession): String = buildString {
        append(ACTIVE).append(SEP).append(session.activeIndex).append('\n')
        for (tab in session.tabs) {
            append(escape(tab.id)).append(SEP)
            append(escape(tab.title)).append(SEP)
            append(escape(tab.uri.orEmpty())).append(SEP)
            append(tab.format.name).append(SEP)
            append(escape(tab.pdfPath.orEmpty())).append(SEP)
            append(tab.page).append(SEP)
            append(escape(tab.docKey)).append(SEP)
            append(tab.isReadOnly).append(SEP)
            append(escape(encodeImages(tab.images))).append(SEP)
            append(tab.scrollX).append(SEP)
            append(tab.scrollY).append(SEP)
            append(tab.zoom).append(SEP)
            append(tab.unsavedEdits).append(SEP)
            append(tab.embedPdf).append('\n')
        }
    }

    /**
     * Parse index [text] back into tab records. Each tab's `document` is left as a placeholder the
     * caller fills from its snapshot file — a record whose snapshot is missing is dropped there, not
     * here. Malformed lines are skipped rather than failing the restore: a half-written index should
     * cost you a tab, not the session.
     */
    fun decode(text: String, placeholder: () -> com.mobixournal.format.model.Document): TabSession {
        var active = 0
        val tabs = ArrayList<OpenTab>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val f = line.split(SEP)
            if (f.firstOrNull() == ACTIVE) {
                active = f.getOrNull(1)?.toIntOrNull() ?: 0
                continue
            }
            if (f.size < 6) continue
            val id = unescape(f[0])
            if (id.isEmpty()) continue
            tabs += OpenTab(
                id = id,
                title = unescape(f[1]),
                document = placeholder(),
                uri = unescape(f[2]).ifEmpty { null },
                format = runCatching { SaveFormat.valueOf(f[3]) }.getOrDefault(SaveFormat.ORIGINAL),
                pdfPath = unescape(f[4]).ifEmpty { null },
                page = f[5].toIntOrNull() ?: 0,
                docKey = f.getOrNull(6)?.let(::unescape)?.ifEmpty { null } ?: id,
                isReadOnly = f.getOrNull(7)?.toBooleanStrictOrNull() ?: false,
                hydrated = false,
                images = decodeImages(f.getOrNull(8)?.let(::unescape)),
                scrollX = f.getOrNull(9)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 0f,
                scrollY = f.getOrNull(10)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 0f,
                zoom = f.getOrNull(11)?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 1f,
                unsavedEdits = f.getOrNull(12)?.toBooleanStrictOrNull() ?: false,
                embedPdf = f.getOrNull(13)?.toBooleanStrictOrNull() ?: true,
            )
        }
        return TabSession(tabs, active.coerceIn(0, maxOf(0, tabs.size - 1)))
    }

    /** Escape the separators (and the escape character itself) so a field can hold any text. */
    private fun encodeImages(images: Map<String, java.io.File>): String {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        fun encode(value: String) = encoder.encodeToString(value.toByteArray(Charsets.UTF_8))
        return "images:" + images.entries.joinToString(",") { encode(it.key) + ":" + encode(it.value.absolutePath) }
    }

    private fun decodeImages(value: String?): Map<String, java.io.File> {
        if (value?.startsWith("images:") != true) return emptyMap()
        val decoder = java.util.Base64.getUrlDecoder()
        fun decode(part: String) = String(decoder.decode(part), Charsets.UTF_8)
        return value.removePrefix("images:").split(',').mapNotNull { pair ->
            runCatching {
                val parts = pair.split(':', limit = 2)
                decode(parts[0]) to java.io.File(decode(parts[1]))
            }.getOrNull()
        }.toMap()
    }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\t", "\\t")
        .replace("\n", "\\n")

    private fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    '\\' -> out.append('\\')
                    else -> out.append(s[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
