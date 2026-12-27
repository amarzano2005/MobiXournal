package com.mobixournal.design

/**
 * The design tokens of `docs/ui-modernization.md`, as **plain Kotlin** — no Compose types, so both
 * shells and the core can read them.
 *
 * This object is the one home of the numbers: `ModernTheme` (Android) and `DesktopTheme` (desktop)
 * turn them into `Color`/`Dp`/specs, and `ModernThemeTest` / `DesktopThemeTest` re-read the documented
 * JSON block so a token cannot drift from the doc without a failing build. Before it, the desktop's
 * chrome carried its own `Color(0x…)` literals: two shells, two greys, and no place that said which one
 * the doc meant.
 *
 * Values are the documented ones, in the documented spelling: [GLASS_DARK_RAW] and friends exist so the
 * test can compare *the string the doc shows* with *the string the code uses*, rather than a colour that
 * happens to round to it.
 */
object DesignTokens {
    /** Compact desktop property fields and actions; does not alter toolbar or floating-surface corners. */
    const val PROPERTY_CONTROL_CORNER_DP: Int = 4

    // --- Surface tokens (`docs/ui-modernization.md`, Design token specification) -----------------

    /** Raw definition of [glassDark]: the header's and the rail's frosted fill. */
    const val GLASS_DARK_RAW: String = "rgba(22, 22, 24, 0.85)"

    /** Raw definition of [glassLight]: the same material in the light theme. */
    const val GLASS_LIGHT_RAW: String = "rgba(255, 255, 255, 0.88)"

    /** Raw definition of [hairlineBorder]: one edge, one pixel, 12 % alpha. */
    const val HAIRLINE_BORDER_RAW: String = "rgba(255, 255, 255, 0.12)"

    /** Raw definition of [floatingPanelAlpha]. */
    const val FLOATING_PANEL_ALPHA_RAW: String = "0.88"

    /** `#161618` — the glass' RGB, before its 0.85 alpha. */
    const val GLASS_DARK_RGB: Int = 0x161618

    /** The glass' alpha, as the doc's `rgba(…, 0.85)` writes it. */
    const val GLASS_DARK_ALPHA: Float = 0.85f

    /**
     * The **window's** band alpha: the same glass, thinner, over a true-black desk.
     *
     * The tablet's 0.85 composites to `#131314`, which is right on a phone held in the hand; in a
     * maximised window on a 3440 × 1440 monitor the same tone read as a grey slab beside the phone's
     * darker chrome (owner's decision, 2026-10-25, `docs/ui-modernization.md`). Thin enough that only a
     * third of the glass' own RGB survives over black gives `#0D0D0E` — the band is still a material,
     * just a blacker one. It is a **desktop** number: the two shells deliberately part on this tone.
     */
    const val DESKTOP_BAND_ALPHA: Float = 0.58f

    /**
     * The window's **tool strips'** alpha: the band's glass turned nearly solid.
     *
     * A strip floats over the page rather than beside it, and at `DESKTOP_BAND_ALPHA` the sheet's white
     * came through it — the bar read as a grey pane instead of chrome. 0.95 leaves the material's own
     * tone at the rim and hides what is written underneath, which is what a bar over a page has to do.
     */
    const val STRIP_GLASS_ALPHA: Float = 0.95f

    /** `#FFFFFF` — the light theme's glass RGB. */
    const val GLASS_LIGHT_RGB: Int = 0xFFFFFF

    /** The light glass' alpha. */
    const val GLASS_LIGHT_ALPHA: Float = 0.88f

    /** The hairline rim's RGB: white, at [HAIRLINE_ALPHA]. */
    const val HAIRLINE_RGB: Int = 0xFFFFFF

    /** The hairline rim's alpha: `rgba(255, 255, 255, 0.12)`. */
    const val HAIRLINE_ALPHA: Float = 0.12f

    /** The hairline's stroke width, in dp. */
    const val HAIRLINE_STROKE_WIDTH_DP: Double = 1.0

    /**
     * How opaque a floating surface is: the bars' glass with the see-through turned down, measured so
     * the panel's ink still clears the 4.5:1 body-text floor over a white sheet and over black ink
     * (`ColorContractGuardTest` recomputes it). Not a taste — see `ModernTheme.floatingPanelAlpha`.
     */
    const val FLOATING_PANEL_ALPHA: Float = 0.88f

    /** The corner every floating surface and panel is cut with, in dp. */
    const val PANEL_CORNER_RADIUS_DP: Int = 20

