package com.mobixournal.ui

import android.content.SharedPreferences
import com.mobixournal.render.InkGeometry
import com.mobixournal.render.Momentum
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PanSensitivity
import com.mobixournal.render.QuickAction
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind

/**
 * Grouped `SharedPreferences` read/write helpers extracted from [SettingsStore] so `AppSettings.kt`
 * stays under the 700-line file cap and `SettingsStore.load()` stays well under the 100-line
 * function cap. All `KEY_*` constants remain declared on [SettingsStore.Companion] for parity checks.
 */
internal fun readAppSettingsFromPrefs(
    prefs: SharedPreferences,
    dimension: (String, Double) -> Double,
): AppSettings {
    val d = AppSettings()
    val legacyTaps = prefs.getBoolean(SettingsStore.KEY_MULTI_FINGER_SHORTCUTS, true)
    val base = readDocumentAndInputPrefs(prefs, d, dimension)
    val withInk = readInkAndFigurePrefs(prefs, base, d)
    val withChrome = readChromeAndLayoutPrefs(prefs, withInk, d)
    return readShortcutsAndGesturePrefs(
        prefs,
        withChrome,
        d,
        legacyTaps,
        loadToolShortcutKeysFromPrefs(prefs),
        loadColorShortcutKeysFromPrefs(prefs),
    ).withToggleKeys(prefs).sanitized()
}

private fun loadToolShortcutKeysFromPrefs(prefs: SharedPreferences): Map<EditorTool, String> {
    prefs.getString(SettingsStore.KEY_TOOL_SHORTCUTS, null)?.let { return decodeToolShortcuts(it) }
    val legacy = prefs.getString(SettingsStore.KEY_HIGHLIGHTER_SHORTCUT, null) ?: SettingsStore.DEFAULT_COLOR_KEY_4
    return legacy.takeIf { it.isNotEmpty() }?.let { mapOf(EditorTool.HIGHLIGHTER to it) }
        ?: emptyMap()
}

private fun loadColorShortcutKeysFromPrefs(prefs: SharedPreferences): Map<Int, String> {
    prefs.getString(SettingsStore.KEY_COLOR_SHORTCUTS, null)?.let { return decodeColorShortcuts(it) }
    fun legacy(prefKey: String, color: Int, fallback: String): Pair<Int, String>? =
        (prefs.getString(prefKey, null) ?: fallback).takeIf { it.isNotEmpty() }?.let { color to it }
    return listOfNotNull(
        legacy(SettingsStore.KEY_BLACK_PEN, XOPP_BLACK, SettingsStore.DEFAULT_COLOR_KEY_1),
        legacy(SettingsStore.KEY_RED_PEN, XOPP_RED, SettingsStore.DEFAULT_COLOR_KEY_2),
        legacy(SettingsStore.KEY_GREEN_PEN, XOPP_GREEN, SettingsStore.DEFAULT_COLOR_KEY_3),
    ).toMap()
}

