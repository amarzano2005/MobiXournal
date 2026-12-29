package com.mobixournal.ui

import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberFloatingSurfaceColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal fun pageLabel(currentPage: Int, pageCount: Int): String =
    "${(currentPage + 1).coerceAtMost(pageCount)} / $pageCount"

/** True when the document has more than one page and the viewport pill should show `current / total`. */
internal fun shouldShowPageCounter(pageCount: Int): Boolean = pageCount > 1

/**
 * [zoom] as a whole percentage — `100%`, `125%` — for the canvas's zoom badge.
 */
fun zoomLabel(zoom: Float): String = "${(zoom * 100).roundToInt()}%"

/**
 * The badges' corner as a Compose [Alignment]: the bottom row of the canvas, on the edge **opposite
 * the Main Toolbar**.
 *
 * There is no placement setting behind this any more. The rail owns one vertical edge already, so
 * the only side that is actually free is the other one — and it is also the side the writing hand is
 * not on, which is the whole point of a handedness choice: dock the rail left (right-handed) and the
 * badges go bottom-right; dock it right (left-handed) and they move bottom-left to match. One rule,
 * and the pair never sits under the tools or under the palm.
 */
fun pageCounterAlignment(toolbarPosition: ToolbarPosition): Alignment = when (toolbarPosition) {
    ToolbarPosition.LEFT -> Alignment.BottomEnd
    ToolbarPosition.RIGHT -> Alignment.BottomStart
}

/**
 * The always-visible position badge: "page X of Y".
 *
 * It sits over the canvas rather than in the top bar so it survives full-page mode, where the whole bar
 * is hidden. [currentPage] is 0-based (as [PaneState.currentPage] is); the label adds the 1.
 */
@Composable
fun PageCounter(
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(BADGE_CORNER)
    val dark = chromeIsDark()
    Surface(
        modifier = modifier,
        shape = shape,
        color = rememberFloatingSurfaceColor(),
        border = BorderStroke(DesignTokens.HAIRLINE_STROKE_WIDTH_DP.dp, ModernTheme.hairlineBorder(dark)),
        tonalElevation = 0.dp,
        shadowElevation = DesignTokens.CAPSULE_SHADOW_DP.dp,
    ) {
        Text(
            text = pageLabel(currentPage, pageCount),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * Compact single-line frosted viewport pill combining page counter and clickable zoom reset
 * (`1 / 1 · 100%`), halving vertical canvas occlusion compared to stacked badges.
 */
@Composable
fun CompactViewportPill(
    currentPage: Int,
    pageCount: Int,
    zoom: Float,
    focused: Boolean,
    onResetZoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(BADGE_CORNER)
    val dark = chromeIsDark()
    val colors = MaterialTheme.colorScheme
    val pageInk = if (focused) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.72f)
    val zoomInk = if (focused) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.72f)
    Surface(
        modifier = modifier,
        shape = shape,
        color = rememberFloatingSurfaceColor(),
        border = BorderStroke(DesignTokens.HAIRLINE_STROKE_WIDTH_DP.dp, ModernTheme.hairlineBorder(dark)),
        tonalElevation = 0.dp,
        shadowElevation = DesignTokens.CAPSULE_SHADOW_DP.dp,
    ) {
        val showPages = shouldShowPageCounter(pageCount)
        if (showPages) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = pageLabel(currentPage, pageCount),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = pageInk,
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                )
                Box(
                    modifier = Modifier
                        .size(DesignTokens.TOOL_DIVIDER_DOT_SIZE_DP.dp)
                        .background(ModernTheme.hairlineBorder(dark), CircleShape),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(topEnd = BADGE_CORNER, bottomEnd = BADGE_CORNER))
                        .clickable(onClick = onResetZoom)
                        .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = zoomLabel(zoom),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = zoomInk,
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .clickable(onClick = onResetZoom)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = zoomLabel(zoom),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = zoomInk,
                )
            }
        }
    }
}

/** Corner of the frosted pill both badges wear. */
private val BADGE_CORNER = DesignTokens.CAPSULE_CORNER_RADIUS_DP.dp

/**
 * The always-visible zoom badge: [PageCounter]'s twin, stacked directly above it so the two read as
 * one control rather than two loose chips. It is the only place the zoom factor is printed, since the
 * rail's percentage slot is retired, and tapping it resets the zoom to 100%.
 */
@Composable
fun ZoomBadge(
    zoom: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(BADGE_CORNER)
    val dark = chromeIsDark()
    Surface(
        // Clip before the click so the ripple stays inside the badge's rounded corners.
        modifier = modifier.clip(shape).clickable(onClick = onClick),
        shape = shape,
        color = rememberFloatingSurfaceColor(),
        border = BorderStroke(DesignTokens.HAIRLINE_STROKE_WIDTH_DP.dp, ModernTheme.hairlineBorder(dark)),
        tonalElevation = 0.dp,
        shadowElevation = DesignTokens.CAPSULE_SHADOW_DP.dp,
    ) {
        Text(
            text = zoomLabel(zoom),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
