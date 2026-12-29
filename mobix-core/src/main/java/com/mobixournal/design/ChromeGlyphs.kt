package com.mobixournal.design

/**
 * The **chrome's** glyphs — the one catalogue both shells draw their commands from, as path data on the
 * 24-unit grid.
 *
 * The chrome is everything that is not a tool face: the file commands, undo/redo, the overflow button,
 * and the marks that act on a selection, a tab, a layer or a panel (cut, copy, the align family, the
 * close and add marks, the layer eye). It used to be **two** sets — the phone drawing Material's outlined
 * icons, the window drawing its own monoline art — and a product shown on two screens cannot afford
 * "nearly": put the phone beside the PC and the same command wore two different pictures. So the art has
 * one home, here, expressed as plain data with no Compose in it.
 *
 * Two adapters consume it, and nothing else may:
 * - the tablet builds an `ImageVector` from the same string (`ChromeGlyphIcons.kt`, `app`);
 * - the window fills a `Path` parsed from it (`SvgPath.kt`, `desktop`).
 *
 * The paths are the `d` strings Material publishes, **transcribed from the phone's own vectors** rather
 * than retyped: a small generator reads `Icons.Outlined.*` and prints these strings, so a glyph cannot
 * drift into an artist's near-version of itself. The one exception is [ChromeGlyph.GITHUB] — no Material
 * icon names that service, so the brand's own published path is transcribed instead, on the same grid.
 *
 * They are **filled** shapes, not strokes: Material's outlined icons are solid areas with their holes
 * wound the other way, which is why a shell fills them rather than stroking them. No colour is named
 * here: the ink arrives from the shell's theme (`docs/interface-contract.md` §4).
 */
enum class ChromeGlyph {
    /** A new note: a page with a plus — the tablet's `NoteAdd`. */
    NEW,

    /** Open: a page with the corner turning over — the tablet's `FileOpen`. */
    OPEN,

    /** The floppy the tablet's Save wears. */
    SAVE,

    /** The same floppy with a pen over it: Save As. */
    SAVE_AS,

    /**
     * An arrow leaving a tray: **Export As**, the menu's one command that writes a file *out* of the
     * notebook. Deliberately not the floppy family — an export is not a save, and the two commands sat
     * side by side wearing the same picture.
     */
    EXPORT,

    /**
     * A clock with its hand turned back: a session the last run left open, offered back to the reader.
     *
     * It marks both halves of one idea — the *Restore last session* door on the entry screen and the
     * badge on a card that door would bring back — so one picture means one thing on both shells.
     */
    RESTORE,

    /** A sheet of text: Picture as PDF. */
    PDF,

    /** The framed picture: the image and page-raster pictures. */
    PICTURE,

    /** The photo library: the Image menu's first choice, picking an existing picture. */
    GALLERY,

    /** The camera: the Image menu's second choice, taking a new photo. */
    CAMERA,

    /**
     * The sheet's proportions: the **Page format** row, which sets how big a page is.
     *
     * It is a catalogue entry rather than a Material icon so the window can draw the same picture when
     * its page menu wears one — the tablet's `Icons.Outlined.AspectRatio` transcribed, not redrawn.
     */
    PAGE_FORMAT,

    /**
     * The paper under the ink: the **Page background** row — ruling, spacing, stationery.
     *
     * The tablet's `Icons.Outlined.GridOn`, in the same catalogue as [PAGE_FORMAT] and every other
     * mark, so the two page questions are answered by one set of pictures on both shells.
     */
    PAGE_BACKGROUND,

    /**
     * The gear with a sheet in its hub: the **Manage pages** door, whose typed range moves or removes a
     * run of pages in one undoable step.
     *
     * A blend of two marks rather than a third of its own: the teeth are [SETTINGS]'s path exactly, and the
     * hub is [DESCRIPTION]'s sheet, scaled down and reversed so it cuts the gear's centre, its two rules
     * kept. The command asks something of the whole page list rather than of the page in view, so it wears
     * the gear a setting wears with a page at its middle.
     */
    PAGE_RANGE,

    /** The three lines of the overflow button. */
    MENU,

    /** Three dots: actions belonging to one row, rather than the application menu. */
    MORE_HORIZ,

    /** A ribbon marking a place in the document. */
    BOOKMARK,

    /** The turn that takes a step back. */
    UNDO,

    /** Locked proportion toggle for selection resizing: resize arrows around a closed padlock. */
    ASPECT_LOCK,

    /** Unlocked proportion toggle for selection resizing: resize arrows around an open padlock. */
    ASPECT_UNLOCK,

    /** And its mirror. */
    REDO,

    /** Dismiss: the tab's own close, a panel's, a card's. */
    CLOSE,

    /** The checked state of a property checkbox, using Material's shared check silhouette. */
    CHECK,

    /** Opens information about the current choice. */
    INFO,

    /** Find: the header's search field, and the results it lists. */
    SEARCH,

    /** Add: a new page in the strip, a colour in the palette, a row in a lane. */
    ADD,

    /**
     * Take away: the minus half of a stepper — the Pages menu's quick sizes are its first reader.
     *
     * The tablet's `Icons.Outlined.Remove` transcribed like every other mark here, so the window steps a
     * page down with the phone's own picture rather than a line it drew beside it.
     */
    MINUS,

    /** Circular arrows: close or open a spline loop (`Icons.Outlined.Loop`). */
    LOOP,