private fun readDocumentAndInputPrefs(
    prefs: SharedPreferences,
    d: AppSettings,
    dimension: (String, Double) -> Double,
): AppSettings = d.copy(
    defaultPageWidthPt = dimension(SettingsStore.KEY_DEFAULT_PAGE_WIDTH, d.defaultPageWidthPt),
    defaultPageHeightPt = dimension(SettingsStore.KEY_DEFAULT_PAGE_HEIGHT, d.defaultPageHeightPt),
    pageSizeStepMm = PageSizeStep.clampMm(
        prefs.getFloat(SettingsStore.KEY_PAGE_SIZE_STEP, d.pageSizeStepMm.toFloat()).toDouble(),
    ),
    pageSizeUnit = PageFormatPrefs.read(prefs),
    defaultPageStyle = PageBackgroundPrefs.readStyle(prefs),
    defaultPageRulingMm = PageBackgroundPrefs.readRulingMm(prefs),
    defaultPageColor = PageBackgroundPrefs.readColor(prefs),
    newDocumentFormat = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_NEW_DOCUMENT_FORMAT, null), d.newDocumentFormat,
    ),
    embedPdfBackgrounds = prefs.getBoolean(SettingsStore.KEY_EMBED_PDF_BACKGROUNDS, d.embedPdfBackgrounds),
    autoSave = prefs.getBoolean(SettingsStore.KEY_AUTO_SAVE, d.autoSave),
    fingerDraws = prefs.getBoolean(SettingsStore.KEY_FINGER_DRAWS, d.fingerDraws),
    hideNavigationBar = prefs.getBoolean(SettingsStore.KEY_HIDE_NAVIGATION_BAR, d.hideNavigationBar),
    keepScreenOn = prefs.getBoolean(SettingsStore.KEY_KEEP_SCREEN_ON, d.keepScreenOn),
    barrelAction = SettingsStore.enumOr(prefs.getString(SettingsStore.KEY_BARREL, null), d.barrelAction),
    barrelDoubleAction = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_BARREL_DOUBLE, null), d.barrelDoubleAction,
    ),
    showHover = prefs.getBoolean(SettingsStore.KEY_HOVER, d.showHover),
    pressureEnabled = prefs.getBoolean(SettingsStore.KEY_PRESSURE_ENABLED, d.pressureEnabled),
    pressureMultiplier = prefs.getFloat(SettingsStore.KEY_PRESSURE_MULTIPLIER, d.pressureMultiplier),
    minimumPressure = prefs.getFloat(SettingsStore.KEY_MINIMUM_PRESSURE, d.minimumPressure),
    strokePrecision = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_STROKE_PRECISION, null), d.strokePrecision,
    ),
)

