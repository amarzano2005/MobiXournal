package com.mobixournal.ui.theme

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mobixournal.design.DesignTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SectionEasing = CubicBezierEasing(
    DesignTokens.SectionMotion.EASING_X1,
    DesignTokens.SectionMotion.EASING_Y1,
    DesignTokens.SectionMotion.EASING_X2,
    DesignTokens.SectionMotion.EASING_Y2,
)

/**
 * Smoothly resizes a leaf container (such as a dynamic list or pill) when its children change
 * without a competing child [SmoothExpandVisibility] or [AnimatedContent] `SizeTransform`.
 */
internal fun Modifier.smoothContainerSize(): Modifier =
    animateContentSize(
        animationSpec = tween(DesignTokens.SectionMotion.SIZE_MS, easing = SectionEasing),
    )

/** Balanced crossfade (with optional animated height) for inline section/label transitions. */
internal fun <S> AnimatedContentTransitionScope<S>.smoothSectionTransform(
    animateSize: Boolean = true,
): ContentTransform {
    val crossfade = fadeIn(
        tween(DesignTokens.SectionMotion.FADE_IN_MS, easing = SectionEasing),
    ) togetherWith fadeOut(
        tween(DesignTokens.SectionMotion.FADE_OUT_MS, easing = SectionEasing),
    )
    return if (animateSize) {
        crossfade using SizeTransform(clip = false) { _, _ ->
            tween<IntSize>(DesignTokens.SectionMotion.SIZE_MS, easing = SectionEasing)
        }
    } else {
        crossfade using null
    }
}

/** Shared top-anchored vertical expand/shrink with balanced fade for conditional form blocks. */
@Composable
internal fun SmoothExpandVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(DesignTokens.SectionMotion.FADE_IN_MS, easing = SectionEasing)) +
            expandVertically(
                tween(DesignTokens.SectionMotion.SIZE_MS, easing = SectionEasing),
                expandFrom = Alignment.Top,
            ),
        exit = fadeOut(tween(DesignTokens.SectionMotion.FADE_OUT_MS, easing = SectionEasing)) +
            shrinkVertically(
                tween(DesignTokens.SectionMotion.COLLAPSE_MS, easing = SectionEasing),
                shrinkTowards = Alignment.Top,
            ),
    ) {
        content()
    }
}

/**
 * The **one edge** a floating surface wears.
 *
 * The fill that ties a pop-up to its bar is also what lets it dissolve into the surface it hangs
 * over: over the true-black desk, a charcoal panel at [ModernTheme.floatingSurface]'s alpha is a
 * panel with nothing between it and the desk behind. The cue is this hairline, drawn in the ambient
 * surface's own ink ([rememberMenuRimColor]) — so it is an edge in the light theme and in the dark
 * one — *after* the surface's content, so it reads as the panel's own boundary rather than as
 * something behind it, and shaded along its length (bright at the top, faint at the bottom) so the
 * panel reads as lit from above instead of as an outlined box.
 *
 * It lives here, once, because every floating surface draws it: the pop-ups (`ToolbarMenu`), the
 * action bars ([FloatingSurface]) and the STEM editors ([FloatingDialog]) used to be one material
 * with **three** edges — a rim on the menus, a flat 1dp border on the selection bar and nothing at
 * all on the table/region/text bars, which is what made the table bar read as a plate lying
 * on the page rather than a pane of glass over it.
 *
 * A raised shadow is deliberately **not** the cue for a pop-up: its window is only as large as the
 * panel, so the blur has nowhere to fall and lands *inside* the panel's own top edge (measured on
 * the device: a 14dp elevated menu painted a grey wash over its first rows). A rim reads the same on
 * all four edges. The bars keep their shadow, because they live in the window and have room for it.
 */