    /** Connected nodes: toggle smooth or sharp corner on a spline knot (`Icons.Outlined.Timeline`). */
    TIMELINE,

    /** A sheet of ruled text: the tablet's **Pages** section, the menu of what a page can be. */
    DESCRIPTION,

    /**
     * Stacked sheets: the **Layers** door, which stands to the right of Pages on both shells.
     *
     * The tablet's `Icons.Outlined.Layers` transcribed, so the window draws the phone's own picture of
     * the page's stack rather than a second stack of its own.
     */
    LAYERS,

    /** The layer eye, open. */
    VISIBILITY,

    /** The layer eye, struck through. */
    VISIBILITY_OFF,

    /** Scissors: two blades crossing over a pair of rings. */
    CUT,

    /** Two sheets, one behind the other. */
    COPY,

    /** A clipboard with its clip. */
    PASTE,

    /** A sheet with a plus: the selection, again. */
    DUPLICATE,

    /** The painter's palette: recolour the selection. */
    RECOLOUR,

    /** Four bars of different heights: the stroke's width. */
    WIDTH,

    /** The pencil: edit a living element. */
    EDIT,

    /** The bin: delete the selection. */
    DELETE,

    /** Highlighter marker: highlight selected text. */
    HIGHLIGHT,

    /** Underlined letter: underline selected text. */
    UNDERLINE,

    /** Struck-through letter: strikethrough selected text. */
    STRIKETHROUGH,

    /** Four lines flush left, with a rule down the left edge. */
    ALIGN_LEFT,

    /** The same lines centred. */
    ALIGN_H_CENTRE,

    /** And flush right. */
    ALIGN_RIGHT,

    /** An arrow up against a rule: align to the top. */
    ALIGN_TOP,

    /** The arrow between two arrows: align to the vertical middle. */
    ALIGN_V_MIDDLE,

    /** The arrow down against a rule: align to the bottom. */
    ALIGN_BOTTOM,

    /** Equal gaps left and right: distribute horizontally. */
    DISTRIBUTE_H,

    /** Equal gaps above and below: distribute vertically. */
    DISTRIBUTE_V,

    /** A chevron up: move this row one place earlier. */
    CHEVRON_UP,

    /** And down: one place later. */
    CHEVRON_DOWN,

    /** A collapsed outline branch points into its children. */
    CHEVRON_RIGHT,

    /** Four-way arrows: move an element or floating text box on the canvas (Material's `OpenWith`). */
    MOVE,

    /**
     * The grip a row is carried by — the Toolbar section's tool slots, dragged into a new order.
     *
     * Material's `drag_handle`: two bars, the same picture the phone's `Icons.Outlined.DragHandle`
     * draws, so a reorder reads as one gesture on both shells.
     */
    DRAG_HANDLE,

    /**
     * The gear: the window's Settings, and the tablet's — the menu row that opens the page of controls.
     *
     * It is the one mark the two shells used to answer differently (the phone took Material's `Settings`,
     * the window had no glyph for the row at all); the catalogue is the same picture on both.
     */
    SETTINGS,

    /** Two vertical arrows: swap or move a selection of pages. */
    SWAP_VERT,

    /** Two horizontal arrows: swap width and height. */
    SWAP_HORIZ,

    /** A pipette: sample a colour from the page. */
    EYEDROPPER,

    /** Left arrow into a start bar: place pages at the start of the document. */
    MOVE_TO_START,

    /** Right arrow into an end bar: place pages at the end of the document. */
    MOVE_TO_END,

    /** Arrow pointing before a page sheet: place pages before a target page. */
    INSERT_BEFORE,

    /** Arrow pointing after a page sheet: place pages after a target page. */
    INSERT_AFTER,

    /** Split panes with a one-way arrow moving a tab into the target pane (mirror horizontally for pane 1). */
    MOVE_TO_PANE,

    /** A mirror view: two panes side by side. */
    MIRROR_PANE,

    /** Magic wand with sparkles: retroactive batch shape beautification (`Icons.Outlined.AutoFixHigh`). */
    BEAUTIFY,

    /**
     * The repository's own mark: the project's page, as one compact door (the About page's GitHub button).
     *
     * It is the **one** mark here that Material does not publish, because no Material icon names GitHub.
     * The octocat's own published path is transcribed on the same 24-unit grid, so the button is the same
     * picture on the tablet and in the window instead of a brand drawn twice by hand.
     */
    GITHUB,
}

/** The catalogue: one glyph, its path data. */
object ChromeGlyphCatalogue {

