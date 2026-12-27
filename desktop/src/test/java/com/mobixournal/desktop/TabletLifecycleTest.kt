package com.mobixournal.desktop

import com.mobixournal.desktop.ink.InkUser32
import com.mobixournal.desktop.ink.PenSource
import com.mobixournal.desktop.ink.TabletAction
import com.mobixournal.desktop.ink.TabletEvent
import com.mobixournal.desktop.ink.TabletLifecycle
import com.mobixournal.desktop.ink.TabletTimerKind
import com.mobixournal.desktop.ink.WintabDeviceSignature
import com.mobixournal.desktop.settings.PenStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletLifecycleTest {

    private fun sig(
        pressureMax: Int = 16383,
        pktRate: Int = 400,
        name: String = "GAOMON WH851",
        sysOrgY: Int = 0,
        sysExtY: Int = 1440,
        deviceCount: Int = 1,
        deviceIndex: Int = 0,
    ) = WintabDeviceSignature(
        deviceCount = deviceCount,
        deviceIndex = deviceIndex,
        deviceName = name,
        pressureMax = pressureMax,
        pktRate = pktRate,
        sysOrgY = sysOrgY,
        sysExtY = sysExtY,
    )

    @Test
    fun `unplugged startup in automatic mode reports mouse rather than Windows Ink`() {
        val life = TabletLifecycle()
        val openActions = life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        assertEquals(listOf(TabletAction.OpenWintab), openActions)

        val failedActions = life.handle(TabletEvent.WintabOpenFailed)
        assertEquals(listOf(TabletAction.PublishSource(PenSource.MOUSE)), failedActions)
        assertFalse(life.hasWintab)
    }

    @Test
    fun `focus gain while unplugged without device change does not trigger retry storm`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpenFailed)

        assertTrue(life.handle(TabletEvent.WindowFocus(false)).isEmpty())
        assertTrue(life.handle(TabletEvent.WindowFocus(true)).isEmpty())
    }

    @Test
    fun `unrelated DBT_DEVNODES_CHANGED with unchanged signature is a no-op`() {
        val life = TabletLifecycle()
        val initial = sig()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(initial))

        val changeActions = life.handle(TabletEvent.DeviceChange(InkUser32.DBT_DEVNODES_CHANGED))
        assertEquals(
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, TabletLifecycle.DEVICE_ARRIVAL_DEBOUNCE_MS)),
            changeActions,
        )

        val fired = life.handle(TabletEvent.ReopenTimerFired(probeSignature = initial))
        assertTrue("unchanged signature must not tear down healthy Wintab context", fired.isEmpty())
        assertTrue(life.hasWintab)
    }

    @Test
    fun `WT_INFOCHANGE reopens even when previous signature looks identical or shifted`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig(pressureMax = 16383, pktRate = 400)))

        val infoActions = life.handle(TabletEvent.InfoChange)
        assertEquals(
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, TabletLifecycle.INFO_CHANGE_DEBOUNCE_MS)),
            infoActions,
        )

        val fired = life.handle(TabletEvent.ReopenTimerFired(probeSignature = sig(pressureMax = 8191, pktRate = 266)))
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            fired,
        )
    }

    @Test
    fun `device removal closes Wintab cleanly without retry spam`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig()))

        life.handle(TabletEvent.DeviceChange(InkUser32.DBT_DEVICEREMOVECOMPLETE))
        val closed = life.handle(TabletEvent.ReopenTimerFired(probeSignature = null))
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.PublishSource(PenSource.MOUSE),
                TabletAction.NotifyReconnect,
            ),
            closed,
        )
        assertFalse(life.hasWintab)

        // Subsequent absent probe must not schedule retries after removal.
        assertTrue(life.handle(TabletEvent.ReopenTimerFired(probeSignature = null)).isEmpty())
    }

    @Test
    fun `WT_CTXCLOSE immediately lifts, closes, falls back and schedules recovery`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig()))

        val actions = life.handle(TabletEvent.ContextClosed)
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.PublishSource(PenSource.MOUSE),
                TabletAction.NotifyReconnect,
                TabletAction.ScheduleTimer(TabletTimerKind.REOPEN, TabletLifecycle.DEVICE_ARRIVAL_DEBOUNCE_MS),
            ),
            actions,
        )
        assertFalse(life.hasWintab)
    }

    @Test
    fun `proximity exit lifts immediately and entry refreshes pressure range`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig()))

        assertEquals(listOf(TabletAction.EmitSyntheticLift), life.handle(TabletEvent.Proximity(entering = false)))
        assertEquals(listOf(TabletAction.RefreshPressure), life.handle(TabletEvent.Proximity(entering = true)))
    }

    @Test
    fun `focus loss lifts and disables Wintab, focus gain re-enables and overlaps`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig()))

        assertEquals(
            listOf(
                TabletAction.EmitSyntheticLift,
                TabletAction.EnableWintab(enabled = false, bringToTop = false),
            ),
            life.handle(TabletEvent.WindowFocus(false)),
        )
        assertEquals(
            listOf(TabletAction.EnableWintab(enabled = true, bringToTop = true)),
            life.handle(TabletEvent.WindowFocus(true)),
        )
    }

    @Test
    fun `minimized geometry cancels area update and restored schedules debounced refresh`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig()))

        assertEquals(
            listOf(TabletAction.CancelTimer(TabletTimerKind.AREA_UPDATE)),
            life.handle(TabletEvent.GeometryChanged(minimized = true)),
        )
        assertEquals(
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.AREA_UPDATE, TabletLifecycle.AREA_DEBOUNCE_MS)),
            life.handle(TabletEvent.GeometryChanged(minimized = false)),
        )
        assertEquals(
            listOf(TabletAction.UpdateAreaAndMapping),
            life.handle(TabletEvent.AreaTimerFired(minimized = false)),
        )
        assertTrue(life.handle(TabletEvent.AreaTimerFired(minimized = true)).isEmpty())
    }

    @Test
    fun `real Windows Ink pen promotes mouse source to INK when Wintab is absent`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpenFailed)

        assertEquals(listOf(TabletAction.PublishSource(PenSource.INK)), life.handle(TabletEvent.InkPenSeen))
        assertTrue(life.inkPenSeen)
    }

    @Test
    fun `manual reconnect forces clean close, open and notify`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(sig()))

        val actions = life.handle(TabletEvent.ManualReconnect)
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.REOPEN),
                TabletAction.CancelTimer(TabletTimerKind.PRESSURE_REFRESH),
                TabletAction.CancelTimer(TabletTimerKind.AREA_UPDATE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            actions,
        )
    }
}
