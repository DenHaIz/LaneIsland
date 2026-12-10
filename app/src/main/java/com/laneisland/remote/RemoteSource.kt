package com.laneisland.remote

import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.laneisland.LaneApp
import com.laneisland.bridge.CommandOrigin
import com.laneisland.bridge.Source
import com.laneisland.link.CarTrack
import com.laneisland.link.CarVolume
import com.laneisland.link.Frame

/**
 * Плеер на магнитоле как источник острова: метаданные и состояние — из кадров магнитолы,
 * команды и громкость — обратно ей.
 */
class RemoteSource(
    private val link: CarLink,
    private val handler: Handler,
    /** Не пускает в машину команды, которые система телефона шлёт сама (см. [CommandGate]). */
    private val gate: CommandGate,
) : Source {

    private var builtFor: Pair<CarTrack?, Any?>? = null
    private var builtMeta: MediaMetadata? = null

    override val id: Any get() = ID
    override val packageName: String get() = link.snapshot.now?.track?.packageName ?: ""

    override val label: String?
        get() {
            val s = link.snapshot
            val app = s.now?.track?.appLabel ?: return s.deviceName
            return listOfNotNull(app, s.deviceName).joinToString(" · ")
        }

    override val metadata: MediaMetadata?
        get() {
            val s = link.snapshot
            // Трек и обложка, без позиции и громкости: иначе метаданные пересобирались бы на каждый кадр.
            val key = s.now?.track to s.art
            if (builtFor != key) {
                builtFor = key
                builtMeta = build(s)
            }
            return builtMeta
        }

    override val playbackState: PlaybackState?
        get() {
            val s = link.snapshot
            val p = s.now?.playback ?: return null
            if (s.now.track == null) return null
            return PlaybackState.Builder()
                .setState(p.state, p.positionMs, p.speed, s.nowAt)
                .setActions(p.actions)
                .build()
        }

    override val volume: CarVolume? get() = link.snapshot.now?.volume?.takeIf { it.max > 0 }

    override fun press(keyCode: Int, origin: CommandOrigin) {
        val code = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> Frame.PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE -> Frame.PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK ->
                if (playbackState?.state == PlaybackState.STATE_PLAYING) Frame.PAUSE else Frame.PLAY
            KeyEvent.KEYCODE_MEDIA_NEXT -> Frame.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Frame.PREVIOUS
            KeyEvent.KEYCODE_MEDIA_STOP -> Frame.STOP
            else -> return
        }
        val what = "car ${Frame.commandName(code)} (key ${KeyEvent.keyCodeToString(keyCode)}) from ${describe(origin)}"
        when (val v = gate.admit(code, origin)) {
            CommandGate.Verdict.Send -> send(code, what)
            is CommandGate.Verdict.Drop -> Log.i(LaneApp.TAG, "$what: dropped, ${v.reason}")
            CommandGate.Verdict.Hold -> {
                val at = SystemClock.elapsedRealtime()
                handler.postDelayed({
                    when (val later = gate.recheck(at)) {
                        is CommandGate.Verdict.Drop -> Log.i(LaneApp.TAG, "$what: dropped after hold, ${later.reason}")
                        else -> send(code, "$what (held ${CommandGate.HOLD_MS} ms)")
                    }
                }, CommandGate.HOLD_MS)
            }
        }
    }

    private fun send(code: Int, what: String) {
        val sent = link.send(Frame.Command(code))
        Log.i(LaneApp.TAG, "$what: " + if (sent) "sent" else "not sent, no link")
    }

    override fun seekTo(positionMs: Long) {
        link.send(Frame.Command(Frame.SEEK, positionMs))
    }

    /** Кнопки гарнитуры телефона в режиме магнитолы тоже управляют машиной. */
    override fun mediaButton(event: KeyEvent, origin: CommandOrigin): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) press(event.keyCode, origin)
        return true
    }

    override fun setVolume(value: Int) {
        link.send(Frame.Command(Frame.VOLUME_SET, value.toLong()))
    }

    override fun adjustVolume(direction: Int) {
        if (direction != 0) link.send(Frame.Command(Frame.VOLUME_ADJUST, direction.toLong()))
    }

    private fun build(s: CarSnapshot): MediaMetadata? {
        val t = s.now?.track ?: return null
        return MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, t.durationMs)
            .apply {
                t.artUrl?.let { putString(MediaMetadata.METADATA_KEY_ART_URI, it) }
                s.art?.takeIf { s.artKey == t.key }?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
            }
            .build()
    }

    companion object {
        private val ID = Any()

        private fun describe(origin: CommandOrigin): String = when (origin) {
            CommandOrigin.App -> "app"
            CommandOrigin.Receiver -> "button receiver"
            is CommandOrigin.Session -> (origin.pkg ?: "?") + if (origin.key) " (media key)" else ""
        }
    }
}
