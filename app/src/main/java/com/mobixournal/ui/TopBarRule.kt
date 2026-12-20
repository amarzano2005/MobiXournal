package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark

/**
 * The subtle dot separator between tool groups in the header and secondary toolbar.
 *
 * Uses the shared [DesignTokens.TOOL_DIVIDER_DOT_SIZE_DP] diameter so Android and desktop draw the
 * exact same separator rhythm without rigid vertical rules crowding adjacent icons.
 *
 * @param air Horizontal breathing room placed on each side of the dot.
 */
@Composable
internal fun TopBarToolDivider(air: Dp = 6.dp) {
    Box(
        Modifier
            .padding(horizontal = air)
            .size(DesignTokens.TOOL_DIVIDER_DOT_SIZE_DP.dp)
            .background(ModernTheme.hairlineBorder(chromeIsDark()), CircleShape),
    )
}
