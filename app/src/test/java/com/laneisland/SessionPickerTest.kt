package com.laneisland

import com.laneisland.bridge.Candidate
import com.laneisland.bridge.IslandTap
import com.laneisland.bridge.SessionPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPickerTest {
    private val own = "com.maxmpz.audioplayer"
    private val lane = "com.skiy.lane"
    private val onlyLane: (String) -> Boolean = { it == lane }
    private val any: (String) -> Boolean = { true }

    @Test
    fun ignoresOwnSessionAndForeignPlayers() {
        val list = listOf(Candidate(1, own, true), Candidate(2, "org.other", true))
        assertNull(SessionPicker.pick(list, null, own, onlyLane))
    }

    @Test
    fun picksSkLaneEvenWhenPaused() {
        val list = listOf(Candidate(1, "org.other", true), Candidate(2, lane, false))
        assertEquals(2, SessionPicker.pick(list, null, own, onlyLane)?.id)
    }

    @Test
    fun keepsCurrentWhilePlaying() {
        val list = listOf(Candidate(1, "a", true), Candidate(2, "b", true))
        assertEquals(2, SessionPicker.pick(list, 2, own, any)?.id)
    }

    @Test
    fun switchesToPlayingWhenCurrentPaused() {
        val list = listOf(Candidate(1, "a", false), Candidate(2, "b", true))
        assertEquals(2, SessionPicker.pick(list, 1, own, any)?.id)
    }

    @Test
    fun keepsPausedCurrentWhenNothingPlays() {
        val list = listOf(Candidate(1, "a", false), Candidate(2, "b", false))
        assertEquals(2, SessionPicker.pick(list, 2, own, any)?.id)
    }

    @Test
    fun islandTapSources() {
        assertTrue(IslandTap.isFromIsland("com.vivo.musicwidgetmix", null))
        assertTrue(IslandTap.isFromIsland("com.bbk.launcher2", "vivomusicmix"))
        assertFalse(IslandTap.isFromIsland("com.bbk.launcher2", null))
        assertFalse(IslandTap.isFromIsland(null, "other"))
    }
}