    /** Desktop popups and controls share the single Classic GTK3 4 dp corner radius. */
    const val DESKTOP_POPUP_CORNER_RADIUS_DP: Int = 4
    const val DESKTOP_POPUP_ROW_CORNER_RADIUS_DP: Int = 4
    const val DESKTOP_POPUP_ROW_HEIGHT_DP: Int = 28
    const val DESKTOP_POPUP_INSET_DP: Int = 4

    // --- Classic GTK3 desktop palette (Xournal++-inspired, dark-first + light parity) ----------
    //
    // The tablet never reads these `DESKTOP_*` tokens, and none of the tablet's tokens move.

    /** The desk around the sheet on desktop: mid-dark charcoal on dark, cool slate on light. */
    const val DESKTOP_DESK_DARK_RGB: Int = 0x222222
    const val DESKTOP_DESK_LIGHT_RGB: Int = 0xC8CCD2

    /** Primary chrome surface: toolbars, dialogs and Settings window body. */
    const val DESKTOP_BAND_DARK_RGB: Int = 0x2E2E2E
    const val DESKTOP_BAND_LIGHT_RGB: Int = 0xF0F0F0

    /** Secondary chrome surface: menu bar, inactive tab strip, status bar. */
    const val DESKTOP_BAND_ALT_DARK_RGB: Int = 0x252525
    const val DESKTOP_BAND_ALT_LIGHT_RGB: Int = 0xE4E4E4

    /** Document tab bar / unified title bar plane (`#222222` dark, `#E4E4E4` light). */
    const val DESKTOP_HEADER_DARK_RGB: Int = 0x222222
    const val DESKTOP_HEADER_LIGHT_RGB: Int = 0xE4E4E4
    /** Medium resting border for the inline title-bar Find field. */
    const val DESKTOP_TITLE_SEARCH_BORDER_DARK_RGB: Int = 0x525252
    const val DESKTOP_TITLE_SEARCH_BORDER_LIGHT_RGB: Int = 0xA8AEB6

    /** Active toolbar / property bar plane. */
    const val DESKTOP_PROP_BAR_DARK_RGB: Int = 0x2E2E2E
    const val DESKTOP_PROP_BAR_LIGHT_RGB: Int = 0xF0F0F0
    /** Docked sidebars (Pages / Layers / Outline / Inspector), tab strip, and status bar. */
    const val DESKTOP_SIDEBAR_DARK_RGB: Int = 0x2A2A2A
    const val DESKTOP_SIDEBAR_LIGHT_RGB: Int = 0xEAEAEA
    /** Popups, menus, and dropdowns. */
    const val DESKTOP_SURFACE_DARK_RGB: Int = 0x2E2E2E
    const val DESKTOP_SURFACE_LIGHT_RGB: Int = 0xFFFFFF

    /** Settings dialog body. */
    const val DESKTOP_SETTINGS_PANEL_DARK_RGB: Int = 0x2E2E2E
    const val DESKTOP_SETTINGS_PANEL_LIGHT_RGB: Int = 0xF0F0F0

    /** Group box / inset section surface inside Settings and Inspector. */
    const val DESKTOP_GROUP_DARK_RGB: Int = 0x2B2B2B
    const val DESKTOP_GROUP_LIGHT_RGB: Int = 0xEAEAEA

    /** Raised GTK button / combo trigger fill, plus hover and pressed states. */
    const val DESKTOP_CONTROL_DARK_RGB: Int = 0x3A3A3A
    const val DESKTOP_CONTROL_HOVER_DARK_RGB: Int = 0x454545
    const val DESKTOP_CONTROL_PRESSED_DARK_RGB: Int = 0x232323
    const val DESKTOP_CONTROL_LIGHT_RGB: Int = 0xF8F8F8
    const val DESKTOP_CONTROL_HOVER_LIGHT_RGB: Int = 0xFFFFFF
    const val DESKTOP_CONTROL_PRESSED_LIGHT_RGB: Int = 0xDCDCDC

    /** Recessed input / spin box / slider groove fill. */
    const val DESKTOP_FIELD_DARK_RGB: Int = 0x212121
    const val DESKTOP_FIELD_LIGHT_RGB: Int = 0xFFFFFF

    /** Recessed toggled toolbar slot fill. */
    const val DESKTOP_RECESSED_DARK_RGB: Int = 0x232323
    const val DESKTOP_RECESSED_LIGHT_RGB: Int = 0xD8D8D8

    /** Picked/active slot tint: restrained steel-blue in dark, pale blue in light. */
    const val DESKTOP_ACTIVE_SLOT_DARK_RGB: Int = 0x2F4666
    const val DESKTOP_ACTIVE_SLOT_LIGHT_RGB: Int = 0xD4E3F8