private fun readInkAndFigurePrefs(
    prefs: SharedPreferences,
    s: AppSettings,
    d: AppSettings,
): AppSettings = s.copy(
    recognizeShapes = prefs.getBoolean(SettingsStore.KEY_RECOGNIZE_SHAPES, d.recognizeShapes),
    recognizeOnHold = prefs.getBoolean(SettingsStore.KEY_RECOGNIZE_ON_HOLD, d.recognizeOnHold) &&
        !prefs.getBoolean(SettingsStore.KEY_RECOGNIZE_SHAPES, d.recognizeShapes),
    shapeCalibration = prefs.getString(SettingsStore.KEY_SHAPE_CALIBRATION, d.shapeCalibration) ?: d.shapeCalibration,
    defaultFigureAspectLock = prefs.getBoolean(
        SettingsStore.KEY_DEFAULT_FIGURE_ASPECT_LOCK, d.defaultFigureAspectLock,
    ),
    snapToGrid = prefs.getBoolean(SettingsStore.KEY_SNAP_GRID, d.snapToGrid),
    snapRotation = prefs.getBoolean(SettingsStore.KEY_SNAP_ROTATION, d.snapRotation),
    guideKind = SettingsStore.enumOr(prefs.getString(SettingsStore.KEY_GUIDE_KIND, null), d.guideKind),
    guidePose = GuidePoseCodec.fromJson(prefs.getString(SettingsStore.KEY_GUIDE_POSE, null)) ?: d.guidePose,
    penWidths = d.penWidths.mapIndexed { i, w -> prefs.getFloat(SettingsStore.keyPenWidth(i), w) },
    highlighterWidths = d.highlighterWidths.mapIndexed { i, w ->
        prefs.getFloat(SettingsStore.keyHighlighterWidth(i), w)
    },
    eraserWidths = d.eraserWidths.mapIndexed { i, w ->
        prefs.getFloat(SettingsStore.keyEraserWidth(i), w)
    },
    customColor = if (prefs.contains(SettingsStore.KEY_CUSTOM_COLOR)) {
        prefs.getInt(SettingsStore.KEY_CUSTOM_COLOR, AppSettings.DEFAULT_CUSTOM_COLOR)
    } else {
        d.customColor
    },
    penColors = decodePenColors(prefs.getString(SettingsStore.KEY_PEN_COLORS, null), d.penColors),
    highlighterColors = decodePenColors(
        prefs.getString(SettingsStore.KEY_HIGHLIGHTER_COLORS, null), d.highlighterColors,
    ),
    penFavorites = decodeFavorites(prefs.getString(SettingsStore.KEY_PEN_FAVORITES, null), d.penFavorites),
    highlighterFavorites = decodeFavorites(
        prefs.getString(SettingsStore.KEY_HIGHLIGHTER_FAVORITES, null), d.highlighterFavorites,
    ),
    lastColor = prefs.getInt(SettingsStore.KEY_LAST_COLOR, d.lastColor),
    lastWidth = prefs.getFloat(SettingsStore.KEY_LAST_WIDTH, d.lastWidth),
    highlighterColor = prefs.getInt(SettingsStore.KEY_HIGHLIGHTER_COLOR, d.highlighterColor),
    highlighterWidth = prefs.getFloat(SettingsStore.KEY_HIGHLIGHTER_WIDTH, d.highlighterWidth).let { raw ->
        if (!prefs.contains(SettingsStore.keyHighlighterWidth(0))) {
            InkGeometry.migrateLegacyHighlighterWidth(raw)
        } else {
            raw
        }
    },
    eraserWidth = prefs.getFloat(SettingsStore.KEY_ERASER_WIDTH, d.eraserWidth),
    shapeWidth = prefs.getFloat(SettingsStore.KEY_SHAPE_WIDTH, d.shapeWidth),
    defaultShapeSlot = prefs.getInt(SettingsStore.KEY_DEFAULT_SHAPE_SLOT, d.defaultShapeSlot),
    tableRows = prefs.getInt(SettingsStore.KEY_TABLE_ROWS, d.tableRows),
    tableCols = prefs.getInt(SettingsStore.KEY_TABLE_COLS, d.tableCols),
    tableHeader = prefs.getBoolean(SettingsStore.KEY_TABLE_HEADER, d.tableHeader),
    triangleKind = prefs.getString(SettingsStore.KEY_TRIANGLE_KIND, null)?.let {
        runCatching { enumValueOf<TriangleKind>(it) }.getOrNull()
    } ?: d.triangleKind,
    scaleneAngleA = prefs.getFloat(SettingsStore.KEY_SCALENE_ANGLE_A, d.scaleneAngleA),
    scaleneAngleB = prefs.getFloat(SettingsStore.KEY_SCALENE_ANGLE_B, d.scaleneAngleB),
    scaleneAngleC = prefs.getFloat(SettingsStore.KEY_SCALENE_ANGLE_C, d.scaleneAngleC),
    trapezoidKind = prefs.getString(SettingsStore.KEY_TRAPEZOID_KIND, null)?.let {
        runCatching { enumValueOf<TrapezoidKind>(it) }.getOrNull()
    } ?: d.trapezoidKind,
    trapezoidAngleA = prefs.getFloat(SettingsStore.KEY_TRAPEZOID_ANGLE_A, d.trapezoidAngleA),
    trapezoidAngleB = prefs.getFloat(SettingsStore.KEY_TRAPEZOID_ANGLE_B, d.trapezoidAngleB),
    polygonSides = readPolygonSides(prefs, d.polygonSides),
)