@Composable
internal fun Modifier.floatingRim(
    cornerRadius: Dp = ModernTheme.panelCornerRadiusDp,
): Modifier {
    val rim = rememberMenuRimColor()
    val alphaTop = rememberMenuRimAlphaTop()
    val alphaBottom = rememberMenuRimAlphaBottom()
    val radiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    return drawWithCache {
        val width = MENU_RIM_WIDTH.toPx()
        val outerBrush = Brush.verticalGradient(
            colors = listOf(rim.copy(alpha = alphaTop), rim.copy(alpha = alphaBottom)),
            startY = 0f,
            endY = size.height,
        )
        val outerTopLeft = Offset(width / 2f, width / 2f)
        val outerSize = Size(size.width - width, size.height - width)
        val outerRadius = CornerRadius(radiusPx)
        val outerStroke = Stroke(width = width)
        val innerWidth = width * DesignTokens.RIM_INNER_WIDTH_SCALE
        val innerInset = width + innerWidth / 2f
        val drawInner = size.width > innerInset * 2 && size.height > innerInset * 2
        val innerBrush = if (drawInner) {
            Brush.verticalGradient(
                colors = listOf(
                    rim.copy(alpha = alphaTop * DesignTokens.RIM_INNER_ALPHA_SCALE),
                    rim.copy(alpha = alphaBottom * DesignTokens.RIM_INNER_ALPHA_SCALE),
                ),
                startY = 0f,
                endY = size.height,
            )
        } else {
            null
        }
        val innerTopLeft = Offset(innerInset, innerInset)
        val innerSize = Size(size.width - innerInset * 2, size.height - innerInset * 2)
        val innerRadius = CornerRadius(maxOf(0f, radiusPx - width))
        val innerStroke = Stroke(width = innerWidth)
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = outerBrush,
                topLeft = outerTopLeft,
                size = outerSize,
                cornerRadius = outerRadius,
                style = outerStroke,
            )
            if (innerBrush != null) {
                drawRoundRect(
                    brush = innerBrush,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    cornerRadius = innerRadius,
                    style = innerStroke,
                )
            }
        }
    }
}

/** [floatingRim]'s stroke, for a surface that already holds its own ink and radius. */
internal fun DrawScope.drawFloatingRim(
    cornerRadiusPx: Float,
    rim: Color,
    alphaTop: Float = MENU_RIM_ALPHA_TOP,
    alphaBottom: Float = MENU_RIM_ALPHA_BOTTOM,
) {
    val width = MENU_RIM_WIDTH.toPx()
    // Half a hairline in from the edge: a stroke straddles its path, and the outer half would be
    // wasted on the corner's own curve.
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                rim.copy(alpha = alphaTop),
                rim.copy(alpha = alphaBottom),
            ),
            startY = 0f,
            endY = size.height,
        ),
        topLeft = Offset(width / 2f, width / 2f),
        size = Size(size.width - width, size.height - width),
        cornerRadius = CornerRadius(cornerRadiusPx),
        style = Stroke(width = width),
    )
    // Soft inner transition that feathers the outer border seamlessly into the transparent central fill
    val innerWidth = width * DesignTokens.RIM_INNER_WIDTH_SCALE
    val innerInset = width + innerWidth / 2f
    if (size.width > innerInset * 2 && size.height > innerInset * 2) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    rim.copy(alpha = alphaTop * DesignTokens.RIM_INNER_ALPHA_SCALE),
                    rim.copy(alpha = alphaBottom * DesignTokens.RIM_INNER_ALPHA_SCALE),
                ),
                startY = 0f,
                endY = size.height,
            ),
            topLeft = Offset(innerInset, innerInset),
            size = Size(size.width - innerInset * 2, size.height - innerInset * 2),
            cornerRadius = CornerRadius(maxOf(0f, cornerRadiusPx - width)),
            style = Stroke(width = innerWidth),
        )
    }
}

/** The rim's thickness — one hairline, drawn inside the surface's edge (a shared token). */
internal val MENU_RIM_WIDTH = DesignTokens.RIM_WIDTH_DP.dp

/**
 * How long a floating surface stays composed once it closes: the closing spring draws it back and the
 * fade lands at [DesignTokens.GlassMotion.FADE_OUT_MS], so the window is held for
 * [DesignTokens.GlassMotion.EXIT_HOLD_MS] — long enough for the return to read, short enough that
 * dismissing a menu feels like the menu getting out of the way.
 */
const val FLOATING_EXIT_MS = DesignTokens.GlassMotion.EXIT_HOLD_MS

/**
 * Whether the floating surface being composed is on its way **out**. [DialogPresence] provides it while
 * a surface plays its closing half — a dialog's window or a pop-up's — so [liquidGlassSpringAnimation]
 * can run the animation backwards before that window is taken away. Reading it as the default is what
 * makes the departure automatic: a surface cannot forget the return half because it never asks for it.
 */