    /** Desktop restrained accent and its readable ink. */
    const val DESKTOP_ACCENT_DARK_RGB: Int = 0x4A86D4
    const val DESKTOP_ACCENT_LIGHT_RGB: Int = 0x2563EB
    const val DESKTOP_ON_ACCENT_DARK_RGB: Int = 0xFFFFFF
    const val DESKTOP_ON_ACCENT_LIGHT_RGB: Int = 0xFFFFFF

    /** Crisp GTK structural borders and subtle top bevel highlight on raised controls. */
    const val DESKTOP_BORDER_DARK_RGB: Int = 0x1B1B1B
    const val DESKTOP_BORDER_SUBTLE_DARK_RGB: Int = 0x3F3F3F
    const val DESKTOP_BEVEL_HIGHLIGHT_DARK_RGB: Int = 0x4D4D4D
    const val DESKTOP_BORDER_LIGHT_RGB: Int = 0xB8BCC2
    const val DESKTOP_BORDER_SUBTLE_LIGHT_RGB: Int = 0xD0D3D8
    const val DESKTOP_BEVEL_HIGHLIGHT_LIGHT_RGB: Int = 0xFFFFFF

    /** Desktop ink ramp (muted ink clears WCAG AA >= 4.5:1 on both dark and light surfaces). */
    const val DESKTOP_INK_DARK_RGB: Int = 0xE6E6E6
    const val DESKTOP_INK_SECONDARY_DARK_RGB: Int = 0xB5B5B5
    const val DESKTOP_INK_MUTED_DARK_RGB: Int = 0x969696
    const val DESKTOP_CHROME_INK_DARK_RGB: Int = 0xE2E2E2
    const val DESKTOP_INK_LIGHT_RGB: Int = 0x222222
    const val DESKTOP_INK_SECONDARY_LIGHT_RGB: Int = 0x52565E
    const val DESKTOP_INK_MUTED_LIGHT_RGB: Int = 0x666B73
    const val DESKTOP_CHROME_INK_LIGHT_RGB: Int = 0x262626

    /** Page drop shadow colour on desktop desks. */
    const val DESKTOP_PAGE_SHADOW_DARK_RGB: Int = 0x0B0B0B
    const val DESKTOP_PAGE_SHADOW_LIGHT_RGB: Int = 0x8F959E

    /** Soft structural hairline alpha and strong border alpha (retained for token parity checks). */
    const val DESKTOP_HAIRLINE_ALPHA: Float = 0.12f
    const val DESKTOP_BORDER_STRONG_ALPHA: Float = 0.24f
    const val DESKTOP_BORDER_STRONG_LIGHT_ALPHA: Float = 0.20f

    /** Strict 4 dp desktop spacing scale shared across Settings and Inspector surfaces. */
    object DesktopSpacing {
        const val SPACE_1_DP: Int = 4
        const val SPACE_2_DP: Int = 8
        const val SPACE_3_DP: Int = 12
        const val SPACE_4_DP: Int = 16
        const val SPACE_6_DP: Int = 24
    }

    /** The hover step: neutral white/ink lift shared uniformly across frame and surface planes. */
    const val DESKTOP_HOVER_DARK_ALPHA: Float = 0.10f
    const val DESKTOP_HOVER_LIGHT_ALPHA: Float = 0.07f

    /** The scrim under a modal: the desk, or the slate the light theme dims with. */
    const val DESKTOP_SCRIM_DARK_ALPHA: Float = 0.45f
    const val DESKTOP_SCRIM_LIGHT_ALPHA: Float = 0.25f
    const val DESKTOP_SCRIM_LIGHT_RGB: Int = 0x0F172A

    /** The control corner (`4 dp`) and the shape tokens that carry it. */
    const val DESKTOP_CONTROL_CORNER_DP: Int = 4

    /** The rail's lane, the ribbon's band and a header button's slot, in dp. */
    const val DESKTOP_RAIL_WIDTH_DP: Int = 40
    const val DESKTOP_RIBBON_HEIGHT_DP: Int = 40
    const val DESKTOP_HEADER_BUTTON_DP: Int = 28
    const val DESKTOP_STATUS_HEIGHT_DP: Int = 26

    /** Backdrop blur radius behind the glass, in dp. */
    const val BLUR_RADIUS_DP: Int = 24

    /**
     * How opaque a **text selection's wash** is: the theme's selection accent at this alpha.
     *
     * A washed passage is content feedback, not a floating surface: it marks the words a reader chose without
     * hiding them, so one band per line at one alpha is the whole treatment on both shells
     * (`PdfSelectionSpans` supplies the geometry).
     */
    const val TEXT_SELECTION_WASH_ALPHA: Float = 0.22f