private fun readChromeAndLayoutPrefs(
    prefs: SharedPreferences,
    s: AppSettings,
    d: AppSettings,
): AppSettings = s.copy(
    ringSlots = prefs.getString(SettingsStore.KEY_RING_SLOTS, d.ringSlots),
    defaultTool = SettingsStore.enumOr(prefs.getString(SettingsStore.KEY_DEFAULT_TOOL, null), d.defaultTool),
    momentum = Momentum.coerce(prefs.getFloat(SettingsStore.KEY_MOMENTUM, d.momentum)),
    momentumCurve = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_MOMENTUM_CURVE, null), d.momentumCurve,
    ),
    panSensitivity = PanSensitivity.coerce(
        prefs.getFloat(SettingsStore.KEY_PAN_SENSITIVITY, d.panSensitivity),
    ),
    toolbarPosition = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_TOOLBAR_POSITION, null), d.toolbarPosition,
    ),
    stemSatelliteOffsetX = prefs.getFloat(SettingsStore.KEY_STEM_SATELLITE_OFFSET_X, d.stemSatelliteOffsetX),
    stemSatelliteOffsetY = prefs.getFloat(SettingsStore.KEY_STEM_SATELLITE_OFFSET_Y, d.stemSatelliteOffsetY),
    shapeOrder = decodeToolNames(prefs.getString(SettingsStore.KEY_SHAPE_ORDER, null), FIGURE_TOOLS),
    shapeHidden = decodeToolNames(prefs.getString(SettingsStore.KEY_SHAPE_HIDDEN, null), FIGURE_TOOLS).toSet(),
    toolGroupSelections = decodeToolGroupSelections(prefs.getString(SettingsStore.KEY_TOOL_GROUPS, null)),
    railOrder = decodeRailIds(prefs.getString(SettingsStore.KEY_RAIL_ORDER, null)),
    railHidden = readRailHidden(prefs, d.railHidden),
    topBarOrder = loadTopBarOrder(
        prefs,
        d.topBarOrder,
        SettingsStore.KEY_TOP_BAR_ORDER,
        SettingsStore.KEY_TOP_BAR_ORDER_MIGRATED,
        SettingsStore.KEY_TOP_BAR_DIVIDERS_SEEDED,
    ),
    topBarHidden = decodeTopBarIds(prefs.getString(SettingsStore.KEY_TOP_BAR_HIDDEN, null)).toSet(),
    audioFolderUri = prefs.getString(SettingsStore.KEY_AUDIO_FOLDER, d.audioFolderUri) ?: d.audioFolderUri,
    saveStandaloneAudio = prefs.getBoolean(SettingsStore.KEY_SAVE_STANDALONE_AUDIO, d.saveStandaloneAudio),
    themeMode = SettingsStore.enumOr(prefs.getString(SettingsStore.KEY_THEME_MODE, null), d.themeMode),
    dynamicColor = prefs.getBoolean(SettingsStore.KEY_DYNAMIC_COLOR, d.dynamicColor),
    focusBarSlots = decodeFocusBarSlotIds(prefs.getString(SettingsStore.KEY_FOCUS_BAR_SLOTS, null)),
    focusBarAnchor = prefs.getString(SettingsStore.KEY_FOCUS_BAR_ANCHOR, "") ?: "",
)

private fun readRailHidden(prefs: SharedPreferences, fallback: Set<String>): Set<String> {
    val migrated = prefs.getBoolean(SettingsStore.KEY_RAIL_HIDDEN_MIGRATED, false)
    val raw = prefs.getString(SettingsStore.KEY_RAIL_HIDDEN, null)
    return if (!migrated) {
        prefs.edit().putBoolean(SettingsStore.KEY_RAIL_HIDDEN_MIGRATED, true).apply()
        if (raw.isNullOrBlank()) fallback else (decodeRailIds(raw).toSet() + fallback)
    } else if (raw != null) {
        decodeRailIds(raw).toSet()
    } else {
        fallback
    }
}

private fun readShortcutsAndGesturePrefs(
    prefs: SharedPreferences,
    s: AppSettings,
    d: AppSettings,
    legacyTaps: Boolean,
    toolShortcutKeys: Map<EditorTool, String>,
    colorShortcutKeys: Map<Int, String>,
): AppSettings = s.copy(
    toolShortcutKeys = toolShortcutKeys,
    colorShortcutKeys = colorShortcutKeys,
    presets = decodeToolPresets(prefs.getString(SettingsStore.KEY_PRESETS, null)),
    penPresets = decodePenPresets(prefs.getString(SettingsStore.KEY_PEN_PRESETS, null)),
    selectedPenPresetId = prefs.getString(SettingsStore.KEY_SELECTED_PEN_PRESET, "default") ?: "default",
    textImportLimitMb = prefs.getInt(SettingsStore.KEY_TEXT_IMPORT_LIMIT, d.textImportLimitMb).coerceAtLeast(1),
    pdfCacheLimitMb = prefs.getInt(SettingsStore.KEY_PDF_CACHE_LIMIT, d.pdfCacheLimitMb).coerceAtLeast(1),
    twoFingerTapAction = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_TWO_FINGER_TAP, null),
        if (legacyTaps) d.twoFingerTapAction else QuickAction.NONE,
    ),
    threeFingerTapAction = SettingsStore.enumOr(
        prefs.getString(SettingsStore.KEY_THREE_FINGER_TAP, null),
        if (legacyTaps) d.threeFingerTapAction else QuickAction.NONE,
    ),
    touchDoubleTapEnabled = prefs.getBoolean(
        SettingsStore.KEY_TOUCH_DOUBLE_TAP_ENABLED, d.touchDoubleTapEnabled,
    ),
    gestureVariants = decodeGestureVariants(prefs.getString(GESTURE_VARIANTS_KEY, "").orEmpty()),
    hasSeenOnboarding = prefs.getBoolean(SettingsStore.KEY_HAS_SEEN_ONBOARDING, d.hasSeenOnboarding),
)