val LocalFloatingSurfaceClosing = compositionLocalOf { false }

/**
 * Crisp liquid-glass opening and closing animation for popups, bottom sheets, and dialogs: a
 * near-critically damped spring driving scale and role-appropriate anchor glide alongside an alpha
 * fade, with no splash overshoot. Always on — it is the app's own motion language.
 *
 * Apply it **before** the fill in the chain — `Modifier.liquidGlassSpringAnimation(…).background(…)` —
 * as the desktop's colour panel already does. Composed after `background`, the layer holds only the
 * panel's children: the fill and the rim land full-size and fully opaque and only the rows move.
 */
@Composable
fun Modifier.liquidGlassSpringAnimation(
    expanded: Boolean = !LocalFloatingSurfaceClosing.current,
    origin: TransformOrigin = TransformOrigin(0f, 0f),
    role: DesignTokens.GlassMotion.SurfaceRole = DesignTokens.GlassMotion.SurfaceRole.POPOVER,
): Modifier {
    val spec = DesignTokens.GlassMotion.spec(role)
    val slidePx = with(LocalDensity.current) { spec.slideDp.dp.toPx() }
    val progress = remember { Animatable(if (expanded) 0f else 1f) }
    val alpha = remember { Animatable(if (expanded) 0f else 1f) }

    val reducedMotion = rememberReducedMotion()
    LaunchedEffect(expanded, role, reducedMotion) {
        if (reducedMotion) {
            val target = if (expanded) 1f else 0f
            progress.snapTo(target)
            alpha.snapTo(target)
            return@LaunchedEffect
        }
        if (expanded) {
            progress.snapTo(0f)
            alpha.snapTo(0f)
            if (role == DesignTokens.GlassMotion.SurfaceRole.DIALOG) {
                // Let the first composition frame settle before starting the spring so heavy
                // overlays (e.g. Settings) do not drop their opening frames.
                withFrameNanos { }
            }
            launch {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = spec.openDamping,
                        stiffness = spec.openStiffness,
                    ),
                )
            }
            launch {
                alpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = spec.fadeInMs,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        } else {
            // The closing half runs backwards inside [FLOATING_EXIT_MS] so the window does not cut
            // off the departure mid-flight.
            launch {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = spec.closeDamping,
                        stiffness = spec.closeStiffness,
                    ),
                )
            }
            launch {
                alpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = spec.fadeOutMs,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        }
    }

    return this.graphicsLayer {
        val p = progress.value
        val s = spec.startScale + (1f - spec.startScale) * p
        scaleX = s
        scaleY = s
        translationY = DesignTokens.GlassMotion.slideDirectionSign(role, origin.pivotFractionY) * slidePx * (1f - p)
        this.alpha = alpha.value
        transformOrigin = origin
    }
}

/**
 * The one **floating surface**: the bars' glass
 * ([rememberFloatingSurfaceColor]) cut at the floating corner
 * ([ModernTheme.panelCornerRadiusDp]), with [floatingRim]'s edge and a shadow it has room to cast.
 *
 * Use it for everything the chrome puts *over* the page that is **not** a Material menu or dialog —
 * the action bars that come up with a selection and with the table/PDF-text/region tools.
 * The corners are the point as much as the fill: those bars used to ask for
 * `MaterialTheme.shapes.large` (16dp) or a 50% pill while every menu, badge and dialog turned at
 * 20dp, so "one floating surface, one corner" was true everywhere except where the user actually
 * touched it.
 */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ModernTheme.panelCornerRadiusDp),
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .then(if (shadowElevation > 0.dp) Modifier.shadow(shadowElevation, shape, clip = false) else Modifier)
            .clip(shape)
            .background(rememberFloatingSurfaceColor())
            .floatingRim()
            // The surface owns the air at its edge, not each caller: a bar that padded 2 dp itself put
            // its first chip on the 20 dp curve, which reads as a clipped corner rather than a margin.
            .padding(PanelEdgeAir),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/**
 * A Material [AlertDialog] wearing the **floating material** — the same fill, tint cancelled and
 * the same rim the menus and the action bars wear — so a STEM editor is not the one panel in the
 * app that is a plain card while everything around it is glass.
 *
 * The container colour comes from `DialogTokens.ContainerColor`, which resolves to the **ambient**
 * `colorScheme.surface`, so overriding `surface` inside this scope is what makes Material's own
 * dialog shell take the floating fill: there is no `containerColor` on the public `AlertDialog`
 * overload this app uses. `surfaceTint` is pinned to the same colour for the same reason it is in
 * [com.mobixournal.ui.ToolbarMenu] — the container's elevation is painted as a tint wash, and a
 * wash of the fill over the fill is a no-op.
 *
 * The dialog keeps its own scrim, so it is *nearly* the same picture as an opaque card over a
 * dimmed page; what changes is that the panel is now the app's material rather than Material's
 * default one, and it carries the family's edge.
 */
