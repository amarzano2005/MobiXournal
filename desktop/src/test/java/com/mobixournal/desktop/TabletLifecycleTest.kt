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
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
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
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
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
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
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
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
                TabletAction.CancelTimer(TabletTimerKind.AREA_UPDATE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            actions,
        )
    }

    @Test
    fun `provisional signature drifting to 400Hz reopens automatically at first settle check`() {
        val life = TabletLifecycle()
        val provisional = sig(pressureMax = 8191, pktRate = 266)
        val full = sig(pressureMax = 16383, pktRate = 400)
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        val opened = life.handle(TabletEvent.WintabOpened(provisional))
        assertTrue(opened.contains(TabletAction.ScheduleTimer(TabletTimerKind.SIGNATURE_SETTLE, 1000)))

        val drift = life.handle(TabletEvent.SettleTimerFired(probeSignature = full, tipDown = false))
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            drift,
        )
        assertFalse(life.hasWintab)
    }

    @Test
    fun `settle steps escalate through 1000, 1500, 2500 and catch drift on later step`() {
        val life = TabletLifecycle()
        val provisional = sig(pressureMax = 8191, pktRate = 266)
        val full = sig(pressureMax = 16383, pktRate = 400)
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(provisional))

        assertEquals(
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.SIGNATURE_SETTLE, 1500)),
            life.handle(TabletEvent.SettleTimerFired(probeSignature = provisional, tipDown = false)),
        )
        val drift = life.handle(TabletEvent.SettleTimerFired(probeSignature = full, tipDown = false))
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            drift,
        )
    }

    @Test
    fun `stable signature stops settle timer cleanly after three checks`() {
        val life = TabletLifecycle()
        val stable = sig(pressureMax = 16383, pktRate = 400)
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(stable))

        assertEquals(
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.SIGNATURE_SETTLE, 1500)),
            life.handle(TabletEvent.SettleTimerFired(probeSignature = stable, tipDown = false)),
        )
        assertEquals(
            listOf(TabletAction.ScheduleTimer(TabletTimerKind.SIGNATURE_SETTLE, 2500)),
            life.handle(TabletEvent.SettleTimerFired(probeSignature = stable, tipDown = false)),
        )
        assertTrue(life.handle(TabletEvent.SettleTimerFired(probeSignature = stable, tipDown = false)).isEmpty())
    }

    @Test
    fun `signature drift while tip is down defers reopen until proximity exit`() {
        val life = TabletLifecycle()
        val provisional = sig(pressureMax = 8191, pktRate = 266)
        val full = sig(pressureMax = 16383, pktRate = 400)
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(provisional))

        assertEquals(
            listOf(TabletAction.RefreshPressure),
            life.handle(TabletEvent.SettleTimerFired(probeSignature = full, tipDown = true)),
        )
        assertTrue("must not tear down context mid-stroke", life.hasWintab)

        assertEquals(
            listOf(
                TabletAction.EmitSyntheticLift,
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            life.handle(TabletEvent.Proximity(entering = false)),
        )
        assertFalse(life.hasWintab)
    }

    @Test
    fun `slow handshake caught on proximity entry triggers immediate reopen`() {
        val life = TabletLifecycle()
        val provisional = sig(pressureMax = 8191, pktRate = 266)
        val full = sig(pressureMax = 16383, pktRate = 400)
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(provisional))

        val actions = life.handle(TabletEvent.Proximity(entering = true, probeSignature = full, tipDown = false))
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            actions,
        )
    }

    @Test
    fun `focus gain with drifted signature reopens active Wintab without retrying when unplugged`() {
        val life = TabletLifecycle()
        val provisional = sig(pressureMax = 8191, pktRate = 266)
        val full = sig(pressureMax = 16383, pktRate = 400)
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        life.handle(TabletEvent.WintabOpened(provisional))
        life.handle(TabletEvent.WindowFocus(false))

        val actions = life.handle(TabletEvent.WindowFocus(true, probeSignature = full))
        assertEquals(
            listOf(
                TabletAction.CancelTimer(TabletTimerKind.SIGNATURE_SETTLE),
                TabletAction.CloseWintab(emitSyntheticLift = true),
                TabletAction.OpenWintab,
                TabletAction.NotifyReconnect,
            ),
            actions,
        )
    }

    @Test
    fun `auto signature reopen caps at three and resets on device change or manual reconnect`() {
        val life = TabletLifecycle()
        life.handle(TabletEvent.Open(PenStream.AUTOMATIC, focused = true))
        repeat(TabletLifecycle.MAX_AUTO_SIGNATURE_REOPENS) { i ->
            val current = sig(pressureMax = 8191, pktRate = 266 + i)
            val next = sig(pressureMax = 16383, pktRate = 400 + i)
            life.handle(TabletEvent.WintabOpened(current))
            val actions = life.handle(TabletEvent.SettleTimerFired(probeSignature = next, tipDown = false))
            assertTrue("reopen #${i + 1} must fire", actions.contains(TabletAction.OpenWintab))
        }

        // At cap: no settle timer scheduled and drifted probe falls back to RefreshPressure.
        val openedAtCap = life.handle(TabletEvent.WintabOpened(sig(pressureMax = 8191, pktRate = 266)))
        assertFalse(openedAtCap.any { it is TabletAction.ScheduleTimer })
        assertEquals(
            listOf(TabletAction.RefreshPressure),
            life.handle(TabletEvent.SettleTimerFired(probeSignature = sig(pressureMax = 16383, pktRate = 400), tipDown = false)),
        )

        // DeviceChange resets the cap.
        life.handle(TabletEvent.DeviceChange(InkUser32.DBT_DEVNODES_CHANGED))
        life.handle(TabletEvent.WintabOpened(sig(pressureMax = 8191, pktRate = 266)))
        assertTrue(
            life.handle(TabletEvent.SettleTimerFired(probeSignature = sig(pressureMax = 16383, pktRate = 400), tipDown = false))
                .contains(TabletAction.OpenWintab),
        )

        // ManualReconnect also resets the cap.
        repeat(TabletLifecycle.MAX_AUTO_SIGNATURE_REOPENS) { i ->
            life.handle(TabletEvent.WintabOpened(sig(pressureMax = 8191, pktRate = 266 + i)))
            life.handle(TabletEvent.SettleTimerFired(probeSignature = sig(pressureMax = 16383, pktRate = 400 + i), tipDown = false))
        }
        life.handle(TabletEvent.ManualReconnect)
        life.handle(TabletEvent.WintabOpened(sig(pressureMax = 8191, pktRate = 266)))
        assertTrue(
            life.handle(TabletEvent.SettleTimerFired(probeSignature = sig(pressureMax = 16383, pktRate = 400), tipDown = false))
                .contains(TabletAction.OpenWintab),
        )
    }
}
