package com.mobixournal.desktop.ink

import com.mobixournal.desktop.settings.PenStream

/** Timers owned by the HWND thread (`AWT-Windows`) for tablet lifecycle transitions. */
internal enum class TabletTimerKind {
    REOPEN,
    PRESSURE_REFRESH,
    AREA_UPDATE,
}

/** Discrete lifecycle inputs routed to [TabletLifecycle]. */
internal sealed interface TabletEvent {
    data class Open(val prefer: PenStream, val focused: Boolean) : TabletEvent
    data object ManualReconnect : TabletEvent
    data class DeviceChange(val wParam: Long) : TabletEvent
    data object InfoChange : TabletEvent
    data object ContextClosed : TabletEvent
    data class Proximity(val entering: Boolean) : TabletEvent
    data class WindowFocus(val focused: Boolean) : TabletEvent
    data class GeometryChanged(val minimized: Boolean) : TabletEvent
    data class ReopenTimerFired(val probeSignature: WintabDeviceSignature?) : TabletEvent
    data object PressureTimerFired : TabletEvent
    data class AreaTimerFired(val minimized: Boolean) : TabletEvent
    data class WintabOpened(val signature: WintabDeviceSignature) : TabletEvent
    data object WintabOpenFailed : TabletEvent
    data object InkPenSeen : TabletEvent
}

/** Side effects emitted by [TabletLifecycle] for `DesktopTablet` to execute on `AWT-Windows`. */
internal sealed interface TabletAction {
    data object OpenWintab : TabletAction
    data class CloseWintab(val emitSyntheticLift: Boolean) : TabletAction
    data class EnableWintab(val enabled: Boolean, val bringToTop: Boolean) : TabletAction
    data object EmitSyntheticLift : TabletAction
    data object RefreshPressure : TabletAction
    data object UpdateAreaAndMapping : TabletAction
    data class ScheduleTimer(val kind: TabletTimerKind, val delayMs: Int) : TabletAction
    data class CancelTimer(val kind: TabletTimerKind) : TabletAction
    data object NotifyReconnect : TabletAction
    data class PublishSource(val source: PenSource) : TabletAction
}

/**
 * Pure, JVM-testable state machine governing Wintab/Windows Ink hot-plug, focus, proximity,
 * geometry updates, and honest source reporting.
 */
internal class TabletLifecycle {

    var prefer: PenStream = PenStream.DEFAULT
        private set

    var focused: Boolean = true
        private set

    var hasWintab: Boolean = false
        private set

    var currentSignature: WintabDeviceSignature? = null
        private set

    var inkPenSeen: Boolean = false
        private set

    private var retryAllowed: Boolean = false
    private var attempt: Int = 0
    private var forceReopen: Boolean = false
    private var pendingFocusRetry: Boolean = false

    fun handle(event: TabletEvent): List<TabletAction> = when (event) {
        is TabletEvent.Open -> onOpen(event)
        TabletEvent.ManualReconnect -> onManualReconnect()
        is TabletEvent.DeviceChange -> onDeviceChange(event.wParam)
        TabletEvent.InfoChange -> onInfoChange()
        TabletEvent.ContextClosed -> onContextClosed()
        is TabletEvent.Proximity -> onProximity(event.entering)
        is TabletEvent.WindowFocus -> onWindowFocus(event.focused)
        is TabletEvent.GeometryChanged -> onGeometryChanged(event.minimized)
        is TabletEvent.ReopenTimerFired -> onReopenTimerFired(event.probeSignature)
        TabletEvent.PressureTimerFired ->
            if (hasWintab) listOf(TabletAction.RefreshPressure) else emptyList()
        is TabletEvent.AreaTimerFired ->
            if (!event.minimized && hasWintab) listOf(TabletAction.UpdateAreaAndMapping) else emptyList()
        is TabletEvent.WintabOpened -> onWintabOpened(event.signature)
        TabletEvent.WintabOpenFailed -> onWintabOpenFailed()
        TabletEvent.InkPenSeen -> onInkPenSeen()
    }

    private fun onOpen(event: TabletEvent.Open): List<TabletAction> {
        prefer = event.prefer
        focused = event.focused
        hasWintab = false
        currentSignature = null
        inkPenSeen = false
        retryAllowed = false
        attempt = 0
        forceReopen = false
        pendingFocusRetry = false
        return if (prefer == PenStream.INK) {
            listOf(TabletAction.PublishSource(PenSource.INK))
        } else {
            listOf(TabletAction.OpenWintab)
        }
    }

    private fun onWintabOpened(signature: WintabDeviceSignature): List<TabletAction> {
        hasWintab = true
        currentSignature = signature
        attempt = 0
        retryAllowed = false
        forceReopen = false
        pendingFocusRetry = false
        return buildList {
            add(TabletAction.PublishSource(PenSource.WINTAB))
            add(TabletAction.ScheduleTimer(TabletTimerKind.PRESSURE_REFRESH, PRESSURE_REFRESH_MS))
            if (!focused) add(TabletAction.EnableWintab(enabled = false, bringToTop = false))
        }
    }

    private fun onWintabOpenFailed(): List<TabletAction> {
        hasWintab = false
        currentSignature = null
        return listOf(TabletAction.PublishSource(fallbackSource()))
    }

