package com.mobixournal.settings

import com.mobixournal.design.ThemeMode
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.StrokePrecision

/**
 * Which shell owns a setting.
 *
 * [BOTH] is the interesting one: the two shells store it under keys of their own spelling (`auto_save` on
 * Android, `documents.autoSave` in the window), and the whole point of this file is that the *setting* is
 * one thing even when the storage is two. [ANDROID_ONLY] and [DESKTOP_ONLY] are the exceptions, and they
 * are written down here so that a missing setting is a decision on record rather than a gap nobody noticed.
 */
enum class SettingScope { BOTH, ANDROID_ONLY, DESKTOP_ONLY }

/** What a stored value is, so a reader knows how to parse it and a test knows how to check the default. */
enum class SettingType { BOOLEAN, NUMBER, TEXT }

/**
 * One setting, declared once: the key each shell stores it under, what it holds, and the value a fresh
 * install starts from.
 *
 * [defaultText] is the default as it is written to storage, not as a typed value: a boolean is `true` or
 * `false`, a number is its decimal text, and a text setting that has no single default (a palette, a ring
 * arrangement) leaves it null and says why in [note]. Keeping it textual is what lets one declaration
 * serve a `SharedPreferences` boolean and a properties string without either shell parsing the other's
 * format.
 */
data class SettingDeclaration(
    val id: String,
    val type: SettingType,
    val scope: SettingScope,
    val androidKey: String? = null,
    val desktopKey: String? = null,
    val defaultText: String? = null,
    val note: String? = null,
) {
    /** The key this setting lives under in [scope]'s shell, for a caller that knows which shell it is. */
    fun keyFor(scope: SettingScope): String? = when (scope) {
        SettingScope.BOTH -> error("$id is stored under two keys; ask for androidKey or desktopKey")
        SettingScope.ANDROID_ONLY -> androidKey
        SettingScope.DESKTOP_ONLY -> desktopKey
    }
}

/**
 * **The settings both shells share, in one list.**
 *
 * The tablet's `AppSettings` and the window's `DesktopSettings` grew in two repositories' worth of weeks,
 * so the same preference is spelled `pressure_enabled` on one side and `tablet.pressureEnabled` on the
 * other, and each side wrote its own default. Two defaults for one setting is how a pen that draws with
 * pressure on the tablet draws without it in the window: nobody chose that, it is just what two literals
 * do over time. This file is the one place a shared default is written; both stores read it.
 *
 * It is **not** a settings store: it holds no state, reads no file and knows no format. It declares.
 *
 * The platform-only entries are here for the other half of the job — a reader who asks "does the window
 * have a finger-draws switch?" gets the answer "no, and that is a decision" instead of searching.
 */
object SharedSettings {

