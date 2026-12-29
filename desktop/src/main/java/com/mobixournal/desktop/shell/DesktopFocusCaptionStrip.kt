package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.appIcon
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.BandEdge
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.bandDivider
import com.mobixournal.desktop.tools.bandSurface

internal val FOCUS_CAPTION_HEIGHT = 28.dp

/**
 * Slim caption strip shown only in windowed Focus mode so the window stays draggable, keeps native
 * Windows `— □ ×` controls clear of the floating deck, and offers a one-click Full screen toggle.
 */
@Composable
internal fun DesktopFocusCaptionStrip(
    tab: DesktopTab,
    customTitleBar: CustomTitleBarHandle?,
    onToggleFullScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hitRegion = remember { TitleBarHitRegion() }
    val icon = remember(customTitleBar != null) { if (customTitleBar != null) appIcon() else null }
    Box(
        modifier
            .fillMaxWidth()
            .height(FOCUS_CAPTION_HEIGHT)
            .bandSurface(DesktopTheme.headerBand)
            .bandDivider(BandEdge.BOTTOM, DesktopTheme.seam)
            .titleBarHitTest(customTitleBar, hitRegion, activeMenuState = false)
            .padding(
                start = MenuBarMetrics.edgePadding,
                end = if (customTitleBar != null) 0.dp else 4.dp,
            ),
    ) {
        if (customTitleBar != null) {
            Row(
                Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (customTitleBar.leftInsetDp > 0.dp) Spacer(Modifier.width(customTitleBar.leftInsetDp))
                if (icon != null) {
                    Image(
                        painter = icon,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Row(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = if (customTitleBar != null) 180.dp else 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "${tab.title} \u2014 MobiXournal",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (tab.isDirty) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(DesktopTheme.accent, CircleShape),
                )
            }
        }
        Row(
            Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopIconButton(
                description = "Enter full screen",
                onClick = onToggleFullScreen,
                size = 24.dp,
                shortcut = "F11",
                modifier = Modifier.onGloballyPositioned { hitRegion.rightRect = it.boundsInParent() },
            ) {
                Canvas(Modifier.size(13.dp)) {
                    drawDesktopChromeGlyph(DesktopChromeGlyph.FULLSCREEN, DesktopTheme.inkSecondary)
                }
            }
            if (customTitleBar != null) {
                Spacer(Modifier.width(4.dp))
                Spacer(Modifier.width(customTitleBar.rightInsetDp))
            }
        }
    }
}
