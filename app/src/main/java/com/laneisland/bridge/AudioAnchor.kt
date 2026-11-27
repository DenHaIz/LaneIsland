package com.laneisland.bridge

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import com.laneisland.LaneApp

/**
 * Беззвучный «якорь». Origin Player включает остров, когда видит реальный вывод звука от uid
 * приложения из своего белого списка; наша сессия сама ничего не играет, поэтому рядом с ней
 * крутится зацикленный буфер тишины. Громкость не трогаем: нули и так тишина, а «приглушённый»
 * плеер система может посчитать неактивным. Аудиофокус не запрашиваем — источник не прерывается.
 */
class AudioAnchor(private val handler: Handler) {

    private var track: AudioTrack? = null
    private var holding = false
    private var lastPulseAt = 0L
    private var lastAttemptAt = 0L

    private val releaseIdle = Runnable { releaseTrack() }
    private val endPulse = Runnable { if (!holding) pauseTrack() }
    private val kickPlay = Runnable { if (holding) play() }
    private val kickPause = Runnable {
        if (!holding) return@Runnable
        track?.let { t -> runCatching { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause() } }
        handler.postDelayed(kickPlay, KICK_GAP_MS)
    }
    private val secondPulse = Runnable {
        if (!holding) {
            play()
            handler.postDelayed(endPulse, PULSE_MS)
        }
    }

    /**
     * Непрерывный режим: тишина играет, пока источник играет. Вызывается при каждой синхронизации,
     * поэтому заодно чинит трек, если он не создался или перестал играть (не чаще раза в 2 с).
     */
    fun hold(on: Boolean) {
        if (!on) {
            if (holding) {
                holding = false
                pauseTrack()
            }
            return
        }
        if (!holding) {
            holding = true
            cancelPulses()
            lastAttemptAt = 0L
        }
        val t = track
        if (t != null && t.playState == AudioTrack.PLAYSTATE_PLAYING) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAttemptAt < RETRY_MS) return
        lastAttemptAt = now
        play()
    }

    /**
     * Перезапустить тишину чуть позже: когда источник сам заново начинает играть (смена трека),
     * Origin Player переключается на него — и, раз источник не из белого списка, остров гаснет.
     * Свежий старт нашего трека после этого возвращает остров мосту.
     */
    fun kick() {
        if (!holding) return
        handler.removeCallbacks(kickPause)
        handler.removeCallbacks(kickPlay)
        handler.postDelayed(kickPause, KICK_DELAY_MS)
    }

    /** Остановить всё сразу: и удержание, и запланированные импульсы (звонок, плеер закрылся). */
    fun stop() {
        holding = false
        cancelPulses()
        pauseTrack()
    }

    /** Импульсный режим: две короткие вспышки при старте воспроизведения, не чаще раза в 2.5 с. */
    fun pulse() {
        val now = SystemClock.elapsedRealtime()
        if (holding || now - lastPulseAt < PULSE_GAP_MS) return
        lastPulseAt = now
        play()
        handler.removeCallbacks(endPulse)
        handler.postDelayed(endPulse, PULSE_MS)
        handler.removeCallbacks(secondPulse)
        handler.postDelayed(secondPulse, PULSE_MS + 400)
    }

    fun release() {
        holding = false
        cancelPulses()
        handler.removeCallbacks(releaseIdle)
        releaseTrack()
    }

    /** Поток моста общий — снимаем только свои задачи. */
    private fun cancelPulses() {
        handler.removeCallbacks(endPulse)
        handler.removeCallbacks(secondPulse)
        handler.removeCallbacks(kickPause)
        handler.removeCallbacks(kickPlay)
    }

    private fun play() {
        handler.removeCallbacks(releaseIdle)
        val t = track ?: createTrack()?.also { track = it } ?: return
        runCatching { if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play() }
            .onFailure { Log.w(LaneApp.TAG, "anchor play failed", it); releaseTrack() }
    }

    private fun pauseTrack() {
        val t = track ?: return
        runCatching { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause() }
        // Долго простаивающий трек не держим: системный пул треков не бесконечен.
        handler.removeCallbacks(releaseIdle)
        handler.postDelayed(releaseIdle, IDLE_RELEASE_MS)
    }

    private fun releaseTrack() {
        val t = track ?: return
        track = null
        runCatching { t.stop() }
        runCatching { t.release() }
    }

    private fun createTrack(): AudioTrack? = runCatching {
        val frames = SAMPLE_RATE / 2 // полсекунды тишины, зациклено
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(frames * 2)
            .build()
        try {
            t.write(ShortArray(frames), 0, frames)
            t.setLoopPoints(0, frames, -1)
        } catch (e: Throwable) {
            t.release()
            throw e
        }
        t
    }.onFailure { Log.w(LaneApp.TAG, "anchor track not created", it) }.getOrNull()

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val PULSE_MS = 800L
        const val PULSE_GAP_MS = 2_500L
        const val IDLE_RELEASE_MS = 30_000L
        const val RETRY_MS = 2_000L
        const val KICK_DELAY_MS = 700L
        const val KICK_GAP_MS = 150L
    }
}
