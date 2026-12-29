package com.mobixournal.desktop.glyphs

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.mobixournal.design.ChromeGlyph

/**
 * Dedicated desktop GTK-symbolic chrome icon set, decoupled from Android's Material-filled
 * `ChromeGlyphCatalogue`.
 */
internal enum class DesktopChromeGlyph {
    NEW,
    OPEN,
    SAVE,
    SAVE_AS,
    EXPORT,
    PORTABLE,
    RESTORE,
    PDF,
    PICTURE,
    GALLERY,
    CAMERA,
    PAGE_FORMAT,
    PAGE_BACKGROUND,
    PAGE_RANGE,
    MENU,
    MORE_HORIZ,
    SIDEBAR,
    BOOKMARK,
    UNDO,
    REDO,
    ASPECT_LOCK,
    ASPECT_UNLOCK,
    CLOSE,
    CHECK,
    INFO,
    WARNING,
    SEARCH,
    CLEAR,
    ADD,
    PLUS,
    MINUS,
    LOOP,
    TIMELINE,
    DESCRIPTION,
    LAYERS,
    EYE,
    EYE_OFF,
    LOCK,
    UNLOCK,
    CUT,
    COPY,
    PASTE,
    DUPLICATE,
    RECOLOUR,
    WIDTH,
    EDIT,
    DELETE,
    HIGHLIGHT,
    HIGHLIGHT_PEN,
    UNDERLINE,
    STRIKETHROUGH,
    BULLET_LIST,
    NUMBERED_LIST,
    LINE_SPACING,
    CLEAR_FORMATTING,
    ALIGN_LEFT,
    ALIGN_H_CENTRE,
    ALIGN_RIGHT,
    ALIGN_JUSTIFY,
    ALIGN_TOP,
    ALIGN_V_MIDDLE,
    ALIGN_BOTTOM,
    DISTRIBUTE_H,
    DISTRIBUTE_V,
    CHEVRON_UP,
    CHEVRON_DOWN,
    CHEVRON_LEFT,
    CHEVRON_RIGHT,
    ARROW_UP,
    ARROW_DOWN,
    FIT_WIDTH,
    FIT_PAGE,
    ZOOM_IN,
    ZOOM_OUT,
    MOVE,
    DRAG_HANDLE,
    SETTINGS,
    SWAP_VERT,
    SWAP_HORIZ,
    EYEDROPPER,
    SNAP,
    MOVE_TO_START,
    MOVE_TO_END,
    INSERT_BEFORE,
    INSERT_AFTER,
    MOVE_TO_PANE,
    MIRROR_PANE,
    BEAUTIFY,
    EXPAND,
    FULLSCREEN,
    FULLSCREEN_EXIT,
    SPLIT_VIEW,
    GRID_VIEW,
    LIST_VIEW,
    MERGE_DOWN,
    MIC,
    RECORD,
    PLAY,
    PAUSE,
    STOP,
    VOLUME,
    GITHUB,
}

private val desktopChromeArtMap: Map<DesktopChromeGlyph, DesktopGlyphArt> by lazy {
    buildChromeArtFileAndMedia() + buildChromeArtEditAndLayout()
}

internal fun desktopChromeGlyphArt(glyph: DesktopChromeGlyph): DesktopGlyphArt =
    desktopChromeArtMap.getValue(glyph)

internal fun DrawScope.drawDesktopChromeGlyph(glyph: DesktopChromeGlyph, color: Color) {
    drawDesktopGlyphArt(desktopChromeGlyphArt(glyph), color)
}