    /** The `d` of [glyph], on the 24-unit grid — the shape Material publishes for that command. */
    fun path(glyph: ChromeGlyph): String = when (glyph) {
        ChromeGlyph.NEW ->
            "M13 11h-2v3H8v2h3v3h2v-3h3v-2h-3zm1-9H6c-1.1 0-2 .9-2 2v16c0 1.1.89 2 1.99 2H18c1.1 0 " +
                "2-.9 2-2V8l-6-6zm4 18H6V4h7v5h5v11z"
        ChromeGlyph.OPEN ->
            "M15 22H6c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h8l6 6v6h-2V9h-5V4H6v16h9v2zm4-.34v-2.24l2.95 " +
                "2.95 1.41-1.41L20.41 18h2.24v-2H17v5.66h2z"
        ChromeGlyph.SAVE ->
            "M17 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14c1.1 0 2-.9 2-2V7l-4-4zm2 16H5V5h11.17L19 " +
                "7.83V19zm-7-7c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3zM6 6h9v4H6z"
        ChromeGlyph.SAVE_AS ->
            "M21 12.4V7l-4-4H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h7.4l2-2H5V5h11.17L19 7.83v6.57l2-2zM15 " +
                "15c0 1.66-1.34 3-3 3s-3-1.34-3-3 1.34-3 3-3 3 1.34 3 3zM6 6h9v4H6V6zm13.99 10.25 " +
                "1.77 1.77L16.77 23H15v-1.77l4.99-4.98zm3.26.26-.85.85-1.77-1.77.85-.85c.2-.2.51-.2.71 " +
                "0l1.06 1.06c.2.2.2.52 0 .71z"
        ChromeGlyph.EXPORT ->
            "M16 5l-1.42 1.42-1.59-1.59V16h-2V4.83L9.42 6.42 8 5l4-4 4 4zm4 5v11c0 1.1-.9 2-2 2H6c-1.1 " +
                "0-2-.9-2-2V10c0-1.1.9-2 2-2h3v2H6v11h12V10h-3V8h3c1.1 0 2 .9 2 2z"
        ChromeGlyph.PDF ->
            "M20 2H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm0 " +
                "14H8V4h12v12zm-16-10H2v14c0 1.1.9 2 2 2h14v-2H4V6zm12 6V9c0-.55-.45-1-1-1h-2v5h2c.55 0 " +
                "1-.45 1-1zm-2-3h1v3h-1V9zm4 2h1v-1h-1V9h1V8h-2v5h1zm-8 0h1c.55 0 1-.45 1-1V9c0-.55-.45-1-1-1H9v5h1v-2zm0-2h1v1h-1V9z"
        ChromeGlyph.PICTURE ->
            "M19 5v14H5V5h14m0-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-4.86 " +
                "8.86-3 3.87L9 13.14 6 17h12l-3.86-5.14z"
        ChromeGlyph.GALLERY ->
            "M20 4v12H8V4h12m0-2H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-8.5 " +
                "9.67l1.69 2.26 2.48-3.1L19 15H9l2.5-3.33zM2 6v14c0 1.1.9 2 2 2h14v-2H4V6H2z"
        ChromeGlyph.CAMERA ->
            "M14.12 4l1.83 2H20v12H4V6h4.05l1.83-2h4.24M15 2H9L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 " +
                "2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2zm-3 7c1.65 0 3 1.35 3 3s-1.35 " +
                "3-3 3-3-1.35-3-3 1.35-3 3-3m0-2c-2.76 0-5 2.24-5 5s2.24 5 5 5 5-2.24 5-5-2.24-5-5-5z"
        ChromeGlyph.PAGE_FORMAT ->
            "M19 12h-2v3h-3v2h5v-5zM7 9h3V7H5v5h2V9zm14-6H3c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h18c1.1 0 " +
                "2-.9 2-2V5c0-1.1-.9-2-2-2zm0 16.01H3V4.99h18v14.02z"
        ChromeGlyph.PAGE_BACKGROUND ->
            "M20 2H4c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM8 20H4v-4h4v4z" +
                "m0-6H4v-4h4v4zm0-6H4V4h4v4zm6 12h-4v-4h4v4zm0-6h-4v-4h4v4zm0-6h-4V4h4v4zm6 12h-4v-4h4v4z" +
                "m0-6h-4v-4h4v4zm0-6h-4V4h4v4z"
        // The gear's teeth are SETTINGS' own path, verbatim, with its circular hub cut off: everything up to
        // that hub is one closed subpath. The sheet in the middle is DESCRIPTION's page silhouette, scaled
        // 0.46 about the grid's centre and wound the other way so it cuts a hole, with its two rules kept at
        // the same scale — the two marks blended, not redrawn.
        ChromeGlyph.PAGE_RANGE ->
            "M19.14 12.94c0.04-0.3 0.06-0.61 0.06-0.94 0-0.32-0.02-0.64-0.07-0.94l2.03-1.58" +
                "c0.18-0.14 0.23-0.41 0.12-0.61l-1.92-3.32c-0.12-0.22-0.37-0.29-0.59-0.22l-2.39 0.96" +
                "c-0.5-0.38-1.03-0.7-1.62-0.94L14.4 2.81c-0.04-0.24-0.24-0.41-0.48-0.41h-3.84" +
                "c-0.24 0-0.43 0.17-0.47 0.41L9.25 5.35C8.66 5.59 8.12 5.92 7.63 6.29L5.24 5.33" +
                "c-0.22-0.08-0.47 0-0.59 0.22L2.74 8.87c-0.12 0.21-0.08 0.47 0.12 0.61l2.03 1.58" +
                "C4.84 11.36 4.8 11.69 4.8 12s0.02 0.64 0.07 0.94l-2.03 1.58c-0.18 0.14-0.23 0.41-0.12 0.61" +
                "l1.92 3.32c0.12 0.22 0.37 0.29 0.59 0.22l2.39-0.96c0.5 0.38 1.03 0.7 1.62 0.94l0.36 2.54" +
                "c0.05 0.24 0.24 0.41 0.48 0.41h3.84c0.24 0 0.44-0.17 0.47-0.41l0.36-2.54" +
                "c0.59-0.24 1.13-0.56 1.62-0.94l2.39 0.96c0.22 0.08 0.47 0 0.59-0.22l1.92-3.32" +
                "c0.12-0.22 0.07-0.47-0.12-0.61l-2.01-1.58z" +
                "M12.92 7.4L15.68 10.16L15.68 15.68C15.68 16.19 14.79 16.6 14.76 16.6L9.24 16.6" +
                "C8.73 16.6 8.32 16.19 8.32 15.68L8.32 8.32C8.32 7.81 8.73 7.4 9.24 7.4Z" +
                "M10.16 13.84h3.68v0.92h-3.68ZM10.16 11.52h3.68v0.92h-3.68Z"
        ChromeGlyph.MORE_HORIZ -> "M6 10a2 2 0 1 0 0 4a2 2 0 0 0 0-4zm6 0a2 2 0 1 0 0 4a2 2 0 0 0 0-4zm6 0a2 2 0 1 0 0 4a2 2 0 0 0 0-4z"
        ChromeGlyph.MENU -> "M3 18h18v-2H3v2zm0-5h18v-2H3v2zm0-7v2h18V6H3z"
        ChromeGlyph.UNDO ->
            "M12.5 8c-2.65 0-5.05.99-6.9 2.6L2 7v9h9l-3.62-3.62c1.39-1.16 3.16-1.88 5.12-1.88 3.54 0 " +
                "6.55 2.31 7.6 5.5l2.37-.78C21.08 11.03 17.15 8 12.5 8z"
        ChromeGlyph.REDO ->
            "M18.4 10.6C16.55 8.99 14.15 8 11.5 8c-4.65 0-8.58 3.03-9.96 7.22L3.9 16a8.002 8.002 0 0 " +
                "1 7.6-5.5c1.95 0 3.73.72 5.12 1.88L13 16h9V7l-3.6 3.6z"
        ChromeGlyph.CLOSE ->
            "M19 6.41L17.59 5L12 10.59L6.41 5L5 6.41L10.59 12L5 17.59L6.41 19L12 13.41L17.59 19L19 17.59L13.41 12L19 6.41Z"
        ChromeGlyph.CHECK -> "M9 16.17L4.83 12L3.41 13.41L9 19L21 7L19.59 5.59Z"
        ChromeGlyph.ADD -> "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2Z"
        ChromeGlyph.MINUS -> "M19 13H5v-2h14v2Z"
        ChromeGlyph.LOOP ->
            "M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46C19.54 15.03 20 " +
                "13.57 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 " +
                "7.74C4.46 8.97 4 10.43 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z"
        ChromeGlyph.TIMELINE ->
            "M23 8c0 1.1-.9 2-2 2-.18 0-.35-.02-.51-.07l-3.56 3.55c.05.16.07.34.07.52 0 1.1-.9 " +
                "2-2 2s-2-.9-2-2c0-.18.02-.36.07-.52l-2.55-2.55c-.16.05-.34.07-.52.07s-.36-.02-.52" +
                "-.07l-4.55 4.56c.05.16.07.33.07.51 0 1.1-.9 2-2 2s-2-.9-2-2 .9-2 2-2c.18 0 .35.02" +
                ".51.07l4.56-4.55C8.02 9.36 8 9.18 8 9c0-1.1.9-2 2-2s2 .9 2 2c0 .18-.02.36-.07.52" +
                "l2.55 2.55c.16-.05.34-.07.52-.07s.36.02.52.07l3.55-3.56C19.02 8.35 19 8.18 19 8c0" +
                "-1.1.9-2 2-2s2 .9 2 2z"
        ChromeGlyph.SEARCH ->
            "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 " +
                "5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 " +
                "0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"
        ChromeGlyph.DESCRIPTION ->
            "M8 16h8v2L8 18ZM8 12h8v2L8 14ZM14 2L6 2c-1.1 0 -2 0.9 -2 2v16c0 1.1 0.89 2 1.99 2L18 " +
                "22c1.1 0 2 -0.9 2 -2L20 8l-6 -6ZM18 20L6 20L6 4h7v5h5v11Z"
        ChromeGlyph.LAYERS ->
            "M11.99 18.54l-7.37-5.73L3 14.07l9 7 9-7-1.63-1.27-7.38 5.74zM12 16l7.36-5.73L21 9l-9-7-9 " +
                "7 1.63 1.27L12 16z"
        ChromeGlyph.VISIBILITY ->
            "M12 6c3.79 0 7.17 2.13 8.82 5.5C19.17 14.87 15.79 17 12 17s-7.17 -2.13 -8.82 -5.5C4.83 " +
                "8.13 8.21 6 12 6m0 -2C7 4 2.73 7.11 1 11.5C2.73 15.89 7 19 12 19s9.27 -3.11 11 " +
                "-7.5C21.27 7.11 17 4 12 4ZM12 9c1.38 0 2.5 1.12 2.5 2.5S13.38 14 12 14s-2.5 -1.12 -2.5 " +
                "-2.5S10.62 9 12 9m0 -2c-2.48 0 -4.5 2.02 -4.5 4.5S9.52 16 12 16s4.5 -2.02 4.5 -4.5S14.48 7 12 7Z"
        ChromeGlyph.VISIBILITY_OFF ->
            "M12 6c3.79 0 7.17 2.13 8.82 5.5c-0.59 1.22 -1.42 2.27 -2.41 3.12l1.41 1.41c1.39 -1.23 " +
                "2.49 -2.77 3.18 -4.53C21.27 7.11 17 4 12 4c-1.27 0 -2.49 0.2 -3.64 0.57l1.65 " +
                "1.65C10.66 6.09 11.32 6 12 6ZM10.93 7.14L13 9.21c0.57 0.25 1.03 0.71 1.28 1.28l2.07 " +
                "2.07c0.08 -0.34 0.14 -0.7 0.14 -1.07C16.5 9.01 14.48 7 12 7c-0.37 0 -0.72 0.05 -1.07 " +
                "0.14ZM2.01 3.87l2.68 2.68C3.06 7.83 1.77 9.53 1 11.5C2.73 15.89 7 19 12 19c1.52 0 " +
                "2.98 -0.29 4.32 -0.82l3.42 3.42l1.41 -1.41L3.42 2.45L2.01 3.87ZM9.51 11.37l2.61 " +
                "2.61c-0.04 0.01 -0.08 0.02 -0.12 0.02c-1.38 0 -2.5 -1.12 -2.5 -2.5c0 -0.05 0.01 -0.08 " +
                "0.01 -0.13ZM6.11 7.97l1.75 1.75c-0.23 0.55 -0.36 1.15 -0.36 1.78c0 2.48 2.02 4.5 4.5 " +
                "4.5c0.63 0 1.23 -0.13 1.77 -0.36l0.98 0.98c-0.88 0.24 -1.8 0.38 -2.75 0.38c-3.79 0 " +
                "-7.17 -2.13 -8.82 -5.5c0.7 -1.43 1.72 -2.61 2.93 -3.53Z"
        ChromeGlyph.CUT ->
            "M9.64 7.64c0.23 -0.5 0.36 -1.05 0.36 -1.64c0 -2.21 -1.79 -4 -4 -4S2 3.79 2 6s1.79 4 4 " +
                "4c0.59 0 1.14 -0.13 1.64 -0.36L10 12l-2.36 2.36C7.14 14.13 6.59 14 6 14c-2.21 0 -4 " +
                "1.79 -4 4s1.79 4 4 4s4 -1.79 4 -4c0 -0.59 -0.13 -1.14 -0.36 -1.64L12 14l7 7h3v-1L9.64 " +
                "7.64ZM6 8c-1.1 0 -2 -0.89 -2 -2s0.9 -2 2 -2s2 0.89 2 2s-0.9 2 -2 2ZM6 20c-1.1 0 -2 " +
                "-0.89 -2 -2s0.9 -2 2 -2s2 0.89 2 2s-0.9 2 -2 2ZM12 12.5c-0.28 0 -0.5 -0.22 -0.5 -0.5s0.22 " +
                "-0.5 0.5 -0.5s0.5 0.22 0.5 0.5s-0.22 0.5 -0.5 0.5ZM19 3l-6 6l2 2l7 -7L22 3h-3Z"
        ChromeGlyph.COPY ->
            "M16 1L4 1c-1.1 0 -2 0.9 -2 2v14h2L4 3h12L16 1ZM19 5L8 5c-1.1 0 -2 0.9 -2 2v14c0 1.1 0.9 " +
                "2 2 2h11c1.1 0 2 -0.9 2 -2L21 7c0 -1.1 -0.9 -2 -2 -2ZM19 21L8 21L8 7h11v14Z"
        ChromeGlyph.PASTE ->
            "M19 2h-4.18C14.4 0.84 13.3 0 12 0S9.6 0.84 9.18 2L5 2c-1.1 0 -2 0.9 -2 2v16c0 1.1 0.9 " +
                "2 2 2h14c1.1 0 2 -0.9 2 -2L21 4c0 -1.1 -0.9 -2 -2 -2ZM12 2c0.55 0 1 0.45 1 1s-0.45 1 -1 " +
                "1s-1 -0.45 -1 -1s0.45 -1 1 -1ZM19 20L5 20L5 4h2v3h10L17 4h2v16Z"
        ChromeGlyph.DUPLICATE ->
            "M4 6L2 6v14c0 1.1 0.9 2 2 2h14v-2L4 20L4 6ZM20 2L8 2c-1.1 0 -2 0.9 -2 2v12c0 1.1 0.9 2 " +
                "2 2h12c1.1 0 2 -0.9 2 -2L22 4c0 -1.1 -0.9 -2 -2 -2ZM20 16L8 16L8 4h12v12ZM13 14h2v-3h3L18 " +
                "9h-3L15 6h-2v3h-3v2h3Z"
        ChromeGlyph.RECOLOUR ->
            "M12 22C6.49 22 2 17.51 2 12S6.49 2 12 2s10 4.04 10 9c0 3.31 -2.69 6 -6 6h-1.77c-0.28 0 " +
                "-0.5 0.22 -0.5 0.5c0 0.12 0.05 0.23 0.13 0.33c0.41 0.47 0.64 1.06 0.64 " +
                "1.67C14.5 20.88 13.38 22 12 22ZM12 4c-4.41 0 -8 3.59 -8 8s3.59 8 8 8c0.28 0 0.5 -0.22 " +
                "0.5 -0.5c0 -0.16 -0.08 -0.28 -0.14 -0.35c-0.41 -0.46 -0.63 -1.05 -0.63 -1.65c0 -1.38 " +
                "1.12 -2.5 2.5 -2.5H16c2.21 0 4 -1.79 4 -4C20 7.14 16.41 4 12 4ZM6.5 11.5m-1.5 0a1.5 1.5 " +
                "0 1 1 3 0a1.5 1.5 0 1 1 -3 0M9.5 7.5m-1.5 0a1.5 1.5 0 1 1 3 0a1.5 1.5 0 1 1 -3 0M14.5 " +
                "7.5m-1.5 0a1.5 1.5 0 1 1 3 0a1.5 1.5 0 1 1 -3 0M17.5 11.5m-1.5 0a1.5 1.5 0 1 1 3 0a1.5 " +
                "1.5 0 1 1 -3 0"
        ChromeGlyph.WIDTH -> "M3 17h18v-2L3 15v2ZM3 20h18v-1L3 19v1ZM3 13h18v-3L3 10v3ZM3 4v4h18L21 4L3 4Z"
        ChromeGlyph.EDIT ->
            "M14.06 9.02l0.92 0.92L5.92 19L5 19v-0.92l9.06 -9.06M17.66 3c-0.25 0 -0.51 0.1 -0.7 " +
                "0.29l-1.83 1.83l3.75 3.75l1.83 -1.83c0.39 -0.39 0.39 -1.02 0 -1.41l-2.34 -2.34c-0.2 -0.2 " +
                "-0.45 -0.29 -0.71 -0.29ZM14.06 6.19L3 17.25L3 21h3.75L17.81 9.94l-3.75 -3.75Z"
        ChromeGlyph.DELETE ->
            "M16 9v10H8V9h8m-1.5 -6h-5l-1 1H5v2h14V4h-3.5l-1 -1ZM18 7H6v12c0 1.1 0.9 2 2 2h8c1.1 0 " +
                "2 -0.9 2 -2V7Z"
        ChromeGlyph.HIGHLIGHT ->
            "M6 14l3 3v5h6v-5l3-3V9H6v5zm2-3h8v2.17l-3 3V20h-2v-3.83l-3-3V11zm3-9h2v3h-2V2z" +
                "M3.5 5.88l1.41-1.41 2.12 2.12-1.41 1.42L3.5 5.88zm13.46.71l2.12-2.12 1.41 1.41" +
                "L18.37 8l-1.41-1.41z"
        ChromeGlyph.UNDERLINE ->
            "M12 17c3.31 0 6-2.69 6-6V3h-2.5v8c0 1.93-1.57 3.5-3.5 3.5S8.5 12.93 8.5 11V3H6v8" +
                "c0 3.31 2.69 6 6 6zm-7 2v2h14v-2H5z"
        ChromeGlyph.STRIKETHROUGH ->
            "M10 19h4v-3h-4v3zM5 4v3h5v3h4V7h5V4H5zM3 14h18v-2H3v2z"
        ChromeGlyph.ALIGN_LEFT ->
            "M15 15L3 15v2h12v-2ZM15 7L3 7v2h12L15 7ZM3 13h18v-2L3 11v2ZM3 21h18v-2L3 19v2ZM3 3v2h18L21 3L3 3Z"
        ChromeGlyph.ALIGN_H_CENTRE ->
            "M7 15v2h10v-2L7 15ZM3 21h18v-2L3 19v2ZM3 13h18v-2L3 11v2ZM7 7v2h10L17 7L7 7ZM3 3v2h18L21 3L3 3Z"
        ChromeGlyph.ALIGN_RIGHT ->
            "M3 21h18v-2L3 19v2ZM9 17h12v-2L9 15v2ZM3 13h18v-2L3 11v2ZM9 9h12L21 7L9 7v2ZM3 3v2h18L21 3L3 3Z"
        ChromeGlyph.ALIGN_TOP -> "M8 11h3v10h2V11h3l-4 -4l-4 4ZM4 3v2h16V3H4Z"
        ChromeGlyph.ALIGN_V_MIDDLE ->
            "M8 19h3v4h2v-4h3l-4 -4l-4 4ZM16 5h-3L13 1h-2v4L8 5l4 4l4 -4ZM4 11v2h16v-2L4 11Z"
        ChromeGlyph.ALIGN_BOTTOM -> "M16 13h-3V3h-2v10H8l4 4l4 -4ZM4 19v2h16v-2H4Z"
        ChromeGlyph.DISTRIBUTE_H -> "M4 22H2V2h2V22ZM22 2h-2v20h2V2ZM13.5 7h-3v10h3V7Z"
        ChromeGlyph.DISTRIBUTE_V -> "M22 2v2H2V2H22ZM7 10.5v3h10v-3H7ZM2 20v2h20v-2H2Z"
        ChromeGlyph.BOOKMARK -> "M17 3H7c-1.1 0-2 .9-2 2v16l7-3 7 3V5c0-1.1-.9-2-2-2zM17 18l-5-2.18L7 18V5h10v13z"
        ChromeGlyph.CHEVRON_UP -> "M12 8l-6 6 1.41 1.41L12 10.83l4.59 4.58L18 14z"
        ChromeGlyph.CHEVRON_DOWN -> "M16.59 8.59L12 13.17 7.41 8.59 6 10l6 6 6-6z"
        ChromeGlyph.CHEVRON_RIGHT -> "M8.59 16.59L13.17 12 8.59 7.41 10 6l6 6-6 6z"
        ChromeGlyph.DRAG_HANDLE -> "M20 9H4v2h16V9zM4 15h16v-2H4v2z"
        ChromeGlyph.MOVE ->
            "M10 9h4V6h3l-5-5-5 5h3v3zm-1 1H6V7l-5 5 5 5v-3h3v-4zm14 2l-5-5v3h-3v4h3v3l5-5zm-9 3h-4v3H7l5 5 5-5h-3v-3z"
        ChromeGlyph.RESTORE ->
            "M13 3c-4.97 0 -9 4.03 -9 9H1l3.89 3.89 0.07 0.14L9 12H6c0 -3.87 3.13 -7 7 -7s7 3.13 " +
                "7 7 -3.13 7 -7 7c-1.93 0 -3.68 -0.79 -4.94 -2.06l-1.42 1.42C8.27 19.99 10.51 21 13 " +
                "21c4.97 0 9 -4.03 9 -9s-4.03 -9 -9 -9Zm-1 5v5l4.28 2.54 0.72 -1.21 -3.5 -2.08V8H12Z"
        ChromeGlyph.SETTINGS ->
            "M19.14 12.94c0.04-0.3 0.06-0.61 0.06-0.94 0-0.32-0.02-0.64-0.07-0.94l2.03-1.58" +
                "c0.18-0.14 0.23-0.41 0.12-0.61l-1.92-3.32c-0.12-0.22-0.37-0.29-0.59-0.22l-2.39 0.96" +
                "c-0.5-0.38-1.03-0.7-1.62-0.94L14.4 2.81c-0.04-0.24-0.24-0.41-0.48-0.41h-3.84" +
                "c-0.24 0-0.43 0.17-0.47 0.41L9.25 5.35C8.66 5.59 8.12 5.92 7.63 6.29L5.24 5.33" +
                "c-0.22-0.08-0.47 0-0.59 0.22L2.74 8.87c-0.12 0.21-0.08 0.47 0.12 0.61l2.03 1.58" +
                "C4.84 11.36 4.8 11.69 4.8 12s0.02 0.64 0.07 0.94l-2.03 1.58c-0.18 0.14-0.23 0.41-0.12 0.61" +
                "l1.92 3.32c0.12 0.22 0.37 0.29 0.59 0.22l2.39-0.96c0.5 0.38 1.03 0.7 1.62 0.94l0.36 2.54" +
                "c0.05 0.24 0.24 0.41 0.48 0.41h3.84c0.24 0 0.44-0.17 0.47-0.41l0.36-2.54" +
                "c0.59-0.24 1.13-0.56 1.62-0.94l2.39 0.96c0.22 0.08 0.47 0 0.59-0.22l1.92-3.32" +
                "c0.12-0.22 0.07-0.47-0.12-0.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6" +
                "s3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z"
        ChromeGlyph.ASPECT_LOCK ->
            // Top-left and bottom-right L-brackets around a full-size outlined closed padlock.
            "M1 6.5V1H6.5V2.4H2.4V6.5ZM23 17.5V23H17.5V21.6H21.6V17.5Z" +
                "M16.7 9.5H16V7C16 4.79 14.21 3 12 3C9.79 3 8 4.79 8 7V9.5H7.3" +
                "C6.31 9.5 5.5 10.31 5.5 11.3V18.7C5.5 19.69 6.31 20.5 7.3 20.5H16.7" +
                "C17.69 20.5 18.5 19.69 18.5 18.7V11.3C18.5 10.31 17.69 9.5 16.7 9.5Z" +
                "M9.8 7C9.8 5.78 10.78 4.8 12 4.8C13.22 4.8 14.2 5.78 14.2 7V9.5H9.8V7Z" +
                "M16.7 18.7H7.3V11.3H16.7V18.7Z" +
                "M12 16.5C12.83 16.5 13.5 15.83 13.5 15C13.5 14.17 12.83 13.5 12 13.5" +
                "C11.17 13.5 10.5 14.17 10.5 15C10.5 15.83 11.17 16.5 12 16.5Z"
        ChromeGlyph.ASPECT_UNLOCK ->
            // Same outer L-brackets around an outlined open padlock (shackle raised on the left).
            "M1 6.5V1H6.5V2.4H2.4V6.5ZM23 17.5V23H17.5V21.6H21.6V17.5Z" +
                "M16.7 9.5H16V7C16 4.79 14.21 3 12 3C9.79 3 8 4.79 8 7H9.8" +
                "C9.8 5.78 10.78 4.8 12 4.8C13.22 4.8 14.2 5.78 14.2 7V9.5H7.3" +
                "C6.31 9.5 5.5 10.31 5.5 11.3V18.7C5.5 19.69 6.31 20.5 7.3 20.5H16.7" +
                "C17.69 20.5 18.5 19.69 18.5 18.7V11.3C18.5 10.31 17.69 9.5 16.7 9.5Z" +
                "M16.7 18.7H7.3V11.3H16.7V18.7Z" +
                "M12 16.5C12.83 16.5 13.5 15.83 13.5 15C13.5 14.17 12.83 13.5 12 13.5" +
                "C11.17 13.5 10.5 14.17 10.5 15C10.5 15.83 11.17 16.5 12 16.5Z"
        ChromeGlyph.INFO ->
            "M12 2A10 10 0 1 0 12 22A10 10 0 1 0 12 2Z" +
                "M12 4A8 8 0 1 1 12 20A8 8 0 1 1 12 4Z" +
                "M11 7H13V9H11ZM11 11H13V17H11Z"
        ChromeGlyph.SWAP_VERT ->
            "M16 17.01V10h-2v7.01h-3L15 21l4-3.99h-3zM9 3L5 6.99h3V14h2V6.99h3L9 3z"
        ChromeGlyph.SWAP_HORIZ ->
            "M6.99 11L3 15l3.99 4v-3H14v-2H6.99v-3zM21 9l-3.99-4v3H10v2h7.01v3L21 9z"
        ChromeGlyph.EYEDROPPER ->
            "M20.71 5.63l-2.34-2.34a0.996 0.996 0 0 0-1.41 0l-3.12 3.12-1.93-1.91-1.41 1.41 " +
                "1.42 1.42L3 16.25V21h4.75l8.92-8.92 1.42 1.42 1.41-1.41-1.92-1.92 3.12-3.12" +
                "c0.4-0.4 0.4-1.03 0.01-1.42zM6.92 19L5 17.08l8.06-8.06 1.92 1.92L6.92 19z"
        ChromeGlyph.MOVE_TO_START ->
            "M18.41 16.59L13.82 12l4.59-4.59L17 6l-6 6 6 6 1.41-1.41zM6 6h2v12H6V6z"
        ChromeGlyph.MOVE_TO_END ->
            "M5.59 7.41L10.18 12l-4.59 4.59L7 18l6-6-6-6-1.41 1.41zM16 6h2v12h-2V6z"
        ChromeGlyph.INSERT_BEFORE ->
            "M2 11h5.17l-2.58-2.59L6 7l5 5-5 5-1.41-1.41L7.17 13H2v-2zM14 4h7c.55 0 1 .45 1 1v14c0 .55-.45 1-1 1h-7c-.55 0-1-.45-1-1V5c0-.55.45-1 1-1zm1 2v12h5V6h-5z"
        ChromeGlyph.INSERT_AFTER ->
            "M3 4h7c.55 0 1 .45 1 1v14c0 .55-.45 1-1 1H3c-.55 0-1-.45-1-1V5c0-.55.45-1 1-1zm1 2v12h5V6H4zM22 11h-5.17l2.58-2.59L18 7l-5 5 5 5 1.41-1.41L16.83 13H22v-2z"
        ChromeGlyph.MOVE_TO_PANE ->
            "M5 11h10.2l-3.6-3.6L13 6l6 6-6 6-1.4-1.4 3.6-3.6H5v-2z"
        ChromeGlyph.MIRROR_PANE ->
            "M2 5h8v14H2V5zm2 2v10h4V7H4zm10-2h8v14h-8V5zm2 2v10h4V7h-4z"
        ChromeGlyph.BEAUTIFY ->
            "M20 7l.94-2.06L23 4l-2.06-.94L20 1l-.94 2.06L17 4l2.06.94z" +
                "M8.5 7l.94-2.06L11.5 4l-2.06-.94L8.5 1l-.94 2.06L5.5 4l2.06.94z" +
                "M20 12.5l-.94 2.06L17 15.5l2.06.94L20 18.5l.94-2.06L23 15.5l-2.06-.94z" +
                "M17.71 9.12l-2.83-2.83c-.2-.19-.45-.29-.71-.29s-.51.1-.71.29L2.29 17.46c-.39.39-.39 1.02 0 1.41" +
                "l2.83 2.83c.2.2.45.3.71.3s.51-.1.71-.29l11.17-11.17c.39-.39.39-1.03 0-1.42z" +
                "M14.17 8.42l1.41 1.41L14.41 11 13 9.59l1.17-1.17z" +
                "M5.83 19.59l-1.41-1.41L11.59 11 13 12.41l-7.17 7.18z"
        // The one brand mark: GitHub's published octocat, on the same grid as every other command.
        ChromeGlyph.GITHUB ->
            "M12 0.297c-6.63 0-12 5.373-12 12 0 5.303 3.438 9.8 8.205 11.385 0.6 0.113 0.82-0.258 " +
                "0.82-0.577 0-0.285-0.01-1.04-0.015-2.04-3.338 0.724-4.042-1.61-4.042-1.61C4.422 18.07 " +
                "3.633 17.7 3.633 17.7c-1.087-0.744 0.084-0.729 0.084-0.729 1.205 0.084 1.838 1.236 " +
                "1.838 1.236 1.07 1.835 2.809 1.305 3.495 0.998 0.108-0.776 0.417-1.305 0.76-1.605" +
                "-2.665-0.3-5.466-1.332-5.466-5.93 0-1.31 0.465-2.38 1.235-3.22-0.135-0.303-0.54-1.523 " +
                "0.105-3.176 0 0 1.005-0.322 3.3 1.23 0.96-0.267 1.98-0.399 3-0.405 1.02 0.006 2.04 " +
                "0.138 3 0.405 2.28-1.552 3.285-1.23 3.285-1.23 0.645 1.653 0.24 2.873 0.12 3.176 " +
                "0.765 0.84 1.23 1.91 1.23 3.22 0 4.61-2.805 5.625-5.475 5.92 0.42 0.36 0.81 1.096 " +
                "0.81 2.22 0 1.606-0.015 2.896-0.015 3.286 0 0.315 0.21 0.69 0.825 0.57C20.565 22.092 " +
                "24 17.592 24 12.297c0-6.627-5.373-12-12-12"
    }
}