internal fun writeAppSettingsToPrefs(prefs: SharedPreferences, s: AppSettings) {
    val e = PageBackgroundPrefs.write(PageFormatPrefs.write(prefs.edit(), s.pageSizeUnit), s)
        .putFloat(SettingsStore.KEY_DEFAULT_PAGE_WIDTH, s.defaultPageWidthPt.toFloat())
        .putFloat(SettingsStore.KEY_DEFAULT_PAGE_HEIGHT, s.defaultPageHeightPt.toFloat())
        .putFloat(SettingsStore.KEY_PAGE_SIZE_STEP, s.pageSizeStepMm.toFloat())
        .putString(SettingsStore.KEY_NEW_DOCUMENT_FORMAT, s.newDocumentFormat.name)
    e.remove(SettingsStore.KEY_NEW_DOCUMENT_CANVAS)
        .putToggleShortcuts(s)
        .putBoolean(SettingsStore.KEY_FINGER_DRAWS, s.fingerDraws)
        .putBoolean(SettingsStore.KEY_HIDE_NAVIGATION_BAR, s.hideNavigationBar)
        .putBoolean(SettingsStore.KEY_KEEP_SCREEN_ON, s.keepScreenOn)
        .putBoolean(SettingsStore.KEY_EMBED_PDF_BACKGROUNDS, s.embedPdfBackgrounds)
        .putBoolean(SettingsStore.KEY_AUTO_SAVE, s.autoSave)
        .putString(SettingsStore.KEY_BARREL, s.barrelAction.name)
        .putString(SettingsStore.KEY_BARREL_DOUBLE, s.barrelDoubleAction.name)
        .putBoolean(SettingsStore.KEY_HOVER, s.showHover)
        .putBoolean(SettingsStore.KEY_PRESSURE_ENABLED, s.pressureEnabled)
        .putFloat(SettingsStore.KEY_PRESSURE_MULTIPLIER, s.pressureMultiplier)
        .putFloat(SettingsStore.KEY_MINIMUM_PRESSURE, s.minimumPressure)
        .putString(SettingsStore.KEY_STROKE_PRECISION, s.strokePrecision.name)
        .putBoolean(SettingsStore.KEY_RECOGNIZE_SHAPES, s.recognizeShapes)
        .putBoolean(SettingsStore.KEY_RECOGNIZE_ON_HOLD, s.recognizeOnHold)
        .putString(SettingsStore.KEY_SHAPE_CALIBRATION, s.shapeCalibration)
        .putBoolean(SettingsStore.KEY_DEFAULT_FIGURE_ASPECT_LOCK, s.defaultFigureAspectLock)
        .putBoolean(SettingsStore.KEY_SNAP_GRID, s.snapToGrid)
        .putBoolean(SettingsStore.KEY_SNAP_ROTATION, s.snapRotation)
        .putString(SettingsStore.KEY_GUIDE_KIND, s.guideKind.name)
        .putString(SettingsStore.KEY_GUIDE_POSE, GuidePoseCodec.toJson(s.guidePose))
    s.penWidths.forEachIndexed { i, w -> e.putFloat(SettingsStore.keyPenWidth(i), w) }
    s.highlighterWidths.forEachIndexed { i, w -> e.putFloat(SettingsStore.keyHighlighterWidth(i), w) }
    s.eraserWidths.forEachIndexed { i, w -> e.putFloat(SettingsStore.keyEraserWidth(i), w) }
    if (s.customColor == null) e.remove(SettingsStore.KEY_CUSTOM_COLOR)
    else e.putInt(SettingsStore.KEY_CUSTOM_COLOR, s.customColor)
    if (s.ringSlots == null) e.remove(SettingsStore.KEY_RING_SLOTS)
    else e.putString(SettingsStore.KEY_RING_SLOTS, s.ringSlots)
    writePaletteAndChromePrefs(e, s)
    writeLegacyCleanupAndTailPrefs(e, s)
    e.apply()
}

