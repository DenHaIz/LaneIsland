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
    /**
     * Дополнительные треки для «свежего старта». Origin Player убирает остров при любой остановке
     * нашего трека, даже если рядом играет другой, поэтому, пока остров нужен, ничего не гасим —
     * только добавляем. Все гаснут вместе с основным, когда остров и так уходит.
     */
    private val extras = ArrayList<AudioTrack>()
    private var holding = false
    private var lastPulseAt = 0L
    private var lastAttemptAt = 0L

    private val releaseIdle = Runnable { releaseTrack() }
    /** Источник перестал играть: тишину гасим не сразу — при смене трека он «не играет» лишь миг. */
    private val pauseLater = Runnable { if (!holding) pauseTrack() }
    private val endPulse = Runnable { if (!holding) pauseTrack() }
    private val secondPulse = Runnable {
        if (!holding) {
            play()
            handler.postDelayed(endPulse, PULSE_MS)
        }
    }
    private val kickStart = Runnable {
        if (!holding) return@Runnable
        // Копить бесконечно нельзя. Когда место кончилось, гасим все дополнительные сразу и только
        // потом стартуем свежий: последним событием будет старт, и остров останется (разово мигнёт).
        if (extras.size >= MAX_EXTRAS) releaseExtras()
        val fresh = createTrack(loop = true) ?: return@Runnable
        if (runCatching { fresh.play() }.isFailure) runCatching { fresh.release() } else extras += fresh
    }

    /**
     * Непрерывный режим: тишина играет, пока источник играет. Вызывается при каждой синхронизации,
     * поэтому заодно чинит трек, если он не создался или перестал играть (не чаще раза в 2 с).
     */
    fun hold(on: Boolean) {
        if (!on) {
            if (holding) {
                holding = false
                handler.removeCallbacks(pauseLater)
                handler.postDelayed(pauseLater, PAUSE_GRACE_MS)
            }
            return
        }
        handler.removeCallbacks(pauseLater)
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
     * Когда источник сам заново начинает играть (смена трека, продолжение), Origin Player
     * переключается на него — и, раз источник не из белого списка, остров гаснет. Короткий второй
     * беззвучный трек чуть позже даёт свежий старт от нашего uid, и остров остаётся у моста.
     * Основной трек при этом не останавливается, поэтому остров не мигает.
     */
    fun kick(delayMs: Long = KICK_DELAY_MS) {
        if (!holding) return
        handler.removeCallbacks(kickStart)
        handler.postDelayed(kickStart, delayMs)
    }

    /** Остановить всё сразу: и удержание, и запланированные импульсы (звонок, плеер закрылся). */
    fun stop() {
        holding = false
        cancelPulses()
        handler.removeCallbacks(pauseLater)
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
        handler.removeCallbacks(pauseLater)
        handler.removeCallbacks(releaseIdle)
        releaseTrack()
    }

    /** Поток моста общий — снимаем только свои задачи. */
    private fun cancelPulses() {
        handler.removeCallbacks(endPulse)
        handler.removeCallbacks(secondPulse)
        handler.removeCallbacks(kickStart)
    }

    private fun play() {
        handler.removeCallbacks(releaseIdle)
        val t = track ?: createTrack(loop = true)?.also { track = it } ?: return
        runCatching { if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play() }
            .onFailure { Log.w(LaneApp.TAG, "anchor play failed", it); releaseTrack() }
    }

    private fun pauseTrack() {
        releaseExtras()
        val t = track ?: return
        runCatching { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause() }
        // Долго простаивающий трек не держим: системный пул треков не бесконечен.
        handler.removeCallbacks(releaseIdle)
        handler.postDelayed(releaseIdle, IDLE_RELEASE_MS)
    }

    private fun releaseTrack() {
        releaseExtras()
        val t = track ?: return
        track = null
        runCatching { t.stop() }
        runCatching { t.release() }
    }

    private fun releaseExtras() {
        extras.forEach { t ->
            runCatching { t.stop() }
            runCatching { t.release() }
        }
        extras.clear()
    }

    private fun createTrack(loop: Boolean): AudioTrack? = runCatching {
        val frames = SAMPLE_RATE / 2 // полсекунды тишины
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
            if (loop) t.setLoopPoints(0, frames, -1)
        } catch (e: Throwable) {
            t.release()
            throw e
        }
        t
    }.onFailure { Log.w(LaneApp.TAG, "anchor track not created", it) }.getOrNull()

    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val PULSE_MS = 800L
        private const val PULSE_GAP_MS = 2_500L
        private const val IDLE_RELEASE_MS = 30_000L
        private const val RETRY_MS = 2_000L
        private const val PAUSE_GRACE_MS = 1_500L
        const val KICK_DELAY_MS = 700L
        private const val MAX_EXTRAS = 6
    }
}
