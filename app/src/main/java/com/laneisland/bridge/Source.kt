package com.laneisland.bridge

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.view.KeyEvent
import com.laneisland.link.CarVolume
import com.laneisland.link.SeekByKeys

/** Откуда остров берёт трек и куда отдаёт команды: плеер на телефоне или на магнитоле. */
interface Source {
    /** Один и тот же плеер — один и тот же [id]: по нему мост понимает, что источник сменился. */
    val id: Any
    val packageName: String
    /** Подпись для экрана приложения; `null` — название приложения [packageName]. */
    val label: String?
    val metadata: MediaMetadata?
    val playbackState: PlaybackState?
    /** Громкость, которой управляют кнопки телефона, пока в острове этот источник; `null` — своя. */
    val volume: CarVolume?

    /** Кнопка play/pause/next/… — код `KeyEvent.KEYCODE_MEDIA_*`; [origin] — кто её нажал. */
    fun press(keyCode: Int, origin: CommandOrigin)
    fun seekTo(positionMs: Long)
    fun mediaButton(event: KeyEvent, origin: CommandOrigin): Boolean
    fun setVolume(value: Int) {}
    fun adjustVolume(direction: Int) {}
    /** Прочие команды сессии (рейтинг, скорость); у удалённого источника их нет. */
    val transportControls: MediaController.TransportControls? get() = null
    fun release() {}
}

/**
 * Откуда пришла команда. Для плеера магнитолы это важно: команды, которые система сама шлёт
 * «текущему плееру» телефона (Android Auto, отключение Bluetooth-устройства), не должны
 * останавливать музыку в машине.
 */
sealed interface CommandOrigin {
    /** Кнопки на экране LaneIsland. */
    data object App : CommandOrigin

    /**
     * Команда сессии-зеркала от контроллера [pkg] (по `MediaSession.getCurrentControllerInfo`):
     * остров, шторка, экран блокировки, Android Auto, система (`android`).
     * [key] — пришла медиа-клавишей, а не командой transportControls.
     */
    data class Session(val pkg: String?, val key: Boolean) : CommandOrigin

    /** Медиа-клавиша через [MediaButtonReceiver], когда зеркала нет: отправитель неизвестен. */
    data object Receiver : CommandOrigin
}

/**
 * Плеер на этом телефоне. Основные кнопки — медиа-клавишами: плееры на media3 (SkLane в их числе)
 * команды transportControls от посторонних молча игнорируют, а клавиши обрабатывают всегда.
 */
class LocalSource(val controller: MediaController, handler: Handler) : Source {
    private val seeker = SeekByKeys(handler)

    override val id: Any get() = controller.sessionToken
    override val packageName: String get() = controller.packageName
    override val label: String? get() = null
    override val metadata: MediaMetadata? get() = controller.metadata
    override val playbackState: PlaybackState? get() = controller.playbackState
    override val volume: CarVolume? get() = null
    override val transportControls: MediaController.TransportControls get() = controller.transportControls

    override fun press(keyCode: Int, origin: CommandOrigin) {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        val handled = runCatching { controller.dispatchMediaButtonEvent(down) && controller.dispatchMediaButtonEvent(up) }
            .getOrDefault(false)
        if (handled) return
        runCatching {
            val c = controller.transportControls
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> c.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> c.pause()
                KeyEvent.KEYCODE_MEDIA_STOP -> c.stop()
                KeyEvent.KEYCODE_MEDIA_NEXT -> c.skipToNext()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> c.skipToPrevious()
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> c.fastForward()
                KeyEvent.KEYCODE_MEDIA_REWIND -> c.rewind()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        runCatching { controller.transportControls.seekTo(positionMs) }
        // SkLane (media3) не принимает seekTo от посторонних — проверяем и, если позиция не
        // сдвинулась, добираем разницу медиа-клавишами перемотки.
        seeker.seek(controller, positionMs)
    }

    override fun mediaButton(event: KeyEvent, origin: CommandOrigin): Boolean = controller.dispatchMediaButtonEvent(event)

    override fun release() = seeker.cancel()
}