/** Exhaustive bridge for legacy desktop call sites referencing the [ChromeGlyph] enum name. */
internal fun ChromeGlyph.toDesktopChromeGlyph(): DesktopChromeGlyph = when (this) {
    ChromeGlyph.NEW -> DesktopChromeGlyph.NEW
    ChromeGlyph.OPEN -> DesktopChromeGlyph.OPEN
    ChromeGlyph.SAVE -> DesktopChromeGlyph.SAVE
    ChromeGlyph.SAVE_AS -> DesktopChromeGlyph.SAVE_AS
    ChromeGlyph.EXPORT -> DesktopChromeGlyph.EXPORT
    ChromeGlyph.RESTORE -> DesktopChromeGlyph.RESTORE
    ChromeGlyph.PDF -> DesktopChromeGlyph.PDF
    ChromeGlyph.PICTURE -> DesktopChromeGlyph.PICTURE
    ChromeGlyph.GALLERY -> DesktopChromeGlyph.GALLERY
    ChromeGlyph.CAMERA -> DesktopChromeGlyph.CAMERA
    ChromeGlyph.PAGE_FORMAT -> DesktopChromeGlyph.PAGE_FORMAT
    ChromeGlyph.PAGE_BACKGROUND -> DesktopChromeGlyph.PAGE_BACKGROUND
    ChromeGlyph.PAGE_RANGE -> DesktopChromeGlyph.PAGE_RANGE
    ChromeGlyph.MENU -> DesktopChromeGlyph.MENU
    ChromeGlyph.MORE_HORIZ -> DesktopChromeGlyph.MORE_HORIZ
    ChromeGlyph.BOOKMARK -> DesktopChromeGlyph.BOOKMARK
    ChromeGlyph.UNDO -> DesktopChromeGlyph.UNDO
    ChromeGlyph.ASPECT_LOCK -> DesktopChromeGlyph.ASPECT_LOCK
    ChromeGlyph.ASPECT_UNLOCK -> DesktopChromeGlyph.ASPECT_UNLOCK
    ChromeGlyph.REDO -> DesktopChromeGlyph.REDO
    ChromeGlyph.CLOSE -> DesktopChromeGlyph.CLOSE
    ChromeGlyph.CHECK -> DesktopChromeGlyph.CHECK
    ChromeGlyph.INFO -> DesktopChromeGlyph.INFO
    ChromeGlyph.SEARCH -> DesktopChromeGlyph.SEARCH
    ChromeGlyph.ADD -> DesktopChromeGlyph.ADD
    ChromeGlyph.MINUS -> DesktopChromeGlyph.MINUS
    ChromeGlyph.LOOP -> DesktopChromeGlyph.LOOP
    ChromeGlyph.TIMELINE -> DesktopChromeGlyph.TIMELINE
    ChromeGlyph.DESCRIPTION -> DesktopChromeGlyph.DESCRIPTION
    ChromeGlyph.LAYERS -> DesktopChromeGlyph.LAYERS
    ChromeGlyph.VISIBILITY -> DesktopChromeGlyph.EYE
    ChromeGlyph.VISIBILITY_OFF -> DesktopChromeGlyph.EYE_OFF
    ChromeGlyph.CUT -> DesktopChromeGlyph.CUT
    ChromeGlyph.COPY -> DesktopChromeGlyph.COPY
    ChromeGlyph.PASTE -> DesktopChromeGlyph.PASTE
    ChromeGlyph.DUPLICATE -> DesktopChromeGlyph.DUPLICATE
    ChromeGlyph.RECOLOUR -> DesktopChromeGlyph.RECOLOUR
    ChromeGlyph.WIDTH -> DesktopChromeGlyph.WIDTH
    ChromeGlyph.EDIT -> DesktopChromeGlyph.EDIT
    ChromeGlyph.DELETE -> DesktopChromeGlyph.DELETE
    ChromeGlyph.HIGHLIGHT -> DesktopChromeGlyph.HIGHLIGHT
    ChromeGlyph.UNDERLINE -> DesktopChromeGlyph.UNDERLINE
    ChromeGlyph.STRIKETHROUGH -> DesktopChromeGlyph.STRIKETHROUGH
    ChromeGlyph.ALIGN_LEFT -> DesktopChromeGlyph.ALIGN_LEFT
    ChromeGlyph.ALIGN_H_CENTRE -> DesktopChromeGlyph.ALIGN_H_CENTRE
    ChromeGlyph.ALIGN_RIGHT -> DesktopChromeGlyph.ALIGN_RIGHT
    ChromeGlyph.ALIGN_TOP -> DesktopChromeGlyph.ALIGN_TOP
    ChromeGlyph.ALIGN_V_MIDDLE -> DesktopChromeGlyph.ALIGN_V_MIDDLE
    ChromeGlyph.ALIGN_BOTTOM -> DesktopChromeGlyph.ALIGN_BOTTOM
    ChromeGlyph.DISTRIBUTE_H -> DesktopChromeGlyph.DISTRIBUTE_H
    ChromeGlyph.DISTRIBUTE_V -> DesktopChromeGlyph.DISTRIBUTE_V
    ChromeGlyph.CHEVRON_UP -> DesktopChromeGlyph.CHEVRON_UP
    ChromeGlyph.CHEVRON_DOWN -> DesktopChromeGlyph.CHEVRON_DOWN
    ChromeGlyph.CHEVRON_RIGHT -> DesktopChromeGlyph.CHEVRON_RIGHT
    ChromeGlyph.MOVE -> DesktopChromeGlyph.MOVE
    ChromeGlyph.DRAG_HANDLE -> DesktopChromeGlyph.DRAG_HANDLE
    ChromeGlyph.SETTINGS -> DesktopChromeGlyph.SETTINGS
    ChromeGlyph.SWAP_VERT -> DesktopChromeGlyph.SWAP_VERT
    ChromeGlyph.SWAP_HORIZ -> DesktopChromeGlyph.SWAP_HORIZ
    ChromeGlyph.EYEDROPPER -> DesktopChromeGlyph.EYEDROPPER
    ChromeGlyph.MOVE_TO_START -> DesktopChromeGlyph.MOVE_TO_START
    ChromeGlyph.MOVE_TO_END -> DesktopChromeGlyph.MOVE_TO_END
    ChromeGlyph.INSERT_BEFORE -> DesktopChromeGlyph.INSERT_BEFORE
    ChromeGlyph.INSERT_AFTER -> DesktopChromeGlyph.INSERT_AFTER
    ChromeGlyph.MOVE_TO_PANE -> DesktopChromeGlyph.MOVE_TO_PANE
    ChromeGlyph.MIRROR_PANE -> DesktopChromeGlyph.MIRROR_PANE
    ChromeGlyph.BEAUTIFY -> DesktopChromeGlyph.BEAUTIFY
    ChromeGlyph.GITHUB -> DesktopChromeGlyph.GITHUB
}