    /**
     * A PDF text selection **handle**'s drawn diameter, in dp — the same number of screen pixels at every zoom,
     * so a dot on a passage shown at a fifth of its size is still a dot and not a stray word.
     */
    const val TEXT_SELECTION_HANDLE_DP: Double = 11.0

    /**
     * A PDF text selection handle's **grab target**, in dp.
     *
     * Matches the 40 dp compact control target so a fingertip landing anywhere on the dropped teardrop
     * knob catches reliably (`docs/interface-contract.md`), paired with keyboard stepping.
     */
    const val TEXT_SELECTION_HANDLE_TOUCH_DP: Double = 40.0

    // --- The raised glass: what lifts a surface off the desk -------------------------------------
    //
    // A band (the header, the status bar, the sidebar, a tool lane) and a floating capsule (the rail,
    // the ribbon, a header control) are the same material, and what tells them apart from the desk is
    // the lift under them. Both shells take the numbers from here: the tablet puts them on a Material
    // `Surface`, the desktop draws the same lift with `Modifier.shadow`, so "raised" means one thing.
    //
    // Over the true-black desk the glass' alpha is invisible (a near-black at 0.85 and an opaque one
    // are the same pixels), so the shadow is the **only** depth cue the window has.

    /** The cast shadow under a **band**: 4 dp — the tablet's header, status bar and rail lane. */
    const val BAND_SHADOW_DP: Int = 4

    /**
     * The cast shadow under a band on **paper**: 1 dp, a tight shade rather than a lift.
     *
     * Four dp of black over a true-black desk is invisible, which is why the window has it; cast onto a
     * white sheet, the same shadow is a grey gradient across the page under the header and above the
     * status bar — a smudge, not an edge. On paper the band's tone against the desk does the separating,
     * and what is left is one hairline-thin shade.
     */
    const val BAND_SHADOW_LIGHT_DP: Int = 1

    /** The cast shadow under a **floating capsule**: 6 dp — the tablet's rail, a header control. */
    const val CAPSULE_SHADOW_DP: Int = 6

    // --- The floating glass's edge --------------------------------------------------------------
    //
    // A floating surface is not a filled box with a border: it wears one drawn edge — a hairline shaded
    // along its length, bright at the top and faint at the bottom, so the panel reads as lit from above,
    // plus a feathered inner ring that walks the outer stroke into the fill instead of stopping at it.
    // The four numbers below are that edge, and they live here rather than in the Android module because
    // the desktop draws the same one over its own true-black desk (`docs/ui-modernization.md`).

    /** How thick the rim's stroke is, in dp: one hairline, drawn inside the surface's edge. */
    const val RIM_WIDTH_DP: Double = 1.0

    /** The rim's alpha at the top of the surface — the lit end of the gradient. */
    const val RIM_ALPHA_TOP: Float = 0.12f

    /** The rim's alpha at the bottom — the end that falls away into the desk. */
    const val RIM_ALPHA_BOTTOM: Float = 0.04f

    /**
     * The rim's alphas on the **light** theme: the same edge, drawn in ink rather than in light.
     *
     * On black the rim is a white hairline at 12 %, which is exactly what turns a capsule into an object.
     * The same 12 % of near-black on a white band is `#E1E2E4` — four levels of a 255-step ramp, not an
     * edge — and the window's buttons went back to being invisible discs on a pale band. On paper the
     * edge is a *shade*, so the light pair carries more of it; the dark pair is unchanged.
     */
    const val RIM_ALPHA_TOP_LIGHT: Float = 0.20f

    /** The light rim's bottom: fainter, but still a line a reader can follow round a capsule. */
    const val RIM_ALPHA_BOTTOM_LIGHT: Float = 0.09f

    /** The feathered inner ring's width, as a multiple of [RIM_WIDTH_DP]. */
    const val RIM_INNER_WIDTH_SCALE: Float = 1.5f

    /** The inner ring's alpha, as a fraction of the rim's own at the same height. */
    const val RIM_INNER_ALPHA_SCALE: Float = 0.35f

    // --- Geometry tokens ------------------------------------------------------------------------

    /** A capsule's corner (tool slots, tabs, chips), in dp. */
    const val CAPSULE_CORNER_RADIUS_DP: Int = 16

    /** One compact tool/action button, in dp. */
    const val COMPACT_BUTTON_SIZE_DP: Int = 40