private fun writePaletteAndChromePrefs(e: SharedPreferences.Editor, s: AppSettings) {
    e.putString(SettingsStore.KEY_DEFAULT_TOOL, s.defaultTool.name)
        .putFloat(SettingsStore.KEY_MOMENTUM, s.momentum)
        .putString(SettingsStore.KEY_MOMENTUM_CURVE, s.momentumCurve.name)
        .putFloat(SettingsStore.KEY_PAN_SENSITIVITY, s.panSensitivity)
        .putString(SettingsStore.KEY_TOOLBAR_POSITION, s.toolbarPosition.name)
        .remove(SettingsStore.KEY_TOOLBAR_LAYOUT)
        .putFloat(SettingsStore.KEY_STEM_SATELLITE_OFFSET_X, s.stemSatelliteOffsetX)
        .putFloat(SettingsStore.KEY_STEM_SATELLITE_OFFSET_Y, s.stemSatelliteOffsetY)
        .putString(SettingsStore.KEY_PEN_COLORS, encodePenColors(s.penColors))
        .putString(SettingsStore.KEY_HIGHLIGHTER_COLORS, encodePenColors(s.highlighterColors))
        .putString(SettingsStore.KEY_PEN_FAVORITES, encodeFavorites(s.penFavorites))
        .putString(SettingsStore.KEY_HIGHLIGHTER_FAVORITES, encodeFavorites(s.highlighterFavorites))
        .putInt(SettingsStore.KEY_LAST_COLOR, s.lastColor)
        .putFloat(SettingsStore.KEY_LAST_WIDTH, s.lastWidth)
        .putInt(SettingsStore.KEY_HIGHLIGHTER_COLOR, s.highlighterColor)
        .putFloat(SettingsStore.KEY_HIGHLIGHTER_WIDTH, s.highlighterWidth)
        .putFloat(SettingsStore.KEY_ERASER_WIDTH, s.eraserWidth)
        .putFloat(SettingsStore.KEY_SHAPE_WIDTH, s.shapeWidth)
        .putInt(SettingsStore.KEY_DEFAULT_SHAPE_SLOT, s.defaultShapeSlot)
        .putInt(SettingsStore.KEY_TABLE_ROWS, s.tableRows)
        .putInt(SettingsStore.KEY_TABLE_COLS, s.tableCols)
        .putBoolean(SettingsStore.KEY_TABLE_HEADER, s.tableHeader)
        .putString(SettingsStore.KEY_TRIANGLE_KIND, s.triangleKind.name)
        .putFloat(SettingsStore.KEY_SCALENE_ANGLE_A, s.scaleneAngleA)
        .putFloat(SettingsStore.KEY_SCALENE_ANGLE_B, s.scaleneAngleB)
        .putFloat(SettingsStore.KEY_SCALENE_ANGLE_C, s.scaleneAngleC)
        .putString(SettingsStore.KEY_TRAPEZOID_KIND, s.trapezoidKind.name)
        .putFloat(SettingsStore.KEY_TRAPEZOID_ANGLE_A, s.trapezoidAngleA)
        .putFloat(SettingsStore.KEY_TRAPEZOID_ANGLE_B, s.trapezoidAngleB)
        .putInt(SettingsStore.KEY_POLYGON_SIDES, s.polygonSides)
        .putString(SettingsStore.KEY_SHAPE_ORDER, encodeToolNames(s.shapeOrder))
        .putString(SettingsStore.KEY_SHAPE_HIDDEN, encodeToolNames(s.shapeHidden))
        .putString(SettingsStore.KEY_TOOL_GROUPS, encodeToolGroupSelections(s.toolGroupSelections))
        .putString(SettingsStore.KEY_RAIL_ORDER, encodeRailIds(s.railOrder))
        .putString(SettingsStore.KEY_RAIL_HIDDEN, encodeRailIds(s.railHidden))
        .putBoolean(SettingsStore.KEY_RAIL_HIDDEN_MIGRATED, true)
        .putString(SettingsStore.KEY_TOP_BAR_ORDER, encodeTopBarIds(s.topBarOrder))
        .putBoolean(SettingsStore.KEY_TOP_BAR_ORDER_MIGRATED, true)
        .putBoolean(SettingsStore.KEY_TOP_BAR_DIVIDERS_SEEDED, true)
        .putString(SettingsStore.KEY_TOP_BAR_HIDDEN, encodeTopBarIds(s.topBarHidden))
        .putString(SettingsStore.KEY_AUDIO_FOLDER, s.audioFolderUri)
        .putBoolean(SettingsStore.KEY_SAVE_STANDALONE_AUDIO, s.saveStandaloneAudio)
        .putString(SettingsStore.KEY_THEME_MODE, s.themeMode.name)
        .putBoolean(SettingsStore.KEY_DYNAMIC_COLOR, s.dynamicColor)
        .putString(SettingsStore.KEY_TOOL_SHORTCUTS, encodeToolShortcuts(s.toolShortcutKeys))
        .putString(SettingsStore.KEY_COLOR_SHORTCUTS, encodeColorShortcuts(s.colorShortcutKeys))
}