    /** Every declaration, shared and platform-only, in one list. */
    val entries: List<SettingDeclaration> = listOf(
        // --- the pen's pressure filter: desktop Xournal++'s three answers, on both shells ---
        SettingDeclaration(
            id = "pressure.enabled",
            type = SettingType.BOOLEAN,
            scope = SettingScope.BOTH,
            androidKey = "pressure_enabled",
            desktopKey = "tablet.pressureEnabled",
            defaultText = "true",
        ),
        SettingDeclaration(
            id = "pressure.multiplier",
            type = SettingType.NUMBER,
            scope = SettingScope.BOTH,
            androidKey = "pressure_multiplier",
            desktopKey = "tablet.pressureMultiplier",
            defaultText = "1.0",
        ),
        SettingDeclaration(
            id = "pressure.minimum",
            type = SettingType.NUMBER,
            scope = SettingScope.BOTH,
            androidKey = "minimum_pressure",
            desktopKey = "tablet.minimumPressure",
            defaultText = PressureCurve.MINIMUM_PRESSURE_DEFAULT.toString(),
        ),
        SettingDeclaration(
            id = "stroke.precision",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "stroke_precision",
            desktopKey = "tablet.strokePrecision",
            defaultText = StrokePrecision.DEFAULT.name,
        ),
        // --- the shape recogniser's three answers ---
        SettingDeclaration(
            id = "figure.recognizeShapes",
            type = SettingType.BOOLEAN,
            scope = SettingScope.BOTH,
            androidKey = "recognize_shapes",
            desktopKey = "figure.recognizeShapes",
            defaultText = "true",
        ),
        SettingDeclaration(
            id = "figure.recognizeOnHold",
            type = SettingType.BOOLEAN,
            scope = SettingScope.BOTH,
            androidKey = "recognize_on_hold",
            desktopKey = "figure.recognizeOnHold",
            defaultText = "false",
        ),
        SettingDeclaration(
            id = "figure.defaultAspectLock",
            type = SettingType.BOOLEAN,
            scope = SettingScope.BOTH,
            androidKey = "default_figure_aspect_lock",
            desktopKey = "figure.defaultAspectLock",
            defaultText = "true",
        ),
        // --- documents ---
        SettingDeclaration(
            id = "documents.autoSave",
            type = SettingType.BOOLEAN,
            scope = SettingScope.BOTH,
            androidKey = "auto_save",
            desktopKey = "documents.autoSave",
            defaultText = "false",
        ),
        SettingDeclaration(
            id = "documents.embedPdf",
            type = SettingType.BOOLEAN,
            scope = SettingScope.BOTH,
            androidKey = "embed_pdf_backgrounds",
            desktopKey = "documents.embedPdf",
            defaultText = "true",
        ),
        SettingDeclaration(
            id = "document.newFormat",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "new_document_format",
            desktopKey = "document.newFormat",
            defaultText = "MOBIX",
        ),
        // --- the window's look, which the tablet also chooses ---
        SettingDeclaration(
            id = "interface.theme",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "theme_mode",
            desktopKey = "interface.theme",
            defaultText = ThemeMode.SYSTEM.name,
        ),
        // --- the palette and the ring: one setting, two encodings, so no single textual default ---
        SettingDeclaration(
            id = "palette.colours",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "pen_colors",
            desktopKey = "palette.colours",
            note = "The factory palette is a list, not a scalar: each shell seeds it from PenPalette.COLORS.",
        ),
        SettingDeclaration(
            id = "palette.highlighterColours",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "highlighter_colors",
            desktopKey = "palette.highlighterColours",
            note = "The factory highlighter palette is a list seeded from PenPalette.HIGHLIGHTER_COLORS.",
        ),
        SettingDeclaration(
            id = "ring.slots",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "ring.slots",
            desktopKey = "ring.slots",
            note = "The one key both shells spell the same way; null means the factory arrangement.",
        ),
        SettingDeclaration(
            id = "ink.highlighterColour",
            type = SettingType.TEXT,
            scope = SettingScope.BOTH,
            androidKey = "highlighter_color",
            desktopKey = "ink.highlighterColour",
            note = "An ARGB int on the tablet and a hex string in the window; the setting is one colour.",
        ),
        // --- the explicit exceptions ---
        SettingDeclaration(
            id = "input.fingerDraws",
            type = SettingType.BOOLEAN,
            scope = SettingScope.ANDROID_ONLY,
            androidKey = "finger_draws",
            defaultText = "false",
            note = "A touch screen draws with a finger; the window has a mouse and a pen, so it has no such row.",
        ),
        SettingDeclaration(
            id = "interface.toolbarPosition",
            type = SettingType.TEXT,
            scope = SettingScope.ANDROID_ONLY,
            androidKey = "toolbar_position",
            defaultText = "LEFT",
            note = "The tablet's rail docks to an edge of a phone; the window's strips are its own layout.",
        ),
        SettingDeclaration(
            id = "interface.hideNavigationBar",
            type = SettingType.BOOLEAN,
            scope = SettingScope.ANDROID_ONLY,
            androidKey = "hide_navigation_bar",
            defaultText = "false",
            note = "Android phones and tablets can auto-hide the system navigation bar/taskbar in the editor.",
        ),
        SettingDeclaration(
            id = "audio.folder",
            type = SettingType.TEXT,
            scope = SettingScope.ANDROID_ONLY,
            androidKey = "audio_folder_uri",
            note = "A SAF tree URI is an Android storage concept; the window writes to a folder path.",
        ),
        SettingDeclaration(
            id = "audio.saveStandalone",
            type = SettingType.BOOLEAN,
            scope = SettingScope.ANDROID_ONLY,
            androidKey = "save_standalone_audio",
            defaultText = "false",
            note = "Whether a recording is written beside the document; the window's audio rows are its own.",
        ),
        SettingDeclaration(
            id = "onboarding.seen",
            type = SettingType.BOOLEAN,
            scope = SettingScope.ANDROID_ONLY,
            androidKey = "has_seen_onboarding",
            defaultText = "false",
            note = "The tablet's first-run tour; the window's first run asks about the document format instead.",
        ),
        SettingDeclaration(
            id = "display.targetHz",
            type = SettingType.NUMBER,
            scope = SettingScope.DESKTOP_ONLY,
            desktopKey = "display.targetHz",
            note = "A full-screen refresh request to a desktop display; a tablet's rate is the panel's.",
        ),
        SettingDeclaration(
            id = "tablet.penStream",
            type = SettingType.TEXT,
            scope = SettingScope.DESKTOP_ONLY,
            desktopKey = "tablet.penStream",
            note = "How the window reads a graphics tablet's stream; the tablet is the digitiser.",
        ),
        SettingDeclaration(
            id = "interface.sidebarPolicy",
            type = SettingType.TEXT,
            scope = SettingScope.DESKTOP_ONLY,
            desktopKey = "interface.sidebarPolicy",
            note = "A window's page sidebar has a policy (always, on demand); the tablet's drawer does not.",
        ),
        SettingDeclaration(
            id = "interface.inspectorPolicy",
            type = SettingType.TEXT,
            scope = SettingScope.DESKTOP_ONLY,
            desktopKey = "interface.inspectorPolicy",
            note = "The lane is the window's own surface; the tablet opens a sheet.",
        ),
        SettingDeclaration(
            id = "interface.fitOnOpen",
            type = SettingType.TEXT,
            scope = SettingScope.DESKTOP_ONLY,
            desktopKey = "interface.fitOnOpen",
            note = "Fitting a page to a window is a window question; the tablet fits to the screen by itself.",
        ),
    )