    /**
     * The face of one action inside a compact floating bar, in dp — the pill a reader sees, drawn on the
     * [COMPACT_BUTTON_SIZE_DP] target that stays the hit area. Compact is lower bulk, never a smaller
     * target (`docs/interface-contract.md`).
     */
    const val COMPACT_ACTION_HEIGHT_DP: Int = 32

    /** A tool slot's own corner — the 10 dp squircle inside the rail's capsule (`RoundedCornerShape(10)`). */
    const val RAIL_SLOT_CORNER_RADIUS_DP: Int = 10

    /** The rail's floating capsule, in dp — its own width, inside the lane that holds it. */
    const val RAIL_CAPSULE_WIDTH_DP: Int = 52

    /** The air between the rail capsule and its lane's edge, on each side, in dp. */
    const val RAIL_LANE_PADDING_DP: Int = 6

    /** The whole lane: the capsule plus its air on both sides — 64 dp, the tablet's own lane. */
    const val RAIL_LANE_WIDTH_DP: Int =
        RAIL_CAPSULE_WIDTH_DP + RAIL_LANE_PADDING_DP * 2

    /** The capsule's own top/bottom air inside the lane, so it reads as a capsule and not a band. */
    const val RAIL_OUTER_PADDING_DP: Int = 8

    /** Diameter of the subtle dot separator used between tool groups in both shells. */
    const val TOOL_DIVIDER_DOT_SIZE_DP: Int = 3

    /** A control in the header band (the sidebar toggle, placement, and the tablet's icon buttons): 36 dp. */
    const val HEADER_CONTROL_SIZE_DP: Int = 36

    // --- Tool glyphs: one grid, one weight ------------------------------------------------------

    /**
     * The grid every tool glyph is drawn on, in design units — the 24-unit icon grid. A glyph is
     * **geometry only**: the shells scale it to the slot they draw, so the same art reads at 20 dp in
     * a rail slot and at 24 dp in a picker (`docs/ui-modernization.md`, monoline iconography).
     */
    const val TOOL_GLYPH_GRID: Float = 24f

    /**
     * The stroke a tool glyph is drawn with, **in grid units** (1.5 of 24). Both shells scale geometry
     * and stroke together, so the two toolbars draw the same optical weight at the same size — which
     * is what "monoline" means here: one line, not one width at one zoom level.
     */
    const val TOOL_GLYPH_STROKE_UNITS: Float = 1.5f

    // --- Animation tokens -----------------------------------------------------------------------

    /** Physics spring stiffness for the app's own motion language. */
    const val SPRING_STIFFNESS: Float = 380f

    /** Physics spring damping coefficient. */
    const val SPRING_DAMPING: Float = 28f

    /** The auto-dim / crossfade duration, in ms. */
    const val FADE_TRANSITION_MS: Int = 150

    /** Shared timings and curve for inline section switches and vertically expanding blocks across shells. */
    object SectionMotion {
        const val SIZE_MS: Int = 260
        const val COLLAPSE_MS: Int = 220
        const val FADE_IN_MS: Int = 220
        const val FADE_OUT_MS: Int = 180
        const val EASING_X1: Float = 0.2f
        const val EASING_Y1: Float = 0f
        const val EASING_X2: Float = 0f
        const val EASING_Y2: Float = 1f
    }

    /** Classic GTK3 desktop pure-alpha micro-fade tokens (zero scale, zero slide). */
    object DesktopMotion {
        const val FADE_IN_MS: Int = 80
        const val FADE_OUT_MS: Int = 60
        const val EXIT_HOLD_MS: Int = 70
    }

    /**
     * The floating glass's **motion** — how a surface arrives and leaves. Plain Kotlin, because both
     * shells draw the same motion and the numbers are the app's motion language, not one platform's
     * taste (`docs/ui-modernization.md`).
     *
     * Motion is differentiated across three [SurfaceRole]s, all critically or near-critically damped
     * (no splash overshoot):
     * - [SurfaceRole.POPOVER]: crisp scale from [START_SCALE] to 1 with a subtle [POPOVER_SLIDE_DP]
     *   anchor glide and fast [FADE_IN_MS] fade.
     * - [SurfaceRole.SHEET]: bottom-anchored sheet gliding up by [SHEET_SLIDE_DP] with a near-full
     *   scale ([SHEET_START_SCALE] to 1).
     * - [SurfaceRole.DIALOG]: centered modal or settings overlay scaling cleanly from
     *   [DIALOG_START_SCALE] to 1 in place.
     *
     * A host that tears its surface down the instant the flag clears has to hold it for
     * [EXIT_HOLD_MS] instead, or the exit is cut off mid-flight.
     */
    object GlassMotion {