private fun writeLegacyCleanupAndTailPrefs(e: SharedPreferences.Editor, s: AppSettings) {
    e.remove(SettingsStore.KEY_BLACK_PEN)
        .remove(SettingsStore.KEY_RED_PEN)
        .remove(SettingsStore.KEY_GREEN_PEN)
        .remove(SettingsStore.KEY_HIGHLIGHTER_SHORTCUT)
        .remove("recent_colors")
        .remove("fill_enabled")
        .remove("fill_alpha")
        .putString(SettingsStore.KEY_PRESETS, encodeToolPresets(s.presets))
        .putString(SettingsStore.KEY_PEN_PRESETS, encodePenPresets(s.penPresets))
        .putString(SettingsStore.KEY_SELECTED_PEN_PRESET, s.selectedPenPresetId)
        .putInt(SettingsStore.KEY_TEXT_IMPORT_LIMIT, s.textImportLimitMb)
        .putInt(SettingsStore.KEY_PDF_CACHE_LIMIT, s.pdfCacheLimitMb)
        .putString(SettingsStore.KEY_TWO_FINGER_TAP, s.twoFingerTapAction.name)
        .putString(SettingsStore.KEY_THREE_FINGER_TAP, s.threeFingerTapAction.name)
        .putBoolean(SettingsStore.KEY_TOUCH_DOUBLE_TAP_ENABLED, s.touchDoubleTapEnabled)
        .putString(GESTURE_VARIANTS_KEY, encodeGestureVariants(s.gestureVariants))
        .remove(SettingsStore.KEY_MULTI_FINGER_SHORTCUTS)
        .remove(SettingsStore.KEY_LIQUID_GLASS_ANIMATIONS)
        .remove(SettingsStore.KEY_LIQUID_GLASS_SHADERS)
        .remove(SettingsStore.KEY_PAGE_COUNTER_V)
        .remove(SettingsStore.KEY_PAGE_COUNTER_H)
        .putBoolean(SettingsStore.KEY_HAS_SEEN_ONBOARDING, s.hasSeenOnboarding)
        .putString(SettingsStore.KEY_FOCUS_BAR_SLOTS, encodeFocusBarSlotIds(s.focusBarSlots))
        .putString(SettingsStore.KEY_FOCUS_BAR_ANCHOR, s.focusBarAnchor)
}
