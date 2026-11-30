package com.laneisland.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarPickerTest {
    private val own = "com.laneisland.car"
    private val lane = CarCandidate(1, "com.skiy.lane", playing = false)
    private val yandex = CarCandidate(2, "ru.yandex.music", playing = false)
    private val radio = CarCandidate(3, "com.spd.media", playing = false)

    @Test
    fun playingBeatsPaused() {
        val picked = CarPicker.pick(listOf(lane, yandex.copy(playing = true)), currentId = null, ownPackage = own)
        assertEquals(2, picked?.id)
    }

    @Test
    fun laneWinsAmongEquals() {
        assertEquals(1, CarPicker.pick(listOf(radio, lane), null, own)?.id)
        assertEquals(1, CarPicker.pick(listOf(radio.copy(playing = true), lane.copy(playing = true)), null, own)?.id)
    }

    @Test
    fun currentStaysWhilePlaying() {
        val picked = CarPicker.pick(listOf(lane.copy(playing = true), yandex.copy(playing = true)), currentId = 2, ownPackage = own)
        assertEquals(2, picked?.id)
    }

    @Test
    fun pausedCurrentKeptWhenNothingPlays() {
        assertEquals(3, CarPicker.pick(listOf(lane, radio), currentId = 3, ownPackage = own)?.id)
    }

    @Test
    fun phoneAudioAndOwnSessionIgnored() {
        val bt = CarCandidate(4, "com.android.bluetooth", playing = true)
        val self = CarCandidate(5, own, playing = true)
        assertNull(CarPicker.pick(listOf(bt, self), null, own))
        assertEquals(1, CarPicker.pick(listOf(bt, lane), null, own)?.id)
    }
}