@Composable
fun FloatingDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    containerColor: Color = ModernTheme.glassSurface(chromeIsDark()).copy(alpha = 0.90f),
    shape: Shape = AlertDialogDefaults.shape,
) {
    val surface = containerColor
    val scheme = MaterialTheme.colorScheme
    val policy = LocalChromeLayoutPolicy.current
    val resolvedProperties = if (policy.isCompact && properties.usePlatformDefaultWidth) {
        DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            securePolicy = properties.securePolicy,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = properties.decorFitsSystemWindows,
        )
    } else {
        properties
    }
    val sizeModifier = if (policy.isCompact && properties.usePlatformDefaultWidth) {
        Modifier.widthIn(max = policy.dialogMaxWidthDp.dp).fillMaxWidth(policy.dialogWidthFraction)
    } else {
        Modifier
    }
    MaterialTheme(colorScheme = scheme.copy(surface = surface, surfaceTint = surface)) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            containerColor = surface,
            shape = shape,
            modifier = modifier
                .then(sizeModifier)
                .liquidGlassSpringAnimation(
                    expanded = !LocalFloatingSurfaceClosing.current,
                    origin = TransformOrigin(0.5f, 0.5f),
                    role = DesignTokens.GlassMotion.SurfaceRole.DIALOG,
                )
                .floatingRim(),
            properties = resolvedProperties,
            // No tonal wash: with `surface` and `surfaceTint` the same colour the RGB would survive it,
            // but the composite still stacks the tint's alpha over the fill's and lands the panel a
            // shade more opaque than the token. Zero elevation keeps the material exact.
            tonalElevation = 0.dp,
            icon = icon,
            title = title,
            text = text,
            confirmButton = confirmButton,
            dismissButton = dismissButton,
        )
    }
}

/**
 * In-window modal glass dialog rendered inside the root overlay (`EditorOverlays` / `MainActivity`)
 * instead of an OS `AlertDialog` window, so dynamic internal expansions animate without
 * `WindowManager` resize jitter.
 */
@Composable
fun InWindowFloatingDialog(
    onDismissRequest: () -> Unit,
    widthModifier: Modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closing = LocalFloatingSurfaceClosing.current
    val scrimAlphaState = animateFloatAsState(
        targetValue = if (closing) 0f else ModalScrim.alpha,
        animationSpec = tween(
            if (closing) DesignTokens.GlassMotion.DIALOG_FADE_OUT_MS else DesignTokens.GlassMotion.DIALOG_FADE_IN_MS,
        ),
        label = "InWindowDialogScrim",
    )
    val scheme = MaterialTheme.colorScheme
    val dialogGlass = ModernTheme.glassSurface(chromeIsDark()).copy(alpha = 0.90f)
    val cardShape = AlertDialogDefaults.shape
    BackHandler(onBack = onDismissRequest)
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(ModalScrim.copy(alpha = scrimAlphaState.value)) }
            .pointerInput(Unit) { detectTapGestures { onDismissRequest() } }
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        MaterialTheme(colorScheme = scheme.copy(surface = dialogGlass, surfaceTint = dialogGlass)) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                Column(
                    Modifier
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .then(widthModifier)
                        .liquidGlassSpringAnimation(
                            expanded = !closing,
                            origin = TransformOrigin(0.5f, 0.5f),
                            role = DesignTokens.GlassMotion.SurfaceRole.DIALOG,
                        )
                        .clip(cardShape)
                        .background(dialogGlass, cardShape)
                        .floatingRim()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(24.dp)
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    content = content,
                )
            }
        }
    }
}

