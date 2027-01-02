package com.mobixournal.desktop.settings

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.sheet.number

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.DesignTokens

/**
 * The desktop window's Classic GTK3 theme: `DESKTOP_*` tokens from [DesignTokens] turned into Compose
 * colours, shapes and type.
 *
 * Dark-first (`Classic Dark`) with full `Classic Light` parity. Nothing here invents a colour — every
 * chrome value reads `DesignTokens` and `DesktopThemeTest` guards this file as the sole owner.
 *
 * The typeface is **Inter**, packaged inside `desktop/src/main/resources/fonts/`. Figures are tabular
 * ([numeric]) so page counters and numeric spin boxes never shift sideways.
 */
object DesktopTheme {

    private var light by mutableStateOf(false)

    /** Whether Classic Light is active (`false` = Classic Dark). */
    val isLight: Boolean get() = light

    /** Switch between Classic Dark and Classic Light. */
    fun use(lightTheme: Boolean) {
        light = lightTheme
    }

    /** The desk behind the paper sheet: `#222222` dark, `#C8CCD2` light. */
    val desk: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_DESK_LIGHT_RGB else DesignTokens.DESKTOP_DESK_DARK_RGB,
    )

    /** Primary chrome surface (toolbars, dialogs, Settings body): `#2E2E2E` dark, `#F0F0F0` light. */
    val glass: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_BAND_LIGHT_RGB else DesignTokens.DESKTOP_BAND_DARK_RGB,
    )

    /** Alternate chrome surface (menu bar, status bar, inactive tabs): `#252525` dark, `#E4E4E4` light. */
    val bandAlt: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_BAND_ALT_LIGHT_RGB else DesignTokens.DESKTOP_BAND_ALT_DARK_RGB,
    )

    /** Unified title / menu bar band (`#222222` dark, `#E4E4E4` light). */
    val headerBand: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_HEADER_LIGHT_RGB else DesignTokens.DESKTOP_HEADER_DARK_RGB,
    )

    /** Medium resting border for the inline title-bar Find field (`#525252` dark, `#A8AEB6` light). */
    val titleSearchBorder: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_TITLE_SEARCH_BORDER_LIGHT_RGB else DesignTokens.DESKTOP_TITLE_SEARCH_BORDER_DARK_RGB,
    )

    /** Property / toolbar plane. */
    val propBar: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_PROP_BAR_LIGHT_RGB else DesignTokens.DESKTOP_PROP_BAR_DARK_RGB,
    )

    /** Docked sidebars (Pages / Layers / Outline / Inspector). */
    val sidebarBand: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_SIDEBAR_LIGHT_RGB else DesignTokens.DESKTOP_SIDEBAR_DARK_RGB,
    )

    /** Active document tab surface: merges into the main toolbar plane. */
    val tabActive: Color get() = glass

    /** Dialog body surface: matches the Classic GTK3 window chrome. */
    val dialogSurface: Color get() = glass

    /** Raised GTK button / combo trigger fill: `#3A3A3A` dark, `#F8F8F8` light. */
    val control: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_CONTROL_LIGHT_RGB else DesignTokens.DESKTOP_CONTROL_DARK_RGB,
    )

    /** Raised GTK control fill under pointer hover. */
    val controlHover: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_CONTROL_HOVER_LIGHT_RGB else DesignTokens.DESKTOP_CONTROL_HOVER_DARK_RGB,
    )

    /** Raised GTK control fill when pressed. */
    val controlPressed: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_CONTROL_PRESSED_LIGHT_RGB else DesignTokens.DESKTOP_CONTROL_PRESSED_DARK_RGB,
    )

    /** Recessed toggled toolbar button fill. */
    val recessed: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_RECESSED_LIGHT_RGB else DesignTokens.DESKTOP_RECESSED_DARK_RGB,
    )

    /** Recessed text input / spin box / slider groove fill: `#212121` dark, `#FFFFFF` light. */
    val panelField: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_FIELD_LIGHT_RGB else DesignTokens.DESKTOP_FIELD_DARK_RGB,
    )

    /** Subtle top inset highlight line drawn inside raised GTK controls. */
    val bevelHighlight: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_BEVEL_HIGHLIGHT_LIGHT_RGB else DesignTokens.DESKTOP_BEVEL_HIGHLIGHT_DARK_RGB,
    )

    /** Crisp outer border for raised controls, inputs, popups, and dialogs. */
    val border: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_BORDER_LIGHT_RGB else DesignTokens.DESKTOP_BORDER_DARK_RGB,
    )

    /** Subtle structural border for band dividers, group boxes, and separators. */
    val borderSubtle: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_BORDER_SUBTLE_LIGHT_RGB else DesignTokens.DESKTOP_BORDER_SUBTLE_DARK_RGB,
    )

    /** The rim's alpha at the top of a floating surface (retained for token parity). */
    val rimAlphaTop: Float get() =
        if (light) DesignTokens.RIM_ALPHA_TOP_LIGHT else DesignTokens.RIM_ALPHA_TOP

    /** The rim's alpha at the bottom of a floating surface (retained for token parity). */
    val rimAlphaBottom: Float get() =
        if (light) DesignTokens.RIM_ALPHA_BOTTOM_LIGHT else DesignTokens.RIM_ALPHA_BOTTOM

    /** Opaque popup / menu / floating surface fill: `#2E2E2E` dark, `#FFFFFF` light. */
    val floating: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_SURFACE_LIGHT_RGB else DesignTokens.DESKTOP_SURFACE_DARK_RGB,
    )

    /** Legacy alias kept for parity reads; opaque like [floating]. */
    val tabFill: Color get() = floating

    /** Legacy alias kept for parity reads; opaque like [tabFill]. */
    val tabFillResting: Color get() = tabFill

    /** Opaque palette body for desktop popups, dialogs and failure cards. */
    val panel: Color get() = floating

    /** Opaque desktop popup body. */
    val popupSurface: Color get() = panel

    val popupRadius = DesignTokens.DESKTOP_POPUP_CORNER_RADIUS_DP.dp
    val popupRowRadius = DesignTokens.DESKTOP_POPUP_ROW_CORNER_RADIUS_DP.dp

    /** [popupRowRadius] as a shape: every row, cell and swatch inside a popup. */
    val popupRowShape: RoundedCornerShape = RoundedCornerShape(popupRowRadius)
    val popupRowHeight = DesignTokens.DESKTOP_POPUP_ROW_HEIGHT_DP.dp
    val popupInset = DesignTokens.DESKTOP_POPUP_INSET_DP.dp

    /** Settings content pane: opaque GTK3 dialog chrome tone. */
    val settingsPanel: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_SETTINGS_PANEL_LIGHT_RGB else DesignTokens.DESKTOP_SETTINGS_PANEL_DARK_RGB,
    )

    /** Group container fill inside Settings and Inspector. */
    val groupSurface: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_GROUP_LIGHT_RGB else DesignTokens.DESKTOP_GROUP_DARK_RGB,
    )

    /** Tool strips' opaque fill. */
    val stripGlass: Color get() = glass

    /** Crisp 1 dp divider between chrome bands and list rows. */
    val hairline: Color get() = borderSubtle

    /** Whisper-quiet structural seam (dark in dark mode, faint ink in light mode). */
    val seam: Color get() = if (light) ink.copy(alpha = 0.09f) else border.copy(alpha = 0.55f)

    /** Soft intra-toolbar vertical separator. */
    val toolbarSep: Color get() = ink.copy(alpha = if (light) 0.09f else 0.07f)

    /** Quiet borderless tonal field surface inside calm inspectors (`#222222` dark, `#E4E4E4` light). */
    val inspectorWell: Color get() = if (light) bandAlt else desk

    /** Subtle hover ring around borderless tonal inspector wells. */
    val inspectorWellHoverBorder: Color get() = ink.copy(alpha = if (light) 0.14f else 0.12f)

    /** Faint vertical guide rule for nested bookmark tree rows. */
    val treeGuide: Color get() = ink.copy(alpha = if (light) 0.08f else 0.07f)

    /** Strong outer border a control, input, popup or dialog wears. */
    val borderStrong: Color get() = border

    /** The ink a filled accent surface writes in (`#FFFFFF`). */
    val onAccent: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_ON_ACCENT_LIGHT_RGB else DesignTokens.DESKTOP_ON_ACCENT_DARK_RGB,
    )

    /** The scrim under a modal dialog. */
    val scrim: Color get() = if (light) {
        tokenColour(DesignTokens.DESKTOP_SCRIM_LIGHT_RGB, DesignTokens.DESKTOP_SCRIM_LIGHT_ALPHA)
    } else {
        tokenColour(DesignTokens.DESK_RGB, DesignTokens.DESKTOP_SCRIM_DARK_ALPHA)
    }

    /** Restrained Classic GTK3 accent: `#4A86D4` dark, `#2563EB` light. */
    val accent: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_ACCENT_LIGHT_RGB else DesignTokens.DESKTOP_ACCENT_DARK_RGB,
    )

    /** Document red for PDF-specific commands and badges. */
    val documentRed: Color = tokenColour(DesignTokens.DOCUMENT_RED_RGB)

    /** Amber for drafting guides (setsquare, compass, protractor). */
    val guide: Color = tokenColour(DesignTokens.GUIDE_RGB)

    /** Faint wash inside drafting guide bodies. */
    val guideFill: Color get() = guide.copy(alpha = DesignTokens.GUIDE_FILL_ALPHA / 255f)

    /** Red for magnetic connection pins. */
    val pin: Color = tokenColour(DesignTokens.PIN_RGB)

    /** Picked/active slot tint: `#2F4666` dark, `#D4E3F8` light. */
    val activeSlot: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_ACTIVE_SLOT_LIGHT_RGB else DesignTokens.DESKTOP_ACTIVE_SLOT_DARK_RGB,
    )

    /** Subtle hover wash over flat toolbar buttons and list rows. */
    val hoverSlot: Color get() = tokenColour(
        if (light) DesignTokens.HAIRLINE_LIGHT_RGB else DesignTokens.HAIRLINE_RGB,
        if (light) DesignTokens.DESKTOP_HOVER_LIGHT_ALPHA else DesignTokens.DESKTOP_HOVER_DARK_ALPHA,
    )

    /** Primary chrome ink: `#E6E6E6` dark, `#222222` light. */
    val ink: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_INK_LIGHT_RGB else DesignTokens.DESKTOP_INK_DARK_RGB,
    )

    /** Secondary ink: `#B5B5B5` dark, `#52565E` light. */
    val inkSecondary: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_INK_SECONDARY_LIGHT_RGB else DesignTokens.DESKTOP_INK_SECONDARY_DARK_RGB,
    )

    /** Muted ink (WCAG AA compliant): `#8F8F8F` dark, `#666B73` light. */
    val inkMuted: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_INK_MUTED_LIGHT_RGB else DesignTokens.DESKTOP_INK_MUTED_DARK_RGB,
    )

    /** Refusal / destructive / recording red. */
    val danger: Color get() = tokenColour(if (light) DesignTokens.DANGER_LIGHT_RGB else DesignTokens.DANGER_DARK_RGB)

    /** Deep crimson fill for solid destructive confirmation buttons (`DestructiveFilled`). */
    val dangerFill: Color = tokenColour(DesignTokens.DANGER_LIGHT_RGB)

    /** Legacy tablet panel corner (kept for compatibility until later phases purge remaining refs). */
    val panelRadius = DesignTokens.PANEL_CORNER_RADIUS_DP.dp
    val panelShape: RoundedCornerShape = RoundedCornerShape(panelRadius)

    /** Unified Classic GTK3 control corner: `4 dp`. */
    val controlRadius = DesignTokens.DESKTOP_CONTROL_CORNER_DP.dp
    val controlShape: RoundedCornerShape = RoundedCornerShape(controlRadius)

    /** Unified Classic GTK3 surface corner (popups, menus, dialogs): `4 dp`. */
    val surfaceRadius = DesignTokens.DESKTOP_POPUP_CORNER_RADIUS_DP.dp
    val surfaceShape: RoundedCornerShape = RoundedCornerShape(surfaceRadius)

    /** Legacy tablet corner kept for parity tests. */
    val capsuleRadius = DesignTokens.CAPSULE_CORNER_RADIUS_DP.dp
    val capsuleShape: RoundedCornerShape = RoundedCornerShape(capsuleRadius)

    /** Flat desktop chrome casts no drop shadow. */
    val bandShadow: Dp get() = 0.dp
    val bandEdgeShadow: Color get() = Color.Transparent
    val bandEdgeShadowWidth = DesignTokens.BAND_EDGE_SHADOW_DP.dp
    val capsuleShadow = DesignTokens.CAPSULE_SHADOW_DP.dp

    /** Glyph ink on desktop toolbars: calm `#E2E2E2` dark, `#262626` light. */
    val chromeInk: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_CHROME_INK_LIGHT_RGB else DesignTokens.DESKTOP_CHROME_INK_DARK_RGB,
    )

    val railCapsuleWidth = DesignTokens.RAIL_CAPSULE_WIDTH_DP.dp
    val railLanePadding = DesignTokens.RAIL_LANE_PADDING_DP.dp
    val railLaneWidth = DesignTokens.RAIL_LANE_WIDTH_DP.dp
    val railOuterPadding = DesignTokens.RAIL_OUTER_PADDING_DP.dp
    val railSlotRadius = DesignTokens.RAIL_SLOT_CORNER_RADIUS_DP.dp
    val railSlotShape: RoundedCornerShape = RoundedCornerShape(railSlotRadius)
    val headerControlSize = DesignTokens.HEADER_CONTROL_SIZE_DP.dp

    const val TOOL_GLYPH_GRID: Float = DesignTokens.TOOL_GLYPH_GRID
    const val TOOL_GLYPH_STROKE_UNITS: Float = DesignTokens.TOOL_GLYPH_STROKE_UNITS

    val headerHeight = DesignTokens.HEADER_HEIGHT_DP.dp
    val headerGlyphSize = 20.dp
    val statusHeight = DesignTokens.DESKTOP_STATUS_HEIGHT_DP.dp
    val glyphStroke = DesignTokens.GLYPH_STROKE_DP.dp
    val pageShadow = DesignTokens.PAGE_SHADOW_DP.dp

    /** Realistic page drop shadow colour on the `#222222` / `#C8CCD2` desk. */
    val pageShadowColor: Color get() = tokenColour(
        if (light) DesignTokens.DESKTOP_PAGE_SHADOW_LIGHT_RGB else DesignTokens.DESKTOP_PAGE_SHADOW_DARK_RGB,
    )

    val inter: FontFamily = FontFamily(
        Font("fonts/inter_regular.ttf", FontWeight.Normal, FontStyle.Normal),
        Font("fonts/inter_medium.ttf", FontWeight.Medium, FontStyle.Normal),
        Font("fonts/inter_bold.ttf", FontWeight.Bold, FontStyle.Normal),
    )

    val typography: Typography = Typography().let { base ->
        Typography(
            displayLarge = base.displayLarge.copy(fontFamily = inter),
            displayMedium = base.displayMedium.copy(fontFamily = inter),
            displaySmall = base.displaySmall.copy(fontFamily = inter),
            headlineLarge = base.headlineLarge.copy(fontFamily = inter),
            headlineMedium = base.headlineMedium.copy(fontFamily = inter),
            headlineSmall = base.headlineSmall.copy(fontFamily = inter),
            titleLarge = base.titleLarge.copy(fontFamily = inter),
            titleMedium = base.titleMedium.copy(fontFamily = inter),
            titleSmall = base.titleSmall.copy(fontFamily = inter),
            bodyLarge = base.bodyLarge.copy(fontFamily = inter),
            bodyMedium = base.bodyMedium.copy(fontFamily = inter),
            bodySmall = base.bodySmall.copy(fontFamily = inter),
            labelLarge = base.labelLarge.copy(fontFamily = inter),
            labelMedium = base.labelMedium.copy(fontFamily = inter),
            labelSmall = base.labelSmall.copy(fontFamily = inter),
        )
    }

    val numeric = desktopStyle(12, FontWeight.Medium, 16, tabular = true)
    val label = desktopStyle(12, FontWeight.Normal, 16)
    val title = desktopStyle(18, FontWeight.Medium, 24)
    val inspectorTitle = desktopStyle(16, FontWeight.Medium, 20)
    val body = desktopStyle(13, FontWeight.Normal, 18)
    val tab = desktopStyle(12, FontWeight.Medium, 16)
    val field = desktopStyle(12, FontWeight.Normal, 16, tabular = true)
    val eyebrow = desktopStyle(11, FontWeight.Medium, 14).copy(letterSpacing = 0.8.sp)
    val slotBadge = desktopStyle(9, FontWeight.Medium, 10, tabular = true)
    val handleLabel = desktopStyle(11, FontWeight.Medium, 12)
    val heading = desktopStyle(13, FontWeight.Medium, 18)
    val subtitle = desktopStyle(15, FontWeight.Medium, 20)

    /** Effective RGB of the outer chrome band (used by Win32 DWM title bar). */
    val bandRgb: Int get() =
        if (light) DesignTokens.DESKTOP_BAND_LIGHT_RGB else DesignTokens.DESKTOP_BAND_DARK_RGB

    /** [bandRgb] in Win32 `COLORREF` order (`0x00BBGGRR`). */
    val bandColourRef: Int get() = colourRef(bandRgb)

    /** Effective RGB of the alternate chrome band (`#252525` dark, `#E4E4E4` light). */
    val bandAltRgb: Int get() =
        if (light) DesignTokens.DESKTOP_BAND_ALT_LIGHT_RGB else DesignTokens.DESKTOP_BAND_ALT_DARK_RGB

    /** [bandAltRgb] in Win32 `COLORREF` order (`0x00BBGGRR`). */
    val bandAltColourRef: Int get() = colourRef(bandAltRgb)

    /** Effective RGB of the unified title/menu bar (`#222222` dark, `#E4E4E4` light). */
    val headerBandRgb: Int get() =
        if (light) DesignTokens.DESKTOP_HEADER_LIGHT_RGB else DesignTokens.DESKTOP_HEADER_DARK_RGB

    /** [headerBandRgb] in Win32 `COLORREF` order (`0x00BBGGRR`). */
    val headerBandColourRef: Int get() = colourRef(headerBandRgb)

    /** Desktop desk colour in Win32 `COLORREF` order (matches window border). */
    val deskColourRef: Int get() = colourRef(
        if (light) DesignTokens.DESKTOP_DESK_LIGHT_RGB else DesignTokens.DESKTOP_DESK_DARK_RGB,
    )

    /** Desktop chrome ink in Win32 `COLORREF` order. */
    val inkColourRef: Int get() = colourRef(
        if (light) DesignTokens.DESKTOP_INK_LIGHT_RGB else DesignTokens.DESKTOP_INK_DARK_RGB,
    )

    fun blendRgb(rgb: Int, alpha: Float, over: Int): Int {
        fun channel(shift: Int): Int {
            val src = (rgb shr shift) and 0xFF
            val dst = (over shr shift) and 0xFF
            return (src * alpha + dst * (1f - alpha)).toInt().coerceIn(0, 255) shl shift
        }
        return channel(16) or channel(8) or channel(0)
    }

    val card: Color get() = activeSlot.copy(alpha = if (light) CARD_ALPHA_LIGHT else CARD_ALPHA)
    const val CARD_ALPHA: Float = 0.22f
    const val CARD_ALPHA_LIGHT: Float = 0.55f

    /** Dark ink for canvas cursors rendered over white paper in either theme. */
    val pointerInk: Color = tokenColour(DesignTokens.INK_LIGHT_RGB)

    /** Outer light halo paired with [pointerInk] for the dual-contrast eraser circle cursor. */
    val pointerHalo: Color = Color.White.copy(alpha = 0.80f)

    /** Paper sheet white for page/graph previews inside inspector/settings cards. */
    val previewPaper: Color = tokenColour(0xFFFFFF)

    fun colourRef(rgb: Int): Int =
        ((rgb and 0xFF) shl 16) or (rgb and 0xFF00) or ((rgb shr 16) and 0xFF)

    private val lightScheme = lightColorScheme(
        primary = tokenColour(DesignTokens.DESKTOP_ACCENT_LIGHT_RGB),
        onPrimary = tokenColour(DesignTokens.DESKTOP_ON_ACCENT_LIGHT_RGB),
        secondary = tokenColour(DesignTokens.DESKTOP_ACCENT_LIGHT_RGB),
        onSecondary = tokenColour(DesignTokens.DESKTOP_ON_ACCENT_LIGHT_RGB),
        background = tokenColour(DesignTokens.DESKTOP_DESK_LIGHT_RGB),
        onBackground = tokenColour(DesignTokens.DESKTOP_INK_LIGHT_RGB),
        surface = tokenColour(DesignTokens.DESKTOP_SURFACE_LIGHT_RGB),
        onSurface = tokenColour(DesignTokens.DESKTOP_INK_LIGHT_RGB),
        surfaceVariant = tokenColour(DesignTokens.DESKTOP_BAND_LIGHT_RGB),
        onSurfaceVariant = tokenColour(DesignTokens.DESKTOP_INK_SECONDARY_LIGHT_RGB),
        surfaceContainer = tokenColour(DesignTokens.DESKTOP_CONTROL_LIGHT_RGB),
        surfaceContainerHigh = tokenColour(DesignTokens.DESKTOP_ACTIVE_SLOT_LIGHT_RGB),
        surfaceContainerHighest = tokenColour(DesignTokens.DESKTOP_ACTIVE_SLOT_LIGHT_RGB),
        outline = tokenColour(DesignTokens.DESKTOP_BORDER_LIGHT_RGB),
        outlineVariant = tokenColour(DesignTokens.DESKTOP_BORDER_SUBTLE_LIGHT_RGB),
    )

    val chromeScheme = darkColorScheme(
        primary = tokenColour(DesignTokens.DESKTOP_ACCENT_DARK_RGB),
        onPrimary = tokenColour(DesignTokens.DESKTOP_ON_ACCENT_DARK_RGB),
        secondary = tokenColour(DesignTokens.DESKTOP_ACCENT_DARK_RGB),
        onSecondary = tokenColour(DesignTokens.DESKTOP_ON_ACCENT_DARK_RGB),
        background = tokenColour(DesignTokens.DESKTOP_DESK_DARK_RGB),
        onBackground = tokenColour(DesignTokens.DESKTOP_INK_DARK_RGB),
        surface = tokenColour(DesignTokens.DESKTOP_SURFACE_DARK_RGB),
        onSurface = tokenColour(DesignTokens.DESKTOP_INK_DARK_RGB),
        surfaceVariant = tokenColour(DesignTokens.DESKTOP_BAND_DARK_RGB),
        onSurfaceVariant = tokenColour(DesignTokens.DESKTOP_INK_SECONDARY_DARK_RGB),
        surfaceContainer = tokenColour(DesignTokens.DESKTOP_CONTROL_DARK_RGB),
        surfaceContainerHigh = tokenColour(DesignTokens.DESKTOP_ACTIVE_SLOT_DARK_RGB),
        surfaceContainerHighest = tokenColour(DesignTokens.DESKTOP_ACTIVE_SLOT_DARK_RGB),
        outline = tokenColour(DesignTokens.DESKTOP_BORDER_DARK_RGB),
        outlineVariant = tokenColour(DesignTokens.DESKTOP_BORDER_SUBTLE_DARK_RGB),
    )

    @Composable
    fun Apply(content: @Composable () -> Unit) {
        val focusVisibility = remember { DesktopFocusVisibilityState() }
        MaterialTheme(
            colorScheme = if (light) lightScheme else chromeScheme,
            typography = typography,
        ) {
            CompositionLocalProvider(
                LocalIndication provides NoDesktopIndication,
                LocalDesktopFocusVisibility provides focusVisibility,
                LocalKeyboardFocusVisible provides focusVisibility.visible,
                content = content,
            )
        }
    }

    private fun desktopStyle(size: Int, weight: FontWeight, line: Int, tabular: Boolean = false): TextStyle =
        TextStyle(
            fontFamily = inter,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = line.sp,
            fontFeatureSettings = if (tabular) "tnum" else null,
        )

    fun tokenColour(rgb: Int, alpha: Float = 1f): Color = Color(
        red = ((rgb shr 16) and 0xFF) / 255f,
        green = ((rgb shr 8) and 0xFF) / 255f,
        blue = (rgb and 0xFF) / 255f,
        alpha = alpha,
    )
}

/** Strict 4 dp spacing scale for desktop panels, rows and controls. */
internal object DesktopSpacing {
    val space1 = DesignTokens.DesktopSpacing.SPACE_1_DP.dp
    val space2 = DesignTokens.DesktopSpacing.SPACE_2_DP.dp
    val space3 = DesignTokens.DesktopSpacing.SPACE_3_DP.dp
    val space4 = DesignTokens.DesktopSpacing.SPACE_4_DP.dp
    val space6 = DesignTokens.DesktopSpacing.SPACE_6_DP.dp
}

/** Zero-op indication installed via [LocalIndication] so desktop never draws Android ripples. */
internal object NoDesktopIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

/** Tracks whether the last focus movement came from keyboard navigation (`:focus-visible`). */
internal class DesktopFocusVisibilityState(initialVisible: Boolean = false) {
    var visible by mutableStateOf(initialVisible)
        private set

    fun onPointerPress() {
        visible = false
    }

    fun onKeyboardNavigation() {
        visible = true
    }
}

internal val LocalDesktopFocusVisibility = compositionLocalOf { DesktopFocusVisibilityState() }
internal val LocalKeyboardFocusVisible = compositionLocalOf { false }