        /** Role of a floating glass surface, selecting its scale, slide and spring curves. */
        enum class SurfaceRole { POPOVER, SHEET, DIALOG }

        /** Motion parameters for a [SurfaceRole]. */
        data class RoleSpec(
            val startScale: Float,
            val slideDp: Float,
            val openDamping: Float,
            val openStiffness: Float,
            val fadeInMs: Int,
            val closeDamping: Float,
            val closeStiffness: Float,
            val fadeOutMs: Int,
        )

        /** Where a popover starts (and ends) its arrival: 94 % of its size, around the anchor. */
        const val START_SCALE: Float = 0.94f

        /** Subtle directional glide (dp) away from the anchor edge for popovers. */
        const val POPOVER_SLIDE_DP: Float = 6f

        /** Popover arrival damping — near-critically damped (ζ = 0.96) for a crisp stop without bounce. */
        const val OPEN_DAMPING_RATIO: Float = 0.96f

        /** Popover arrival spring stiffness. */
        const val OPEN_STIFFNESS: Float = 800f

        /** Popover arrival alpha fade, in ms. */
        const val FADE_IN_MS: Int = 90

        /** Popover closing spring damping — critically damped so dismissal never bounces. */
        const val CLOSE_DAMPING_RATIO: Float = 1.0f

        /** Popover closing spring stiffness. */
        const val CLOSE_STIFFNESS: Float = 1400f

        /** Popover closing alpha fade, in ms. */
        const val FADE_OUT_MS: Int = 90

        /** Bottom sheet initial scale (near full width/height so the glide carries the motion). */
        const val SHEET_START_SCALE: Float = 0.98f

        /** Bottom sheet vertical glide distance, in dp. */
        const val SHEET_SLIDE_DP: Float = 24f

        /** Bottom sheet arrival spring damping. */
        const val SHEET_OPEN_DAMPING_RATIO: Float = 0.95f

        /** Bottom sheet arrival spring stiffness. */
        const val SHEET_OPEN_STIFFNESS: Float = 720f

        /** Bottom sheet arrival alpha fade, in ms. */
        const val SHEET_FADE_IN_MS: Int = 110

        /** Bottom sheet closing spring damping. */
        const val SHEET_CLOSE_DAMPING_RATIO: Float = 1.0f

        /** Bottom sheet closing spring stiffness. */
        const val SHEET_CLOSE_STIFFNESS: Float = 1300f

        /** Bottom sheet closing alpha fade, in ms. */
        const val SHEET_FADE_OUT_MS: Int = 95

        /** Centered dialog initial scale. */
        const val DIALOG_START_SCALE: Float = 0.96f

        /** Centered dialog vertical slide distance, in dp (0 = scales in place). */
        const val DIALOG_SLIDE_DP: Float = 0f

        /** Dialog arrival spring damping. */
        const val DIALOG_OPEN_DAMPING_RATIO: Float = 0.96f

        /** Dialog arrival spring stiffness. */
        const val DIALOG_OPEN_STIFFNESS: Float = 800f

        /** Dialog arrival alpha fade, in ms. */
        const val DIALOG_FADE_IN_MS: Int = 100

        /** Dialog closing spring damping. */
        const val DIALOG_CLOSE_DAMPING_RATIO: Float = 1.0f

        /** Dialog closing spring stiffness. */
        const val DIALOG_CLOSE_STIFFNESS: Float = 1400f

        /** Dialog closing alpha fade, in ms. */
        const val DIALOG_FADE_OUT_MS: Int = 90

        /**
         * How long a host keeps a closing surface composed. Long enough for every role's fade
         * to land, short enough that the return reads as a crisp dismissal.
         */
        const val EXIT_HOLD_MS: Int = 130

        private val popoverSpec = RoleSpec(
            startScale = START_SCALE,
            slideDp = POPOVER_SLIDE_DP,
            openDamping = OPEN_DAMPING_RATIO,
            openStiffness = OPEN_STIFFNESS,
            fadeInMs = FADE_IN_MS,
            closeDamping = CLOSE_DAMPING_RATIO,
            closeStiffness = CLOSE_STIFFNESS,
            fadeOutMs = FADE_OUT_MS,
        )

        private val sheetSpec = RoleSpec(
            startScale = SHEET_START_SCALE,
            slideDp = SHEET_SLIDE_DP,
            openDamping = SHEET_OPEN_DAMPING_RATIO,
            openStiffness = SHEET_OPEN_STIFFNESS,
            fadeInMs = SHEET_FADE_IN_MS,
            closeDamping = SHEET_CLOSE_DAMPING_RATIO,
            closeStiffness = SHEET_CLOSE_STIFFNESS,
            fadeOutMs = SHEET_FADE_OUT_MS,
        )