/**
 * Keeps a floating surface **composed** for as long as its closing animation takes — a dialog's window,
 * or a pop-up's.
 *
 * Both live in a window of their own, and Compose tears that window down the instant the caller stops
 * composing it — so a `visible` flag that flips to false used to make the panel vanish mid-frame while
 * its *opening* spring played in full. [DialogPresence] is the missing half: it watches the flag, tells
 * the surface inside that it is closing ([LocalFloatingSurfaceClosing], which
 * [liquidGlassSpringAnimation] reads as "expanded = false"), waits out [FLOATING_EXIT_MS], and only
 * then lets the content go. It reads the flag only — nothing here is dialog-specific — which is why the
 * toolbar's pop-ups gate their window with it too.
 *
 * Callers gate a dialog with it instead of `if (visible) { … }`:
 *
 * ```
 * DialogPresence(ui.showSaveAs) { SaveAsDialog(…) }
 * ```
 *
 * Nothing else about the dialog changes — it still composes immediately when the flag turns true, and
 * the scrim still swallows taps for the exit's ~130 ms, which is the interval in which the panel is
 * visibly leaving.
 */
@Composable
fun DialogPresence(visible: Boolean, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(visible) }
    var closing by remember { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    LaunchedEffect(visible, reducedMotion) {
        if (visible) {
            shown = true
            closing = false
        } else if (shown) {
            if (reducedMotion) {
                shown = false
                closing = false
            } else {
                closing = true
                delay(FLOATING_EXIT_MS.toLong())
                shown = false
                closing = false
            }
        }
    }
    if (shown) {
        CompositionLocalProvider(LocalFloatingSurfaceClosing provides closing) { content() }
    }
}

/**
 * The subject of a dialog gated on a nullable state (`flag != null`).
 *
 * [DialogPresence] keeps a dialog composed while it closes, and by then the flag has already cleared —
 * so the dialog needs the value it was opened *with*, not the one the state holds now. This holds the
 * last non-null one for exactly as long as that composition lives: no state write, so it cannot loop a
 * recomposition, and the value is forgotten the moment the window really goes.
 */
@Composable
fun <T : Any> rememberClosingArgument(value: T?): T? {
    val held = remember { HeldValue<T>() }
    if (value != null) held.value = value
    return held.value
}

/** A plain cell [rememberClosingArgument] writes into — deliberately not snapshot state. */
private class HeldValue<T> {
    var value: T? = null
}

/**
 * Standard hairline [BorderStroke] for interactive pills, chips, keys, and tonal buttons sitting
 * inside an Android glass surface (`FloatingSurface`, `ToolbarPopup`, `FloatingDialog`, inspector).
 */
@Composable
fun rememberGlassControlBorder(
    selected: Boolean = false,
    focused: Boolean = false,
    accentAlpha: Float = 0.65f,
): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    val color = when {
        focused -> scheme.primary
        selected -> scheme.primary.copy(alpha = accentAlpha)
        else -> ModernTheme.hairlineBorder(chromeIsDark())
    }
    return BorderStroke(DesignTokens.RIM_WIDTH_DP.dp, color)
}

/**
 * Applies the standard hairline border around [shape] for interactive controls inside Android glass
 * surfaces so darker/tonal fills stay separated from the glass behind them.
 */
@Composable
fun Modifier.glassControlBorder(
    shape: Shape,
    selected: Boolean = false,
    focused: Boolean = false,
    accentAlpha: Float = 0.65f,
): Modifier = border(rememberGlassControlBorder(selected, focused, accentAlpha), shape)

/**
 * Shared glass-native filter chip replacing raw Material `FilterChip` inside Android glass
 * surfaces (`FloatingDialog`, `FloatingSurface`, `ToolbarPopup`).
 */
@Composable
fun GlassFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = when {
        !enabled -> scheme.surfaceVariant.copy(alpha = 0.18f)
        selected -> scheme.primaryContainer
        else -> scheme.surfaceVariant.copy(alpha = 0.28f)
    }
    val fg = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
        selected -> scheme.onPrimaryContainer
        else -> scheme.onSurfaceVariant
    }
    Surface(
        shape = shape,
        color = bg,
        border = rememberGlassControlBorder(selected = selected && enabled),
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(shape)
            .semantics { role = Role.Checkbox }
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides fg) {
                label()
            }
        }
    }
}
