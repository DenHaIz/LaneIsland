package com.laneisland

import com.laneisland.bridge.SeekByKeys
import org.junit.Assert.assertEquals
import org.junit.Test

class SeekByKeysTest {
    /** Сдвиг от плана: «вперёд» +15 с, «назад» −5 с. */
    private fun shift(plan: Pair<Int, Int>) = plan.first * 15_000L - plan.second * 5_000L

    @Test
    fun forwardUsesFewestPresses() {
        assertEquals(30_000L, shift(SeekByKeys.plan(30_000)))
        assertEquals(1 to 0, SeekByKeys.plan(15_000))
        // +25 с: два раза вперёд и раз назад
        assertEquals(2 to 1, SeekByKeys.plan(25_000))
    }

    @Test
    fun backwardOnlyRewinds() {
        assertEquals(0 to 4, SeekByKeys.plan(-20_000))
    }

    @Test
    fun roundsToNearestStep() {
        assertEquals(0 to 0, SeekByKeys.plan(2_000))
        assertEquals(10_000L, shift(SeekByKeys.plan(11_000)))
    }
}
