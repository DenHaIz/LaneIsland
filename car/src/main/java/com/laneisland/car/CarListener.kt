package com.laneisland.car

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.KeyEvent
import androidx.core.graphics.scale
import com.laneisland.link.CarPlayback
import com.laneisland.link.CarTrack
import com.laneisland.link.CarVolume
import com.laneisland.link.Frame
import com.laneisland.link.ExactSeek
import com.laneisland.link.RepeatFilter
import com.laneisland.link.SeekByKeys
import java.io.ByteArrayOutputStream

/**
 * Читает плеер магнитолы (доступ к уведомлениям нужен только ради чужих медиа-сессий) и
 * выполняет команды телефона. Вся работа — на своём потоке [handler].
 */
class CarListener : NotificationListenerService() {

    private var thread: HandlerThread? = null
    private lateinit var handler: Handler
    private var controller: MediaController? = null
    private var seeker: SeekByKeys? = null
    private var exact: ExactSeek? = null
    private var lastArtKey: String? = null
    private var lastArtId: Int? = null
    private val labels = HashMap<String, String>()
    /** play/pause/stop, пришедшие пачкой (повтор с телефона или задержка в Bluetooth), выполняем один раз. */
    private val repeats = RepeatFilter(REPEAT_MS)

    private val sessions by lazy { getSystemService(MediaSessionManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val component by lazy { ComponentName(this, CarListener::class.java) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishSoon()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishSoon()
        override fun onSessionDestroyed() = refresh()
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Событие приходит по разу на каждый поток-псевдоним музыки (на Teyes их шесть) — берём только музыку.
            val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC)
            if (stream == AudioManager.STREAM_MUSIC) publishSoon()
        }
    }
    private val publishNow = Runnable { publish() }

