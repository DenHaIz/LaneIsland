package com.laneisland.bridge

import android.app.ActivityOptions
import android.app.UiModeManager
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
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import com.laneisland.LaneApp
import com.laneisland.keepalive.KeepAliveService
import com.laneisland.keepalive.Rebind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

/**
 * Ядро моста. Доступ к уведомлениям нужен ради одного: только с ним система отдаёт чужие
 * MediaSession. Сами уведомления не читаем и не меняем — по ним лишь быстрее узнаём о новом плеере.
 *
 * Вся работа идёт на отдельном потоке [handler]: обложки масштабируются не на main-потоке.
 */
class LaneListener : NotificationListenerService() {

    private var thread: HandlerThread? = null
    private lateinit var handler: Handler
    private var scope: CoroutineScope? = null

    private var mirror: MirrorSession? = null
    private var anchor: AudioAnchor? = null
    @Volatile
    private var controller: MediaController? = null
    private var wasPlaying = false
    private val labels = HashMap<String, String>()

    private val sessions by lazy { getSystemService(MediaSessionManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val component by lazy { ComponentName(this, LaneListener::class.java) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = sync()
        override fun onPlaybackStateChanged(state: PlaybackState?) = sync()
        override fun onSessionDestroyed() = refresh()
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }
    private val modeListener = AudioManager.OnModeChangedListener { refresh() }
    private val carReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.post { refresh() }
        }
    }

