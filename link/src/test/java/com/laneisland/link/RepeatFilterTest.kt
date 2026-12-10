package com.laneisland.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepeatFilterTest {
    @Test
    fun burstCollapsesToOne() {
        // Как на магнитоле 04.12: пять одинаковых команд за несколько миллисекунд.
        val f = RepeatFilter(300)
        assertNull(f.repeatOf(Frame.PAUSE, 1_000))
        assertEquals(2L, f.repeatOf(Frame.PAUSE, 1_002))
        assertEquals(17L, f.repeatOf(Frame.PAUSE, 1_019))
        assertEquals(5L, f.repeatOf(Frame.PAUSE, 1_024))
    }

    @Test
    fun slowRepeatAndOtherCommandsPass() {
        val f = RepeatFilter(300)
        assertNull(f.repeatOf(Frame.PAUSE, 0))
        assertNull(f.repeatOf(Frame.PLAY, 100))
        assertNull(f.repeatOf(Frame.PAUSE, 200))
        assertNull(f.repeatOf(Frame.PAUSE, 500))
    }

    @Test
    fun clockGoingBackIsNotRepeat() {
        val f = RepeatFilter(300)
        assertNull(f.repeatOf(Frame.STOP, 1_000))
        assertNull(f.repeatOf(Frame.STOP, 900))
    }
}