    /**
     * Позиция у телефона расходится с реальной понемногу — раз в 15 с присылаем свежую; заодно
     * телефон по этим кадрам видит, что связь жива. Без телефона — реже: только сверка источника.
     */
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, if (CarHub.sink != null) TICK_MS else IDLE_TICK_MS)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (instance === this) teardown()
        val t = HandlerThread("car-listener").also { it.start() }
        thread = t
        handler = Handler(t.looper)
        seeker = SeekByKeys(handler)
        exact = ExactSeek(this, handler.looper)
        instance = this
        runCatching { sessions.addOnActiveSessionsChangedListener(sessionsListener, component, handler) }
            .onFailure { Log.w(CarApp.TAG, "sessions listener", it) }
        // Скрытое, но давно стабильное системное событие: громкость поменяли кнопками или на экране.
        registerReceiver(volumeReceiver, IntentFilter(VOLUME_CHANGED), null, handler, RECEIVER_EXPORTED)
        CarHub.commands = { cmd -> handler.post { execute(cmd) } }
        // Телефон подключился: сразу свежий кадр и снова частый тик — по нему телефон видит, что связь жива.
        CarHub.republish = {
            handler.post {
                handler.removeCallbacks(tick)
                tick.run()
            }
        }
        CarHub.update { it.copy(listenerConnected = true) }
        handler.post(tick)
        LinkService.start(this)
        Log.i(CarApp.TAG, "listener connected")
    }

    override fun onListenerDisconnected() {
        teardown()
        super.onListenerDisconnected()
        requestRebind(component)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (instance !== this) return
        instance = null
        CarHub.commands = null
        CarHub.republish = null
        val h = handler
        val c = controller
        // Поток этого экземпляра доработает позже, когда новый уже заведёт свои — берём свои сейчас.
        val s = seeker
        val e = exact
        controller = null
        seeker = null
        exact = null
        runCatching { sessions.removeOnActiveSessionsChangedListener(sessionsListener) }
        runCatching { unregisterReceiver(volumeReceiver) }
        h.removeCallbacksAndMessages(null)
        val t = thread
        thread = null
        h.post {
            c?.unregisterCallback(callback)
            s?.cancel()
            e?.release()
            if (instance == null) CarHub.update { it.copy(listenerConnected = false, now = null) }
            t?.quitSafely()
        }
    }

    private fun refresh() {
        if (instance !== this) return
        val active = runCatching { sessions.getActiveSessions(component) }.getOrElse { emptyList() }
        val picked = CarPicker.pick(
            active.map { CarCandidate(it.sessionToken, it.packageName, isPlaying(it.playbackState)) },
            controller?.sessionToken,
            packageName,
        )
        val next = picked?.let { p -> active.firstOrNull { it.sessionToken == p.id } }
        if (next?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            seeker?.cancel()
            controller = next
            next?.registerCallback(callback, handler)
            exact?.attach(next?.packageName)
            lastArtKey = null
            lastArtId = null
            Log.i(CarApp.TAG, "source: ${next?.packageName}")
        }
        publish()
    }

    /** Пачку событий (метаданные, состояние, громкость) отдаём одним кадром. */
    private fun publishSoon() {
        if (instance !== this) return
        handler.removeCallbacks(publishNow)
        handler.postDelayed(publishNow, COALESCE_MS)
    }

    /** Собрать «что играет» и отдать телефону. */
    private fun publish() {
        handler.removeCallbacks(publishNow)
        if (instance !== this) return
        val c = controller
        val meta = c?.metadata
        val state = c?.playbackState
        // Остановленный плеер (например, штатный плеер Teyes со старым треком) телефону не показываем.
        val alive = state != null && state.state !in DEAD_STATES
        val track = if (c != null && meta != null && alive) {
            CarTrack(
                packageName = c.packageName,
                appLabel = label(c.packageName),
                title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
                artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: "",
                album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
                durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION),
                artUrl = ART_URI_KEYS.firstNotNullOfOrNull { k -> meta.getString(k)?.takeIf(::isWebUrl) },
            )
        } else {
            null
        }
        val playback = if (state != null) {
            CarPlayback(state.state, positionNow(state), state.playbackSpeed, state.actions)
        } else {
            CarPlayback(PlaybackState.STATE_NONE, -1, 0f, 0)
        }
        CarHub.publishNow(Frame.Now(track, playback, volume()))
        // Обложку кадром не шлём: на Teyes посредник Bluetooth (gocsdk) рвёт канал на кадрах
        // в десятки КБ, даже порциями. Телефон скачивает обложку сам по ссылке из трека.
        if (SEND_ART && track != null && meta != null) publishArt(track, meta)
    }

    /** Обложка из сессии — отдельным кадром и только когда она поменялась. */
    private fun publishArt(track: CarTrack, meta: MediaMetadata) {
        val bitmap = ART_KEYS.firstNotNullOfOrNull { meta.getBitmap(it) } ?: return
        val id = bitmap.generationId
        if (track.key == lastArtKey && id == lastArtId) return
        lastArtKey = track.key
        lastArtId = id
        val jpeg = runCatching { encode(bitmap) }.getOrNull() ?: return
        CarHub.publishArt(Frame.Art(track.key, jpeg))
    }

    private fun execute(cmd: Frame.Command) {
        val c = controller
        // Журнал каждой команды телефона: так видно, что именно пришло, даже если плеер её не принял.
        val name = Frame.commandName(cmd.code)
        if (cmd.code in IDEMPOTENT) {
            val repeat = repeats.repeatOf(cmd.code, SystemClock.elapsedRealtime())
            if (repeat != null) {
                Log.i(CarApp.TAG, "command $name: dropped, repeat after $repeat ms")
                return
            }
        }
        Log.i(CarApp.TAG, "command $name${if (cmd.arg != 0L) " ${cmd.arg}" else ""} → ${c?.packageName ?: "system"}")
        when (cmd.code) {
            Frame.PLAY -> key(c, KeyEvent.KEYCODE_MEDIA_PLAY)
            Frame.PAUSE -> key(c, KeyEvent.KEYCODE_MEDIA_PAUSE)
            Frame.NEXT -> key(c, KeyEvent.KEYCODE_MEDIA_NEXT)
            Frame.PREVIOUS -> key(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            Frame.STOP -> key(c, KeyEvent.KEYCODE_MEDIA_STOP)
            Frame.SEEK -> if (c != null) {
                seeker?.cancel()
                if (exact?.seekTo(cmd.arg) == true) {
                    Log.i(CarApp.TAG, "seek ${cmd.arg} exact")
                } else {
                    Log.i(CarApp.TAG, "seek ${cmd.arg} by keys")
                    runCatching { c.transportControls.seekTo(cmd.arg) }
                    // SkLane (media3) seekTo от посторонних не принимает — добираем клавишами перемотки.
                    seeker?.seek(c, cmd.arg)
                }
            }
            Frame.VOLUME_SET -> {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, cmd.arg.toInt().coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
            }
            Frame.VOLUME_ADJUST -> {
                val direction = if (cmd.arg > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            }
            else -> return
        }
        // Громкость приходит и широковещательным событием, но не на всех прошивках — отвечаем сразу.
        handler.removeCallbacks(publishNow)
        handler.postDelayed(publishNow, 150)
    }

    /**
     * Медиа-клавишей: плееры на media3 принимают от посторонних только их. Плеера нет —
     * клавиша уходит системе, а та отдаёт её последнему игравшему (так «play» поднимет SkLane).
     */
    private fun key(c: MediaController?, code: Int) {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, code)
        val up = KeyEvent(KeyEvent.ACTION_UP, code)
        // Нажатие уже ушло плееру — второй раз не дублируем, даже если «отпускание» не приняли.
        if (c != null && c.dispatchMediaButtonEvent(down)) {
            c.dispatchMediaButtonEvent(up)
            return
        }
        audio.dispatchMediaKeyEvent(down)
        audio.dispatchMediaKeyEvent(up)
    }

    private fun volume() = CarVolume(
        audio.getStreamVolume(AudioManager.STREAM_MUSIC),
        audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
    )

    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    companion object {
        private const val TICK_MS = 15_000L
        private const val IDLE_TICK_MS = 60_000L
        private const val COALESCE_MS = 60L
        /** Повтор той же команды быстрее этого — не нажатие человека. */
        private const val REPEAT_MS = 300L
        /** Команды, повтор которых ничего не меняет — их можно смело отбрасывать. */
        private val IDEMPOTENT = setOf(Frame.PLAY, Frame.PAUSE, Frame.STOP)
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val SEND_ART = false
        private const val ART_SIZE = 320
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private val DEAD_STATES = setOf(PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR)

        private val ART_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        )
        private val ART_URI_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )

        @Volatile
        var instance: CarListener? = null
            private set

        private fun isWebUrl(s: String) = s.startsWith("https://") || s.startsWith("http://")

        fun isPlaying(state: PlaybackState?): Boolean = when (state?.state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
            -> true
            else -> false
        }

        /** Позиция на текущий момент: телефон отсчитывает дальше от времени получения. */
        private fun positionNow(state: PlaybackState): Long {
            if (state.position < 0 || state.state != PlaybackState.STATE_PLAYING) return state.position
            val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
            return state.position + (elapsed * state.playbackSpeed).toLong()
        }

        private fun encode(src: Bitmap): ByteArray {
            val scale = ART_SIZE.toFloat() / maxOf(src.width, src.height)
            val sized = if (scale < 1f) {
                src.scale((src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1))
            } else {
                src
            }
            val soft = if (sized.config == Bitmap.Config.HARDWARE) sized.copy(Bitmap.Config.ARGB_8888, false) else sized
            return ByteArrayOutputStream().use { out ->
                soft.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.toByteArray()
            }
        }
    }
}
