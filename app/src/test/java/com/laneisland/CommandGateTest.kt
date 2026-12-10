package com.laneisland

import com.laneisland.bridge.CommandOrigin
import com.laneisland.link.Frame
import com.laneisland.remote.CommandGate
import com.laneisland.remote.CommandGate.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandGateTest {
    private var now = 1_000_000L
    private var screenOn = true
    private val gate = CommandGate({ now }) { screenOn }

    private val island = CommandOrigin.Session("com.vivo.musicwidgetmix", key = false)
    private val islandKey = CommandOrigin.Session("com.vivo.musicwidgetmix", key = true)
    private val shade = CommandOrigin.Session("com.android.systemui", key = false)
    private val systemKey = CommandOrigin.Session("android", key = true)
    private val auto = CommandOrigin.Session("com.google.android.projection.gearhead", key = false)

    private fun dropped(v: Verdict) = assertTrue("expected Drop, got $v", v is Verdict.Drop)

    @Test
    fun appButtonsAlwaysGo() {
        gate.disrupted("car link up")
        now += 100
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, CommandOrigin.App))
        now += 10
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, CommandOrigin.App))
    }

    @Test
    fun islandTapWithScreenOnGoesEvenRightAfterReconnect() {
        gate.disrupted("bt acl connected")
        now += 500
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, island))
        now += 2_000
        assertEquals(Verdict.Send, gate.admit(Frame.PLAY, islandKey))
        now += 2_000
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, shade))
    }

    @Test
    fun systemPauseAfterDisruptionIsDropped() {
        gate.disrupted("car mode on")
        now += 3_000
        dropped(gate.admit(Frame.PAUSE, systemKey))
        now += 1_000
        dropped(gate.admit(Frame.PAUSE, auto))
        now += 1_000
        dropped(gate.admit(Frame.PLAY, CommandOrigin.Receiver))
    }

    @Test
    fun islandCommandWithScreenOffIsNotTrustedAfterDisruption() {
        screenOn = false
        gate.disrupted("audio becoming noisy")
        now += 200
        dropped(gate.admit(Frame.PAUSE, island))
    }

    @Test
    fun systemPauseIsHeldAndDroppedIfDisruptionFollows() {
        // Пауза пришла раньше, чем событие Bluetooth, из-за которого система её и прислала.
        val at = now
        assertEquals(Verdict.Hold, gate.admit(Frame.PAUSE, systemKey))
        now += 150
        gate.disrupted("bt hfp state 0")
        now = at + CommandGate.HOLD_MS
        dropped(gate.recheck(at))
    }

    @Test
    fun heldPauseGoesWhenNothingHappened() {
        val at = now
        assertEquals(Verdict.Hold, gate.admit(Frame.PAUSE, systemKey))
        now = at + CommandGate.HOLD_MS
        assertEquals(Verdict.Send, gate.recheck(at))
    }

    @Test
    fun oldDisruptionDoesNotBlock() {
        gate.disrupted("car link up")
        now += CommandGate.SETTLE_MS + 1
        assertEquals(Verdict.Send, gate.admit(Frame.PLAY, systemKey))
        now += 5_000
        assertEquals(Verdict.Hold, gate.admit(Frame.PAUSE, auto))
    }

    @Test
    fun repeatWithinWindowIsDropped() {
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, island))
        now += 17
        dropped(gate.admit(Frame.PAUSE, systemKey))
        now += 17
        dropped(gate.admit(Frame.PAUSE, island))
        now += CommandGate.REPEAT_MS
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, island))
    }

    @Test
    fun skipsAreNotHeldOrBlocked() {
        gate.disrupted("car link up")
        now += 100
        assertEquals(Verdict.Send, gate.admit(Frame.NEXT, auto))
        now += 1_000
        assertEquals(Verdict.Send, gate.admit(Frame.PREVIOUS, systemKey))
    }

    @Test
    fun differentCommandsAreNotRepeats() {
        assertEquals(Verdict.Send, gate.admit(Frame.PAUSE, island))
        now += 50
        assertEquals(Verdict.Send, gate.admit(Frame.PLAY, island))
    }
}