    private fun onManualReconnect(): List<TabletAction> {
        attempt = 0
        retryAllowed = false
        forceReopen = false
        pendingFocusRetry = false
        return buildList {
            add(TabletAction.CancelTimer(TabletTimerKind.REOPEN))
            add(TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH))
            add(TabletAction.CancelTimer(TabletTimerKind.AREA_UPDATE))
            if (prefer == PenStream.INK) {
                add(TabletAction.EmitSyntheticLift)
                add(TabletAction.PublishSource(PenSource.INK))
                add(TabletAction.NotifyReconnect)
            } else {
                if (hasWintab) {
                    hasWintab = false
                    currentSignature = null
                    add(TabletAction.CloseWintab(emitSyntheticLift = true))
                }
                add(TabletAction.OpenWintab)
                add(TabletAction.NotifyReconnect)
            }
        }
    }

    private fun onDeviceChange(wParam: Long): List<TabletAction> {
        if (prefer == PenStream.INK) return emptyList()
        attempt = 0
        return if (wParam == InkUser32.DBT_DEVICEREMOVECOMPLETE) {
            retryAllowed = false
            pendingFocusRetry = false
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, DEVICE_REMOVE_DEBOUNCE_MS))
        } else {
            retryAllowed = true
            if (!focused && !hasWintab) pendingFocusRetry = true
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, DEVICE_ARRIVAL_DEBOUNCE_MS))
        }
    }

    private fun onInfoChange(): List<TabletAction> {
        if (prefer == PenStream.INK) return emptyList()
        retryAllowed = true
        attempt = 0
        forceReopen = true
        return listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, INFO_CHANGE_DEBOUNCE_MS))
    }

    private fun onContextClosed(): List<TabletAction> {
        hasWintab = false
        currentSignature = null
        retryAllowed = true
        attempt = 0
        forceReopen = false
        return listOf(
            TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH),
            TabletAction.CloseWintab(emitSyntheticLift = true),
            TabletAction.PublishSource(fallbackSource()),
            TabletAction.NotifyReconnect,
            TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, DEVICE_ARRIVAL_DEBOUNCE_MS),
        )
    }

    private fun onProximity(entering: Boolean): List<TabletAction> {
        if (!hasWintab) return emptyList()
        return if (entering) {
            listOf(TabletAction.RefreshPressure)
        } else {
            listOf(TabletAction.EmitSyntheticLift)
        }
    }

    private fun onWindowFocus(nextFocused: Boolean): List<TabletAction> {
        if (nextFocused == focused) return emptyList()
        focused = nextFocused
        if (nextFocused) {
            if (hasWintab) {
                return listOf(TabletAction.EnableWintab(enabled = true, bringToTop = true))
            }
            if (pendingFocusRetry && prefer != PenStream.INK) {
                pendingFocusRetry = false
                retryAllowed = true
                attempt = 0
                return listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, FOCUS_RETRY_MS))
            }
            return emptyList()
        }
        return if (hasWintab) {
            listOf(
                TabletAction.EmitSyntheticLift,
                TabletAction.EnableWintab(enabled = false, bringToTop = false),
            )
        } else {
            emptyList()
        }
    }

    private fun onGeometryChanged(minimized: Boolean): List<TabletAction> =
        if (minimized) {
            listOf(TabletAction.CancelTimer(TabletTimerKind.AREA_UPDATE))
        } else if (hasWintab) {
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.AREA_UPDATE, AREA_DEBOUNCE_MS))
        } else {
            emptyList()
        }

    private fun onReopenTimerFired(probeSignature: WintabDeviceSignature?): List<TabletAction> {
        if (prefer == PenStream.INK) return emptyList()
        // Case A: healthy context and signature unchanged — ignore unrelated PnP chatter.
        if (hasWintab && probeSignature != null && probeSignature == currentSignature && !forceReopen) {
            return emptyList()
        }
        // Case B: tablet disconnected.
        if (hasWintab && probeSignature == null) {
            hasWintab = false
            currentSignature = null
            forceReopen = false
            return listOf(
                TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.PublishSource(fallbackSource()),
                TabletAction.NotifyReconnect,
            )
        }
        // Case C: tablet arrived or parameters changed (pressureMax, rate, mapping, or WT_INFOCHANGE).
        if (probeSignature != null) {
            val wasOpen = hasWintab
            hasWintab = false
            currentSignature = null
            forceReopen = false
            return buildList {
                if (wasOpen) {
                    add(TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH))
                    add(TabletAction.CloseWintab(emitSyntheticLift = true))
                }
                add(TabletAction.OpenWintab)
                add(TabletAction.NotifyReconnect)
            }
        }
        // Case D: still absent; retry only when allowed by arrival / info-change / ctx-close.
        if (!retryAllowed) return emptyList()
        attempt++
        val nextDelay = reopenDelayMs(attempt)
        if (nextDelay == null) {
            retryAllowed = false
            return emptyList()
        }
        return listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, nextDelay))
    }

    private fun onInkPenSeen(): List<TabletAction> {
        inkPenSeen = true
        return if (!hasWintab && prefer == PenStream.AUTOMATIC) {
            listOf(TabletAction.PublishSource(PenSource.INK))
        } else {
            emptyList()
        }
    }

    private fun fallbackSource(): PenSource =
        if (prefer == PenStream.INK || inkPenSeen) PenSource.INK else PenSource.MOUSE

    companion object {
        const val INFO_CHANGE_DEBOUNCE_MS = 250
        const val DEVICE_ARRIVAL_DEBOUNCE_MS = 400
        const val DEVICE_REMOVE_DEBOUNCE_MS = 250
        const val FOCUS_RETRY_MS = 150
        const val PRESSURE_REFRESH_MS = 1000
        const val AREA_DEBOUNCE_MS = 150
    }
}

/** Backoff delays in ms after a device-tree change while a driver finishes initializing. */
internal fun reopenDelayMs(attempt: Int): Int? =
    when (attempt) {
        0 -> 400
        1 -> 1000
        2 -> 2000
        3 -> 4000
        else -> null
    }
