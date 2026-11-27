package com.laneisland.bridge

import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.SystemClock
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Перемотка на позицию без `seekTo`: плееры на media3 принимают от посторонних только медиа-клавиши,
 * а клавиши перемотки двигают на фиксированный шаг (по умолчанию в media3 — +15 с и −5 с, так и у SkLane).
 *
 * Работает по кругу: нажали — дождались, пока плеер сообщит новую позицию, — проверили — докрутили.
 * Так отдельные потерянные нажатия не превращаются в промах на 15 секунд. Если пока шкалу тянут,
 * приходит новая цель, прежняя отменяется.
 */
class SeekByKeys(private val handler: Handler) {

    private var source: MediaController? = null
    private var target = 0L
    private var round = 0
    private val step = Runnable { step() }

    fun seek(src: MediaController, targetMs: Long) {
        handler.removeCallbacks(step)
        source = src
        target = targetMs
        round = 0
        handler.postDelayed(step, CHECK_DELAY_MS)
    }

    fun cancel() {
        handler.removeCallbacks(step)
        source = null
    }

    private fun step() {
        val src = source ?: return
        val current = position(src.playbackState) ?: return
        val delta = target - current
        if (abs(delta) <= TOLERANCE_MS || round >= MAX_ROUNDS) {
            source = null
            return
        }
        round++
        var (ff, rw) = plan(delta)
        var restart = false
        if (delta < 0 && current > RESTART_THRESHOLD_MS) {
            // Далеко назад быстрее через начало трека: «предыдущий» на середине трека в media3 = в начало.
            val (ffFromStart, rwFromStart) = plan(target)
            if (1 + ffFromStart + rwFromStart < ff + rw) {
                restart = true
                ff = ffFromStart
                rw = rwFromStart
            }
        }
        val keys = ArrayList<Int>()
        if (restart) keys += KeyEvent.KEYCODE_MEDIA_PREVIOUS
        repeat(ff) { keys += KeyEvent.KEYCODE_MEDIA_FAST_FORWARD }
        repeat(rw) { keys += KeyEvent.KEYCODE_MEDIA_REWIND }
        val presses = keys.take(MAX_PRESSES)
        presses.forEachIndexed { i, code ->
            handler.postDelayed({
                if (source === src) {
                    src.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    src.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                }
            }, i * PRESS_GAP_MS)
        }
        // Проверка — когда плеер отработает нажатия и сообщит позицию.
        handler.postDelayed(step, presses.size * PRESS_GAP_MS + SETTLE_MS)
    }

    companion object {
        const val CHECK_DELAY_MS = 400L
        private const val FORWARD_MS = 15_000L
        private const val BACK_MS = 5_000L
        /** media3 по «предыдущему» уходит в начало трека, только если играет дольше этого. */
        private const val RESTART_THRESHOLD_MS = 3_000L
        private const val TOLERANCE_MS = 2_500L
        private const val PRESS_GAP_MS = 120L
        private const val SETTLE_MS = 700L
        private const val MAX_ROUNDS = 3
        private const val MAX_PRESSES = 30

        /** Сколько нажатий «вперёд» и «назад» дают сдвиг ближе всего к [deltaMs]. */
        fun plan(deltaMs: Long): Pair<Int, Int> {
            val steps = (deltaMs.toDouble() / BACK_MS).roundToInt() // шаги по 5 с; «вперёд» = 3 шага
            if (steps >= 0) {
                val ff = (steps + 2) / 3
                return ff to (ff * 3 - steps)
            }
            return 0 to -steps
        }

        /** Текущая позиция с учётом времени, прошедшего с последнего обновления. */
        private fun position(state: PlaybackState?): Long? {
            state ?: return null
            if (state.position < 0) return null
            if (state.state != PlaybackState.STATE_PLAYING) return state.position
            val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
            return state.position + (elapsed * state.playbackSpeed).toLong()
        }
    }
}