        private val dialogSpec = RoleSpec(
            startScale = DIALOG_START_SCALE,
            slideDp = DIALOG_SLIDE_DP,
            openDamping = DIALOG_OPEN_DAMPING_RATIO,
            openStiffness = DIALOG_OPEN_STIFFNESS,
            fadeInMs = DIALOG_FADE_IN_MS,
            closeDamping = DIALOG_CLOSE_DAMPING_RATIO,
            closeStiffness = DIALOG_CLOSE_STIFFNESS,
            fadeOutMs = DIALOG_FADE_OUT_MS,
        )

        /** Returns the motion spec for [role]. */
        fun spec(role: SurfaceRole): RoleSpec = when (role) {
            SurfaceRole.POPOVER -> popoverSpec
            SurfaceRole.SHEET -> sheetSpec
            SurfaceRole.DIALOG -> dialogSpec
        }

        /**
         * Signed vertical translation factor for [role] given the anchor [pivotFractionY]:
         * bottom sheets always rise from `+slideDp`, dialogs stay centered (`0`), and popovers
         * glide slightly down from a top anchor (`-1`) or up from a bottom anchor (`+1`).
         */
        fun slideDirectionSign(role: SurfaceRole, pivotFractionY: Float): Float = when (role) {
            SurfaceRole.SHEET -> 1f
            SurfaceRole.DIALOG -> 0f
            SurfaceRole.POPOVER -> when {
                pivotFractionY < 0.25f -> -1f
                pivotFractionY > 0.75f -> 1f
                else -> 0f
            }
        }
    }

    // --- Palette --------------------------------------------------------------------------------

    /** The desk both shells lie the page on: true OLED black. */
    const val DESK_RGB: Int = 0x000000

    /**
     * The window's **light** desk: the grey a sheet lies on in the light theme. The dark theme's desk is
     * [DESK_RGB]; the two are one token pair, not two palettes.
     *
     * Deliberately **not** a near-white. At `0xF8F9FA` the desk, the bands and the sheet were three tones
     * inside four levels of the ramp: a reader could not see where the paper ended and the window began,
     * and every band looked like a hole in the page. A sheet is white; its surround is not.
     */
    const val DESK_LIGHT_RGB: Int = 0xE9EDF1

    /** The light theme's ink roles: near-black on paper, and the two greys under it. */
    const val INK_LIGHT_RGB: Int = 0x171C26
    const val INK_SECONDARY_LIGHT_RGB: Int = 0x464C55
    const val INK_MUTED_LIGHT_RGB: Int = 0x6B7178

    /** The light theme's picked steel, and the ink a glyph on the light glass wears. */
    const val ACTIVE_SLOT_LIGHT_RGB: Int = 0xDEE3E7
    const val CHROME_INK_LIGHT_RGB: Int = 0x171C26

    /** The hover step on paper: the picked steel at 35 %, so a white capsule answers the pointer. */
    const val HOVER_SLOT_ALPHA_LIGHT: Float = 0.35f

    /**
     * The shade on a band's **canvas-facing edge**: 10 % of the ink, fading inward over [BAND_EDGE_SHADOW_DP].
     *
     * On black nothing a band could cast would show. On paper a white header over a white page has no line
     * at all, and a halo on all four sides was what made the light chrome read as separate white
     * rectangles. This is one line down the edge that looks at the canvas — the header's bottom and the
     * sidebar's right — and the two meet at the corner, so the bands read as one frame.
     */
    const val BAND_EDGE_ALPHA_LIGHT: Float = 0.10f

    /** How far the canvas-facing edge shade reaches into a band, in dp. */
    const val BAND_EDGE_SHADOW_DP: Int = 14

    /** The light theme's hairline: black, so an edge is an edge on paper as it is on black. */
    const val HAIRLINE_LIGHT_RGB: Int = 0x000000

    /** The light theme's refusal red, and the halo a sheet casts on a paper desk. */
    const val DANGER_LIGHT_RGB: Int = 0xB3261E
    const val PAGE_SHADOW_LIGHT_RGB: Int = 0xD3D9DF

    /** The luminescent accent, dark theme (`BlueDark`). */
    const val ACCENT_DARK_RGB: Int = 0x60A5FA

    /** The accent, light theme (`Blue`). */
    const val ACCENT_LIGHT_RGB: Int = 0x2563EB

