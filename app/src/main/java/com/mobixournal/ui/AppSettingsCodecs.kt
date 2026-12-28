package com.mobixournal.ui

import com.mobixournal.design.ShortcutKeys

/**
 * Shortcut and palette string codecs extracted from `AppSettings.kt`.
 */

/**
 * Encode per-tool shortcut keys for `SharedPreferences`: `TOOL:key` pairs, comma-separated.
 *
 * Only non-empty keys are written, so clearing a field drops its entry rather than persisting a
 * blank that would shadow a future default.
 */
fun encodeToolShortcuts(keys: Map<EditorTool, String>): String =
    ShortcutKeys.encode(keys.mapKeys { it.key.name })

/**
 * Parse what [encodeToolShortcuts] wrote, dropping entries whose tool no longer exists and any with
 * an empty key, so a stale pref degrades to "no shortcut" rather than a crash.
 *
 * The format itself is [ShortcutKeys]' (in `mobix-core`), the one model the window's Shortcuts section
 * reads too — so a key means the same tool on both shells, and neither can drift on what a stored table
 * looks like.
 */
fun decodeToolShortcuts(raw: String?): Map<EditorTool, String> =
    ShortcutKeys.decode(raw, known = EditorTool.entries.map { it.name }).mapNotNull { (name, key) ->
        runCatching { enumValueOf<EditorTool>(name) }.getOrNull()?.let { it to key }
    }.toMap()

/**
 * Encode the pen palette for `SharedPreferences`: the ARGB values, comma-separated, written by the
 * store. Kept separate from [encodeColorShortcuts] so the two lists can diverge in what they filter.
 */
fun encodePenColors(colors: Collection<Int>): String = colors.joinToString(",") { it.toString() }

/**
 * Encode a Favourites terna for `SharedPreferences`: the ARGB values, comma-separated — the same
 * shape [encodePenColors] writes, kept separate because the two lists have different lengths and
 * different failure modes.
 */
fun encodeFavorites(colors: Collection<Int>): String = colors.joinToString(",") { it.toString() }

/** Parse [encodeFavorites], falling back to [fallback]. */
fun decodeFavorites(raw: String?, fallback: List<Int>): List<Int> =
    raw?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.isNotEmpty() } ?: fallback

/** Exactly [AppSettings.FAVORITE_COUNT] opaque, distinct colours padded from [fallback]. */
fun sanitizeFavorites(colors: List<Int>, fallback: List<Int>): List<Int> {
    val out = ArrayList<Int>(AppSettings.FAVORITE_COUNT)
    for (candidate in colors + fallback) {
        val opaque = candidate or 0xFF000000.toInt()
        if (out.none { it == opaque }) out.add(opaque)
        if (out.size == AppSettings.FAVORITE_COUNT) break
    }
    return out
}

/** Parse [encodePenColors], normalised to opaque ARGB and capped at [AppSettings.MAX_PEN_COLORS]. */
fun decodePenColors(raw: String?, fallback: List<Int>): List<Int> =
    raw?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.map { it or 0xFF000000.toInt() }
        ?.distinct()?.take(AppSettings.MAX_PEN_COLORS)?.takeIf { it.isNotEmpty() } ?: fallback

/** Encode per-colour shortcut keys for `SharedPreferences`: `argb:key` pairs, comma-separated. */
fun encodeColorShortcuts(keys: Map<Int, String>): String =
    keys.entries.filter { it.value.isNotEmpty() }.joinToString(",") { "${it.key}:${it.value}" }

/** Parse [encodeColorShortcuts], dropping unparsable colours and empty keys. */
fun decodeColorShortcuts(raw: String?): Map<Int, String> =
    raw?.split(',')?.mapNotNull { entry ->
        val (argb, key) = entry.split(':', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val color = argb.trim().toIntOrNull() ?: return@mapNotNull null
        if (key.isEmpty()) null else color to key
    }?.toMap() ?: emptyMap()
