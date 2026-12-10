package com.laneisland.bridge

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.UiModeManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import com.laneisland.LaneApp
import com.laneisland.MainActivity
import com.laneisland.link.Frame
import com.laneisland.remote.CarLink
import com.laneisland.remote.CommandGate
import com.laneisland.remote.RemoteSource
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
    /** Что сейчас в острове: плеер телефона или магнитолы. */
    @Volatile
    private var source: Source? = null
    /** Связь с магнитолой, если она выбрана в настройках. */
    private var car: CarLink? = null
    private var remote: RemoteSource? = null
    private var wasPlaying = false
    private var wasVisible = false
    /** Остров убран после паузы — вернётся, когда источник снова заиграет. */
    private var pausedHidden = false
    private var onScreen: SourceOnScreen? = null
    /** Обложка для экрана приложения: живёт дольше сессии-зеркала, которую мы пересоздаём. */
    private var lastUiArt: Bitmap? = null
    private var artLoader = ArtLoader()
    /** Для нового трека ждём скачанную обложку до [ART_WAIT_MS], чтобы остров сразу показал правильную. */
    private var artWaitUrl: String? = null
    private var artWaitUntil = 0L
    private var lastWebArt: Bitmap? = null
    /** Заменённые сессии, которые доживают [RETIRE_DELAY_MS]. */
    private var retiring = ArrayList<MirrorSession>()
    /** Был ли у магнитолы трек в прошлом кадре: выбор источника меняется только вместе с этим. */
    private var carHadTrack = false
    private var carWasConnected = false
    /** Команды для магнитолы: системные play/pause телефона в машину не пускаем. Только поток моста. */
    private val commandGate = CommandGate(SystemClock::elapsedRealtime) {
        getSystemService(PowerManager::class.java).isInteractive
    }
    private val syncLater = Runnable { sync() }
    private var expandWatcher: IslandExpandWatcher? = null
    /** Раскрытый плеер долго без нажатий — сворачиваем в капсулу. */
    private val collapseIsland = Runnable { collapse() }
    /** Острова нет, хотя он должен быть (его перехватил звук самого SkLane) — возвращаем. */
    private val healIsland = Runnable { heal() }
    private var lastHealAt = 0L

    private val hideAfterPause = Runnable {
        pausedHidden = true
        sync()
    }
    private val labels = HashMap<String, String>()

    private val sessions by lazy { getSystemService(MediaSessionManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val component by lazy { ComponentName(this, LaneListener::class.java) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = sync()
        override fun onPlaybackStateChanged(state: PlaybackState?) = sync()
        override fun onSessionDestroyed() = refresh()
    }
    /**
     * При смене трека плеер останавливает свой звук и сразу запускает новый — Origin Player на это
     * убирает остров. Узнаём об этом по набору медиа-потоков в системе и сразу после того, как
     * плеер закончит, запускаем свой беззвучный трек: последнее событие снова наше, остров остаётся.
     */
    private var mediaPlayers: Set<String> = emptySet()
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            val now = configs.mapNotNullTo(HashSet(), ::mediaPlayerState)
            // Новый запущенный поток: Origin Player переключится на него за несколько десятков
            // миллисекунд, поэтому свой запускаем тут же — тогда последним снова будет наш.
            val started = now.any { it.endsWith(":started") && it !in mediaPlayers }
            mediaPlayers = now
            if (started && wasVisible && wasPlaying && anchor?.startedRecently() == false) {
                anchor?.kick(0, force = true)
            }
        }
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { refresh() }
    private val modeListener = AudioManager.OnModeChangedListener { mode ->
        disrupt("audio mode $mode")
        refresh()
    }
    private val carReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Android Auto включает и выключает автомобильный режим вместе с проекцией.
            disrupt(if (intent.action == UiModeManager.ACTION_ENTER_CAR_MODE) "car mode on" else "car mode off")
            handler.post { refresh() }
        }
    }

    /**
     * События, после которых система телефона сама шлёт play/pause «текущему плееру» — то есть нам.
     * Нам они нужны только как отметка времени для [commandGate].
     */
    private val disruptionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val reason = when (intent.action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> "audio becoming noisy"
                BluetoothDevice.ACTION_ACL_CONNECTED -> "bt acl connected"
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> "bt acl disconnected"
                BluetoothAdapter.ACTION_STATE_CHANGED -> "bt adapter state ${intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)}"
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> "bt a2dp state ${intent.getIntExtra(BluetoothA2dp.EXTRA_STATE, -1)}"
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> "bt hfp state ${intent.getIntExtra(BluetoothHeadset.EXTRA_STATE, -1)}"
                else -> return
            }
            disrupt(reason)
        }
    }

    /** Аудиовыход появился или пропал (Android Auto, Bluetooth, USB). Первый вызов — просто текущий список. */
    private var devicesKnown = false
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!devicesKnown) {
                devicesKnown = true
                return
            }
            outputs(added)?.let { disrupt("audio output added $it") }
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            outputs(removed)?.let { disrupt("audio output removed $it") }
        }

        private fun outputs(devices: Array<out AudioDeviceInfo>): String? =
            devices.filter { it.isSink }.takeIf { it.isNotEmpty() }?.joinToString(",") { "type${it.type}" }
    }

    /** Отметить встряску для [commandGate]. С любого потока. */
    private fun disrupt(reason: String) {
        handler.post {
            if (instance !== this) return@post
            commandGate.disrupted(reason)
            if (source is RemoteSource) Log.i(LaneApp.TAG, "disruption: $reason")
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
        artLoader = ArtLoader()
        val t = HandlerThread("lane-bridge").also { it.start() }
        thread = t
        handler = Handler(t.looper)
        val executor = Executor { handler.post(it) }
        // Сессия-зеркало создаётся только когда остров действительно нужен.
        mirror = null
        anchor = AudioAnchor(handler, audio)
        onScreen = SourceOnScreen(this, handler) { sync() }
        expandWatcher = IslandExpandWatcher(
            this,
            handler,
            onShownChange = { shown ->
                handler.removeCallbacks(healIsland)
                if (!shown) handler.postDelayed(healIsland, HEAL_DELAY_MS)
            },
            onChange = { expanded -> if (expanded) scheduleCollapse() else handler.removeCallbacks(collapseIsland) },
        ).also { it.start() }
        instance = this

        runCatching { sessions.addOnActiveSessionsChangedListener(sessionsListener, component, handler) }
            .onFailure { Log.w(LaneApp.TAG, "sessions listener", it) }
        audio.addOnModeChangedListener(executor, modeListener)
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        val carFilter = IntentFilter().apply {
            addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
            addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
        }
        registerReceiver(carReceiver, carFilter, null, handler, RECEIVER_NOT_EXPORTED)
        val disruptionFilter = IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        // События Bluetooth шлёт не system_server, а процесс Bluetooth — как и в CarLink, EXPORTED.
        registerReceiver(disruptionReceiver, disruptionFilter, null, handler, RECEIVER_EXPORTED)
        devicesKnown = false
        audio.registerAudioDeviceCallback(deviceCallback, handler)

        // Смена настроек в приложении сразу применяется к острову.
        scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher()).also { s ->
            s.launch { LaneApp.prefs.settings.drop(1).collect { syncCar(); refresh() } }
        }

        BridgeState.update { it.copy(listenerConnected = true) }
        handler.post { syncCar() }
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
        if (sbn.packageName == (source as? LocalSource)?.packageName) handler.post { refresh() }
    }

    private fun teardown() {
        if (instance !== this) return
        instance = null
        val h = handler
        val t = thread
        // Забираем ссылки сейчас: если слушатель тут же переподключится, новые объекты не пострадают.
        val c = source
        val link = car
        car = null
        remote = null
        val a = anchor
        val m = mirror
        val r = retiring
        retiring = ArrayList()
        val o = onScreen
        val w = expandWatcher
        expandWatcher = null
        source = null
        anchor = null
        mirror = null
        onScreen = null
        thread = null
        wasPlaying = false
        wasVisible = false
        pausedHidden = false
        h.removeCallbacks(watchdog)
        h.removeCallbacks(hideAfterPause)
        h.removeCallbacks(syncLater)
        h.removeCallbacks(collapseIsland)
        h.removeCallbacks(healIsland)
        artLoader.shutdown()
        scope?.cancel()
        scope = null
        runCatching { sessions.removeOnActiveSessionsChangedListener(sessionsListener) }
        runCatching { audio.removeOnModeChangedListener(modeListener) }
        runCatching { audio.unregisterAudioPlaybackCallback(playbackCallback) }
        runCatching { unregisterReceiver(carReceiver) }
        runCatching { unregisterReceiver(disruptionReceiver) }
        runCatching { audio.unregisterAudioDeviceCallback(deviceCallback) }
        // Освобождаем всё на потоке моста — после любой уже начатой синхронизации — и только потом
        // сбрасываем состояние для экрана, чтобы запоздавшая публикация его не перезаписала.
        h.post {
            (c as? LocalSource)?.controller?.unregisterCallback(callback)
            c?.release()
            link?.stop()
            o?.stop()
            w?.stop()
            a?.release()
            m?.release()
            r.forEach { it.discard() }
            r.clear()
            // Слушатель мог уже переподключиться — его свежее состояние не затираем.
            if (instance == null) BridgeState.update { BridgeStatus() }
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
            currentId = (source as? LocalSource)?.controller?.sessionToken,
            ownPackage = packageName,
            allowed = { it == LaneApp.SOURCE_PACKAGE || (settings.anyPlayer && it !in NATIVE_PLAYERS) },
        )
        val local = chosen?.let { c -> active.firstOrNull { it.sessionToken == c.id } }
        // Магнитола на связи и в ней что-то есть: она важнее плеера телефона, если тот не играет.
        val carSource = remote?.takeIf { car?.snapshot?.now?.track != null }
        val next: Source? = when {
            local != null && isPlaying(local.playbackState) -> currentOr(local)
            carSource != null -> carSource
            local != null -> currentOr(local)
            else -> null
        }
        if (next == null || quiet != null) {
            detach()
            BridgeState.update { it.copy(mirroring = false, quiet = quiet, hidden = null, nowPlaying = null) }
            return
        }
        if (next.id != source?.id) {
            source?.let(::forget)
            source = next
            wasPlaying = false
            wasVisible = false
            pausedHidden = false
            handler.removeCallbacks(hideAfterPause)
            if (next is LocalSource) next.controller.registerCallback(callback, handler)
            Log.i(LaneApp.TAG, "mirroring ${next.packageName}" + if (next is RemoteSource) " (car)" else "")
        }
        BridgeState.update { it.copy(quiet = null) }
        sync()
    }

    /** Тот же плеер — тот же объект источника: в нём живёт перемотка. */
    private fun currentOr(controller: MediaController): Source {
        val cur = source
        return if (cur is LocalSource && cur.controller.sessionToken == controller.sessionToken) cur else LocalSource(controller, handler)
    }

    private fun forget(old: Source) {
        if (old is LocalSource) old.controller.unregisterCallback(callback)
        old.release()
    }

    /** Поднять или убрать связь с магнитолой по настройкам. Только на потоке моста. */
    private fun syncCar() {
        if (instance !== this) return
        val settings = LaneApp.prefs.current
        val address = settings.carAddress?.takeIf { CarLink.hasPermission(this) }
        if (car?.address == address && car?.autoConnect == settings.carAutoConnect) return
        car?.stop()
        car = null
        remote = null
        if (address != null) {
            carHadTrack = false
            carWasConnected = false
            val link = CarLink(this, handler, address, settings.carAutoConnect) { onCarChanged() }
            link.onOpened = ::carOpened
            car = link
            remote = RemoteSource(link, handler, commandGate)
            link.start()
        }
        publishCar()
    }

    /**
     * Кадр от магнитолы приходит на каждое её событие. Источник выбираем заново, только когда у
     * магнитолы появился или пропал трек; иначе достаточно перенести состояние в остров.
     */
    private fun onCarChanged() {
        publishCar()
        val connected = car?.snapshot?.connected == true
        if (connected != carWasConnected) {
            carWasConnected = connected
            commandGate.disrupted(if (connected) "car link up" else "car link down")
        }
        val has = car?.snapshot?.now?.track != null
        if (has != carHadTrack) {
            carHadTrack = has
            refresh()
        } else if (source is RemoteSource) {
            sync()
        }
    }

    private fun publishCar() {
        val link = car
        val status = when {
            link == null -> null
            link.snapshot.connected -> {
                val v = link.snapshot.now?.volume?.takeIf { it.max > 0 }
                CarStatus(connected = true, name = link.snapshot.deviceName, volume = v?.current ?: -1, volumeMax = v?.max ?: 0)
            }
            else -> CarStatus(connected = false, name = null)
        }
        BridgeState.update { it.copy(car = status) }
    }

    /** Перенести метаданные и состояние источника в нашу сессию. Только на потоке моста. */
    private fun sync() {
        if (instance !== this) return
        val c = source ?: return
        val settings = LaneApp.prefs.current
        // Метаданные — один раз: каждое чтение заново распаковывает полноразмерную обложку.
        val meta = c.metadata
        val state = c.playbackState
        // Нет состояния — не играет: иначе беззвучный поток крутился бы вечно.
        val playing = isPlaying(state)

        // Пауза: через 5 секунд остров уходит, как у нативных плееров; заиграло — возвращается.
        if (playing || !settings.hideOnPause) {
            handler.removeCallbacks(hideAfterPause)
            pausedHidden = false
        } else if (!pausedHidden && !handler.hasCallbacks(hideAfterPause)) {
            handler.postDelayed(hideAfterPause, HIDE_AFTER_PAUSE_MS)
        }
        // Пока плеер открыт на экране, остров ему не нужен — как у Яндекс Музыки.
        val watcher = onScreen
        // Плеер магнитолы на экране телефона не откроешь — для него это условие не действует.
        watcher?.watch(c.packageName.takeIf { c is LocalSource }, enabled = !pausedHidden && c is LocalSource)
        val sourceOnScreen = watcher?.onScreen == true
        val visible = !pausedHidden && !sourceOnScreen

        val a = anchor
        val artUrl = ArtLoader.webUrl(meta?.getString(MediaMetadata.METADATA_KEY_ART_URI))
            ?: ArtLoader.webUrl(meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI))
            ?: ArtLoader.webUrl(meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI))
        val webArt = artUrl?.let(artLoader::cached)
        lastWebArt = webArt
        if (artUrl != null && webArt == null) artLoader.request(artUrl) { handler.post { sync() } }
        val now = SystemClock.elapsedRealtime()
        if (artUrl != artWaitUrl) {
            artWaitUrl = artUrl
            artWaitUntil = now + ART_WAIT_MS
        }
        val waitForArt = visible && artUrl != null && webArt == null && artLoader.isLoading(artUrl) &&
            now < artWaitUntil && mirror?.shows(meta) != true
        if (waitForArt) {
            // Новый трек, обложка ещё качается — коротко ждём, чтобы не показывать заглушку.
            handler.removeCallbacks(syncLater)
            handler.postDelayed(syncLater, artWaitUntil - now)
            return
        }
        if (visible) {
            var m = mirror ?: newMirror()
            m.source = c
            var change = m.syncMetadata(meta, webArt, { notificationArt(c, meta) }, { appIcon(c.packageName) })
            var replaced: MirrorSession? = null
            if (change == MirrorSession.MetaChange.RealArt) {
                // Заглушку Origin Player запоминает и настоящую обложку того же трека уже не
                // перечитывает — пересоздаём сессию, и остров перерисуется с правильной картинкой.
                replaced = m
                m = newMirror()
                m.source = c
                m.syncMetadata(meta, webArt, { null }, { null })
                change = MirrorSession.MetaChange.Track
            }
            m.syncState(state)
            m.syncVolume(c.volume)
            m.activate()
            replaced?.let(::retire)
            if (a != null) {
                // Музыка играет в машине: тишина моста не должна уйти туда же по Bluetooth —
                // магнитола переключилась бы на «BT-музыку» и остановила свой плеер.
                a.preferSpeaker = c is RemoteSource
                if (settings.continuousAnchor) {
                    a.hold(playing)
                    // Новый трек или возобновление: источник заново запустил свой звук — перехватываем остров обратно.
                    if (playing && (change == MirrorSession.MetaChange.Track || !(wasPlaying && wasVisible))) a.kick()
                } else {
                    a.hold(false)
                    if (playing && !(wasPlaying && wasVisible)) a.pulse()
                }
            }
            lastUiArt = m.uiArt ?: lastUiArt
        } else {
            // Остановленную сессию Origin Player держит пустой капсулой — поэтому зеркало
            // уничтожаем целиком и создаём заново, когда остров снова понадобится.
            a?.stop()
            mirror?.release()
            mirror = null
        }
        wasPlaying = playing
        wasVisible = visible
        val hidden = when {
            pausedHidden -> Hidden.Paused
            sourceOnScreen -> Hidden.SourceOnScreen
            else -> null
        }
        publish(c, meta, state, playing, lastUiArt, visible, hidden)
    }

    private fun newMirror(): MirrorSession = MirrorSession(this, handler).also { m ->
        m.onCommand = { if (expandWatcher?.expanded == true) scheduleCollapse() }
        mirror = m
        // Слушатель отключили посреди синхронизации — сессию никто не освободит, остался бы лишний остров.
        if (instance !== this) handler.post { if (mirror === m) mirror = null; m.release() }
    }

    fun checkIslandSoon() {
        if (instance !== this) return
        handler.removeCallbacks(healIsland)
        handler.postDelayed(healIsland, HEAL_DELAY_MS)
    }

    private fun heal() {
        if (instance !== this) return
        val watcher = expandWatcher ?: return
        if (watcher.shown || !wasVisible || !wasPlaying || LaneApp.uiForeground) return
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        if (!getSystemService(PowerManager::class.java).isInteractive) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastHealAt < HEAL_THROTTLE_MS) {
            handler.postDelayed(healIsland, HEAL_THROTTLE_MS - (now - lastHealAt))
            return
        }
        lastHealAt = now
        anchor?.kick(0, force = true)
    }

    /** Таймер сворачивания: заново с каждым раскрытием и каждым нажатием в острове. */
    private fun scheduleCollapse() {
        handler.removeCallbacks(collapseIsland)
        val sec = LaneApp.prefs.current.collapseAfterSec
        if (sec > 0) handler.postDelayed(collapseIsland, sec * 1000L)
    }

    /**
     * Свернуть раскрытый плеер. Команды «свернуть» у Origin Player нет, но новую сессию он
     * показывает капсулой — поэтому зеркало пересоздаётся с теми же данными.
     */
    private fun collapse() {
        if (instance !== this || expandWatcher?.expanded != true) return
        val c = source ?: return
        val old = mirror ?: return
        val m = newMirror()
        m.source = c
        m.syncMetadata(c.metadata, lastWebArt, { notificationArt(c, c.metadata) }, { appIcon(c.packageName) })
        m.syncState(c.playbackState)
        m.syncVolume(c.volume)
        m.activate()
        // Пока старая сессия существует (даже неактивная), Origin Player держит плеер раскрытым —
        // поэтому здесь её уничтожаем сразу. Остров пропадает на ~0,3 с: команды «свернуть» нет.
        old.onCommand = null
        old.discard()
        if (isPlaying(c.playbackState)) anchor?.kick(0, force = true)
        // Раскрытие сохранилось — следующая попытка через тот же срок.
        scheduleCollapse()
    }

    /**
     * Сессию, которую заменила новая, убираем не сразу и без «стоп»: если старая исчезнет раньше,
     * чем Origin Player перейдёт на новую, остров на миг закроется и откроется заново.
     */
    private fun retire(old: MirrorSession) {
        old.onCommand = null
        old.source = null
        retiring += old
        handler.postDelayed({ if (retiring.remove(old)) old.discard() }, RETIRE_DELAY_MS)
    }

    /**
     * Обложка из карточки плеера в шторке, если в сессии её ещё нет. Только когда карточка уже
     * про этот же трек: сразу после переключения там ещё висит картинка прошлого.
     */
    private fun notificationArt(c: Source, meta: MediaMetadata?): Bitmap? = runCatching {
        if (c !is LocalSource) return@runCatching null
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return@runCatching null
        activeNotifications
            .firstOrNull { it.packageName == c.packageName && it.notification.extras.containsKey(NotificationCompat.EXTRA_MEDIA_SESSION) }
            ?.notification
            ?.takeIf { it.extras.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString() == title }
            ?.getLargeIcon()?.loadDrawable(this)?.toBitmap()
    }.getOrNull()

    private fun detach() {
        source?.let(::forget)
        source = null
        wasPlaying = false
        wasVisible = false
        pausedHidden = false
        handler.removeCallbacks(hideAfterPause)
        onScreen?.watch(null, enabled = false)
        anchor?.stop()
        mirror?.release()
        mirror = null
        lastUiArt = null
    }

    private fun publish(
        c: Source,
        meta: MediaMetadata?,
        state: PlaybackState?,
        playing: Boolean,
        art: Bitmap?,
        visible: Boolean,
        hidden: Hidden?,
    ) {
        val pkg = c.packageName
        val label = c.label ?: labels.getOrPut(pkg) {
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
            remote = c is RemoteSource,
        )
        BridgeState.update { it.copy(mirroring = visible, hidden = hidden, nowPlaying = now) }
    }

    private fun appIcon(pkg: String): Bitmap? = runCatching {
        packageManager.getApplicationIcon(pkg).toBitmap(width = 256, height = 256)
    }.getOrNull()

    /** Кнопки на экране приложения — тоже медиа-клавишами, как и команды из острова. */
    fun pressKey(keyCode: Int) {
        handler.post { source?.press(keyCode, CommandOrigin.App) }
    }

    /** Кнопка гарнитуры: в источник, а если его сейчас нет — напрямую в SkLane. */
    fun dispatchMediaButton(event: KeyEvent) {
        handler.post {
            val c = source
            if (c != null) c.mediaButton(event, CommandOrigin.Receiver) else MediaButtonReceiver.forwardToSource(this, event)
        }
    }

    /**
     * Открыть плеер-источник (тап по острову). [viaSession] — сначала его собственный экран
     * сессии (ведёт прямо на «Сейчас играет»); разрешено только из нашего неэкспортированного
     * трамплина. Иначе — обычный запуск приложения.
     */
    fun openSource(context: Context, viaSession: Boolean): Boolean {
        val src = source ?: return false
        if (src !is LocalSource) {
            // Плеер играет в машине — на телефоне открываем пульт, то есть себя.
            if (!viaSession) return false
            val ui = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(ui) }.isSuccess
        }
        val c = src.controller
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

    /** Громкость магнитолы ползунком на экране приложения. */
    fun setCarVolume(value: Int) {
        handler.post { car?.send(Frame.Command(Frame.VOLUME_SET, value.toLong())) }
    }

    /** Ссылка из «Поделиться» ждёт ответа магнитолы. */
    private var sharing: String? = null
    private val shareTimeout = Runnable {
        val url = sharing ?: return@Runnable
        sharing = null
        val link = car
        if (link?.snapshot?.connected == true) {
            toast("Отправлено, но магнитола не ответила — обновите LaneIsland Car", "Sent, but the head unit didn't reply — update LaneIsland Car")
        } else {
            link?.cancelOpen()
            toast("Магнитола не на связи — проверьте Bluetooth и LaneIsland Car на ней", "The head unit isn't reachable — check Bluetooth and LaneIsland Car on it")
        }
        Log.i(LaneApp.TAG, "share to car timed out: ${url.take(48)}")
    }

    /** «Поделиться» → магнитола: открыть ссылку Lane на магнитоле. */
    fun shareToCar(url: String) {
        handler.post {
            val link = car
            if (link == null) {
                toast("Сначала выберите магнитолу в LaneIsland", "Pick the head unit in LaneIsland first")
                return@post
            }
            handler.removeCallbacks(shareTimeout)
            sharing = url
            if (link.open(url)) {
                handler.postDelayed(shareTimeout, SHARE_REPLY_MS)
            } else {
                toast("Подключаемся к магнитоле…", "Connecting to the head unit…")
                handler.postDelayed(shareTimeout, SHARE_CONNECT_MS)
            }
        }
    }

    private fun carOpened(result: Frame.Opened) {
        if (result.url != sharing) return
        sharing = null
        handler.removeCallbacks(shareTimeout)
        when {
            result.ok && result.reason.isEmpty() -> toast("Открыто в Lane на магнитоле", "Opened in Lane on the head unit")
            result.ok -> toast("Отправлено — если Lane не открылся, нажмите уведомление на магнитоле", "Sent — if Lane didn't open, tap the notification on the head unit")
            result.reason == "no_lane" -> toast("На магнитоле нет Lane", "Lane isn't installed on the head unit")
            else -> toast("Магнитола не открыла ссылку", "The head unit couldn't open the link")
        }
    }

    private fun toast(ru: String, en: String) {
        val text = if (resources.configuration.locales[0].language == "ru") ru else en
        Handler(mainLooper).post { Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show() }
    }

    /** Кнопка «Подключить» в приложении. */
    fun connectCarNow() {
        handler.post { car?.connectNow() }
    }

    /** В острове сейчас плеер магнитолы. */
    val isRemote: Boolean get() = source is RemoteSource

    companion object {
        private const val WATCHDOG_MS = 10_000L
        private const val SHARE_REPLY_MS = 6_000L
        /** Подключение — до 10 с, плюс ответ магнитолы. */
        private const val SHARE_CONNECT_MS = 22_000L
        private const val HIDE_AFTER_PAUSE_MS = 5_000L
        private const val ART_WAIT_MS = 1_200L
        private const val HEAL_DELAY_MS = 600L
        private const val HEAL_THROTTLE_MS = 3_000L
        private const val RETIRE_DELAY_MS = 800L
        private val OWN_UID_MARK = "u/pid:${android.os.Process.myUid()}/"
        private val PLAYER_STATE = Regex("""piid:(\d+).*?state:(\w+)""")

        /**
         * «номер:состояние» медиа-потока. Номер и состояние система посторонним отдаёт только в
         * тексте описания (поля скрыты). Если формат когда-нибудь поменяется, набор останется пустым —
         * сработают запасные толчки по смене трека и самовосстановление.
         */
        private fun mediaPlayerState(c: AudioPlaybackConfiguration): String? {
            if (c.audioAttributes.usage != AudioAttributes.USAGE_MEDIA) return null
            val text = c.toString()
            // Наш беззвучный трек — не «чужой поток»: иначе толчок вызывал бы следующий толчок.
            if (text.contains(OWN_UID_MARK)) return null
            val m = PLAYER_STATE.find(text) ?: return null
            return m.groupValues[1] + ":" + m.groupValues[2]
        }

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