    /**
     * The pixel-document red (`#E53935`) — the colour of every command that is about a **PDF**.
     *
     * The tablet's menu has worn it since the file commands moved into the glass: New, Open, Save and
     * Save As are blue like every other control, and the two that import or write a PDF are red, so the
     * row reads as the PDF row at a glance. The window's header and menu draw the same commands, and a
     * token keeps them from picking a second red — or, worse, the chrome's own white.
     */
    const val DOCUMENT_RED_RGB: Int = 0xE53935

    /** Raw definition of [DOCUMENT_RED_RGB], as the doc's token block writes it. */
    const val DOCUMENT_RED_RAW: String = "#E53935"

    /** The steel a *picked* tool slot wears (`ActiveSlotDark`) — never the accent. */
    const val ACTIVE_SLOT_DARK_RGB: Int = 0x38383E

    /**
     * How much of the picked slot's steel a **hovered** slot wears: the state between rest and picked.
     *
     * The window's slots had no hover fill at all — only the tooltip — so a pointer resting on the rail
     * gave no answer about which slot it was on. A token rather than an opacity written at the call site,
     * because the two shells must be able to hover at the same weight.
     */
    const val HOVER_SLOT_ALPHA: Float = 0.45f

    /** The chrome's own ink on the dark glass. */
    const val INK_DARK_RGB: Int = 0xE6E6EF

    /**
     * The ink a **glyph on the glass** is drawn in: pure white, which is what the tablet's chrome uses
     * (`rememberChromeInk`). It is a token rather than a `Color.White` because the window draws the same
     * icons and the two shells must not disagree about how bright a tool is.
     */
    const val CHROME_INK_DARK_RGB: Int = 0xFFFFFF

    /** Raw definition of [CHROME_INK_DARK_RGB], as the doc's token block writes it. */
    const val CHROME_INK_DARK_RAW: String = "#FFFFFF"

    /** The secondary ink: status-bar figures, layer names. */
    const val INK_SECONDARY_DARK_RGB: Int = 0x9A9AA6

    /** The muted ink: labels that only explain, never invite. */
    const val INK_MUTED_DARK_RGB: Int = 0x6E6E78

    /** The ink a refusal is written in — the one place a chrome colour is not neutral. */
    const val DANGER_DARK_RGB: Int = 0xFF8A80

    /**
     * The amber a **drawing guide** is drawn in: the setsquare, the compass, the protractor.
     *
     * It is deliberately not the accent: an accent marks what is *picked*, while an instrument is a
     * physical thing laid on the sheet, so it wears a colour no control wears. Both shells paint it, so
     * the value lives here rather than in one shell's chrome (`CanvasChrome.GUIDE_COLOR` is the tablet's
     * name for it, `DesktopTheme.guide` the window's).
     */
    const val GUIDE_RGB: Int = 0xE08A20

    /**
     * The alpha of the wash filling the setsquare's body — enough to see the instrument, faint enough to
     * draw over it. A byte (`0x22` of 255) because the tablet's `Paint` takes one; the window divides by
     * 255 for a Compose colour.
     */
    const val GUIDE_FILL_ALPHA: Int = 0x22

    /**
     * The red of a **connection pin** — the magnetic anchor a wire, arrow or figure joins at.
     *
     * Pins wore the selection accent, so the marks a hand aims at read as *this is picked*; they are the
     * page's join points, not a selection, and an accent on a dozen dots at once said otherwise. The red
     * is what is left for *a point that pulls*: the instruments keep the amber, the selection keeps the
     * accent. Both shells read this token (`CanvasChrome.PIN_COLOR` is the tablet's name for it, the
     * window's `DesktopTheme.pin` the other), and it is deliberately not `DOCUMENT_RED_RGB`: a command
     * about a PDF and a join point on the sheet are not one meaning.
     */
    const val PIN_RGB: Int = 0xE5484D

    // --- Desktop chrome metrics (`docs/desktop-workstation.md`, the shell as built) --------------

    /** The header band: one row of document tabs, closing on one bottom edge. */
    const val HEADER_HEIGHT_DP: Int = 40

    /** The status bar: page, zoom, fit, container, progress. */
    const val STATUS_HEIGHT_DP: Int = 24

    /** The stroke every chrome glyph is drawn with — monoline, `1.5 dp`, never a filled icon. */
    const val GLYPH_STROKE_DP: Float = 1.5f

    /** The page's shadow radius: one shadow, under the sheet, and no second edge anywhere. */
    const val PAGE_SHADOW_DP: Int = 12

    /**
     * The page shadow's RGB. On a true-black desk a shadow cannot be *darker* than the desk, so the
     * sheet's lift is drawn as the few units above black that a soft falloff would leave.
     */
    const val PAGE_SHADOW_RGB: Int = 0x15151A
}
