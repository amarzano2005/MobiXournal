package com.mobixournal.desktop.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mobixournal.desktop.shell.DesktopTab

/**
 * Triggers asynchronous `.mobix` page lookahead around the active tab's current page so scrolling
 * forward or backward meets warm pages instead of synchronous UI-thread decodes.
 */
@Composable
internal fun DesktopPagePrefetch(tab: DesktopTab) {
    val page = tab.page
    val count = tab.pageCount
    LaunchedEffect(tab.key, page, count) {
        if (count <= 0) return@LaunchedEffect
        val start = (page - 1).coerceAtLeast(0)
        val end = (page + 2).coerceAtMost(count - 1)
        if (end >= start) {
            tab.document.source.prefetch(start..end)
        }
    }
}