    /**
     * Страховка на случай пропущенного события. Ничего не переотправляет, если данные не изменились,
     * поэтому раз в 10 секунд — почти бесплатно.
     */
    private val watchdog = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, WATCHDOG_MS)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Повторное подключение того же экземпляра — сначала аккуратно сворачиваем прошлое.
        if (instance === this) teardown()
        val t = HandlerThread("lane-bridge").also { it.start() }
        thread = t
        handler = Handler(t.looper)
        val executor = Executor { handler.post(it) }
        mirror = MirrorSession(this, handler)
        anchor = AudioAnchor(handler)
        instance = this

        runCatching { sessions.addOnActiveSessionsChangedListener(sessionsListener, component, handler) }
            .onFailure { Log.w(LaneApp.TAG, "sessions listener", it) }
        audio.addOnModeChangedListener(executor, modeListener)
        val carFilter = IntentFilter().apply {
            addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
            addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
        }
        registerReceiver(carReceiver, carFilter, null, handler, RECEIVER_NOT_EXPORTED)

        // Смена настроек в приложении сразу применяется к острову.
        scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher()).also { s ->
            s.launch { LaneApp.prefs.settings.drop(1).collect { refresh() } }
        }

        BridgeState.update { it.copy(listenerConnected = true) }
        handler.post(watchdog)
        KeepAliveService.start(this)
        Log.i(LaneApp.TAG, "listener connected")
    }

    override fun onListenerDisconnected() {
        teardown()
        super.onListenerDisconnected()
        Log.i(LaneApp.TAG, "listener disconnected")
        if (Rebind.hasAccess(this)) {
            // Система отвязала слушателя (бывает после убийства процесса) — просим вернуть.
            Rebind.ensure(this)
        } else {
            // Доступ отозван — держать процесс живым больше незачем.
            KeepAliveService.stop(this)
        }
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (instance == null) return
        // Уведомление с медиа-сессией — быстрый сигнал «появился или ожил плеер».
        if (sbn.notification.extras.containsKey(NotificationCompat.EXTRA_MEDIA_SESSION)) handler.post { refresh() }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (instance == null) return
        if (sbn.packageName == controller?.packageName) handler.post { refresh() }
    }

    private fun teardown() {
        if (instance !== this) return
        instance = null
        val h = handler
        val t = thread
        // Забираем ссылки сейчас: если слушатель тут же переподключится, новые объекты не пострадают.
        val c = controller
        val a = anchor
        val m = mirror
        controller = null
        anchor = null
        mirror = null
        thread = null
        wasPlaying = false
        h.removeCallbacks(watchdog)
        scope?.cancel()
        scope = null
        runCatching { sessions.removeOnActiveSessionsChangedListener(sessionsListener) }
        runCatching { audio.removeOnModeChangedListener(modeListener) }
        runCatching { unregisterReceiver(carReceiver) }
        // Освобождаем всё на потоке моста — после любой уже начатой синхронизации — и только потом
        // сбрасываем состояние для экрана, чтобы запоздавшая публикация его не перезаписала.
        h.post {
            c?.unregisterCallback(callback)
            a?.release()
            m?.release()
            BridgeState.update { BridgeStatus() }
            t?.quitSafely()
        }
    }

    /** Выбрать источник заново и синхронизировать. Только на потоке моста. */
    private fun refresh() {
        if (instance !== this) return
        val settings = LaneApp.prefs.current
        val quiet = if (settings.quietInCalls) Quietness.detect(this) else null
        val active = runCatching { sessions.getActiveSessions(component) }.getOrElse {
            Log.w(LaneApp.TAG, "no session access", it)
            emptyList()
        }.filterNot(::isMirror)
        val chosen = SessionPicker.pick(
            candidates = active.map { Candidate(it.sessionToken, it.packageName, isPlaying(it.playbackState)) },
            currentId = controller?.sessionToken,
            ownPackage = packageName,
            allowed = { it == LaneApp.SOURCE_PACKAGE || (settings.anyPlayer && it !in NATIVE_PLAYERS) },
        )
        val next = chosen?.let { c -> active.firstOrNull { it.sessionToken == c.id } }
        if (next == null || quiet != null) {
            detach()
            BridgeState.update { it.copy(mirroring = false, quiet = quiet, nowPlaying = null) }
            return
        }
        if (next.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = next
            wasPlaying = false
            next.registerCallback(callback, handler)
            Log.i(LaneApp.TAG, "mirroring ${next.packageName}")
        }
        BridgeState.update { it.copy(quiet = null) }
        sync()
    }

    /** Перенести метаданные и состояние источника в нашу сессию. Только на потоке моста. */
    private fun sync() {
        if (instance !== this) return
        val c = controller ?: return
        val m = mirror ?: return
        // Метаданные — один раз: каждое чтение заново распаковывает полноразмерную обложку.
        val meta = c.metadata
        val state = c.playbackState
        m.source = c
        m.syncMetadata(meta) { appIcon(c.packageName) }
        m.syncState(state)
        m.activate()

        // Нет состояния — не играет: иначе беззвучный поток крутился бы вечно.
        val playing = isPlaying(state)
        val a = anchor
        if (a != null) {
            if (LaneApp.prefs.current.continuousAnchor) {
                a.hold(playing)
            } else {
                a.hold(false)
                if (playing && !wasPlaying) a.pulse()
            }
        }
        wasPlaying = playing
        publish(c, meta, state, playing, m.uiArt)
    }

    private fun detach() {
        controller?.unregisterCallback(callback)
        controller = null
        wasPlaying = false
        anchor?.stop()
        mirror?.stop()
    }

    private fun publish(c: MediaController, meta: MediaMetadata?, state: PlaybackState?, playing: Boolean, art: Bitmap?) {
        val pkg = c.packageName
        val label = labels.getOrPut(pkg) {
            runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        }
        val previous = BridgeState.status.value.nowPlaying
        // Та же обложка — тот же ImageBitmap: Compose не перерисовывает её и не запускает Crossfade зря.
        val image = if (previous != null && previous.packageName == pkg && previous.artSource === art) previous.art else art?.asImageBitmap()
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val now = NowPlaying(
            packageName = pkg,
            appLabel = label,
            title = title,
            artist = artist,
            art = image,
            artSource = art,
            playing = playing,
            durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            positionMs = state?.position ?: -1L,
            positionAt = state?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            // Прогресс бежит сам только при обычном воспроизведении: буферизация и перемотка его не двигают.
            speed = if (state?.state == PlaybackState.STATE_PLAYING) state.playbackSpeed else 0f,
        )
        BridgeState.update { it.copy(mirroring = true, nowPlaying = now) }
    }

    private fun appIcon(pkg: String): Bitmap? = runCatching {
        packageManager.getApplicationIcon(pkg).toBitmap(width = 256, height = 256)
    }.getOrNull()

    /** Кнопки управления на экране приложения. */
    fun control(action: (MediaController.TransportControls) -> Unit) {
        handler.post { controller?.transportControls?.let(action) }
    }

    /** Кнопка гарнитуры: в источник, а если его сейчас нет — напрямую в SkLane. */
    fun dispatchMediaButton(event: KeyEvent) {
        handler.post {
            val c = controller
            if (c != null) c.dispatchMediaButtonEvent(event) else MediaButtonReceiver.forwardToSource(this, event)
        }
    }

    /**
     * Открыть плеер-источник (тап по острову). [viaSession] — сначала его собственный экран
     * сессии (ведёт прямо на «Сейчас играет»); разрешено только из нашего неэкспортированного
     * трамплина. Иначе — обычный запуск приложения.
     */
    fun openSource(context: Context, viaSession: Boolean): Boolean {
        val c = controller ?: return false
        if (viaSession) {
            val options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(allowStartMode()).toBundle()
            val sent = c.sessionActivity?.let { pi ->
                runCatching { pi.send(context, 0, null, null, null, null, options) }.isSuccess
            } ?: false
            if (sent) return true
        }
        val launch = packageManager.getLaunchIntentForPackage(c.packageName) ?: return false
        return runCatching { context.startActivity(launch) }.isSuccess
    }

    companion object {
        private const val WATCHDOG_MS = 10_000L

        /** Эти плееры остров и так показывает сам — второй, наш, был бы дублем. */
        private val NATIVE_PLAYERS = setOf(
            "com.spotify.music",
            "ru.yandex.music",
            "com.apple.android.music",
            "com.android.bbkmusic",
        )

        @Suppress("DEPRECATION")
        private fun allowStartMode(): Int =
            if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
            else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED

        @Volatile
        var instance: LaneListener? = null
            private set

        /** Сессия другого экземпляра моста (другой сборки) — зеркалить зеркало нельзя, команды пошли бы по кругу. */
        private fun isMirror(c: MediaController): Boolean =
            c.tag == MirrorSession.TAG || runCatching { c.extras?.getBoolean(MirrorSession.EXTRA_MIRROR) == true }.getOrDefault(false)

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
    }
}