    /** The settings only one shell has, with the reason each is an exception. */
    val platformOnly: List<SettingDeclaration> = entries.filter { it.scope != SettingScope.BOTH }

    /** The settings both shells share. */
    val shared: List<SettingDeclaration> = entries.filter { it.scope == SettingScope.BOTH }

    /** [id]'s declaration. An unknown id is a typo in a store, so it fails here rather than defaulting. */
    fun byId(id: String): SettingDeclaration =
        entries.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("no shared setting is declared as '$id'")

    /** The default of a boolean setting, as the store should write it. */
    fun bool(id: String): Boolean {
        val declaration = byId(id)
        require(declaration.type == SettingType.BOOLEAN) { "$id is a ${declaration.type}, not a boolean" }
        return declaration.defaultText?.toBooleanStrictOrNull()
            ?: throw IllegalStateException("$id declares no boolean default")
    }

    /** The default of a numeric setting. */
    fun number(id: String): Double {
        val declaration = byId(id)
        require(declaration.type == SettingType.NUMBER) { "$id is a ${declaration.type}, not a number" }
        return declaration.defaultText?.toDoubleOrNull()
            ?: throw IllegalStateException("$id declares no numeric default")
    }

    /** The default of a text setting — an enum name, a format name, a hex colour. */
    fun text(id: String): String {
        val declaration = byId(id)
        require(declaration.type == SettingType.TEXT) { "$id is a ${declaration.type}, not text" }
        return declaration.defaultText
            ?: throw IllegalStateException("$id declares no textual default; see its note")
    }
}
