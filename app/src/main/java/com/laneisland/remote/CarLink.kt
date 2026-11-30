package com.laneisland.remote

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import com.laneisland.LaneApp
import com.laneisland.link.Frame
import com.laneisland.link.FrameChannel
import com.laneisland.link.Link
import java.util.concurrent.Executors

data class BondedDevice(val address: String, val name: String, val car: Boolean)

/** Что знаем о магнитоле. */
data class CarSnapshot(
    val connected: Boolean = false,
    val deviceName: String? = null,
    val now: Frame.Now? = null,
    /** elapsedRealtime получения [now]: позиция в нём — на этот момент. */
    val nowAt: Long = 0L,
    /** Обложка из кадра магнитолы — только для трека [artKey]. */
    val art: Bitmap? = null,
    val artKey: String? = null,
)

/**
 * Разрешение BLUETOOTH_CONNECT проверяется перед подключением и при выборе магнитолы; его отзыв
 * перезапускает процесс.
 *
 * Связь телефона с приложением на магнитоле по Bluetooth. Телефон подключается сам: при старте,
 * когда Bluetooth соединился с магнитолой (ACL) и после обрыва — с нарастающей паузой, пока
 * магнитола на связи. Состояние и кадры обрабатываются на потоке моста ([handler]).
 */
@SuppressLint("MissingPermission")
class CarLink(
    private val context: Context,
    private val handler: Handler,
    val address: String,
    /** `false` — подключаемся только по [connectNow] (кнопка в приложении). */
    val autoConnect: Boolean,
    private val onChange: () -> Unit,
) {
    @Volatile
    var snapshot = CarSnapshot()
        private set

    private val connector = Executors.newSingleThreadExecutor { r -> Thread(r, "car-link-connect").apply { isDaemon = true } }
    private var channel: FrameChannel? = null
    private var connecting = false
    private var stopped = false
    /** Ответ магнитолы на [open]. Вызывается на потоке моста. */
    var onOpened: ((Frame.Opened) -> Unit)? = null
    /** Ссылка, которую отправим, как только подключимся; со временем постановки в очередь. */
    private var pendingOpen: String? = null
    private var pendingAt = 0L

    /** Попыток подряд без успеха; после [MAX_ATTEMPTS] ждём, пока Bluetooth снова соединится с магнитолой. */
    private var attempts = 0

    /**
     * Соединён ли телефон с магнитолой по Bluetooth (ACL): `null` — событий ещё не было, тогда
     * спрашиваем профили. Без него переподключаться бессмысленно — магнитола уехала или спит.
     */
    private var aclUp: Boolean? = null

    private val connectLater = Runnable { connect() }
    /** Связь продержалась — следующий обрыв снова начнёт с коротких пауз. */
    private val stable = Runnable { attempts = 0 }
    private val ping = object : Runnable {
        override fun run() {
            val ch = channel ?: return
            // Полуоткрытая связь: Bluetooth ещё «соединён», а кадры не идут — закрываем, не дожидаясь ОС.
            if (ch.idleMs > IDLE_MS) {
                Log.i(LaneApp.TAG, "car link idle ${ch.idleMs} ms — closing")
                ch.close()
                return
            }
            ch.send(Frame.Ping)
            handler.postDelayed(this, PING_MS)
        }
    }

    private val aclReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            if (device.address != address) return
            when (intent.action) {
                // Магнитола проснулась и соединилась с телефоном: её приложение поднимется чуть позже —
                // первая попытка с запасом, дальше по нарастающей.
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    aclUp = true
                    if (autoConnect) {
                        attempts = 0
                        schedule(FIRST_DELAY_MS)
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    aclUp = false
                    handler.removeCallbacks(connectLater)
                    channel?.close()
                }
            }
        }
    }

    /** Профили, по которым видно, что телефон сейчас соединён с магнитолой. */
    private val profiles = HashMap<Int, BluetoothProfile>()
    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            handler.post { if (stopped) closeProxy(profile, proxy) else profiles[profile] = proxy }
        }
        override fun onServiceDisconnected(profile: Int) {
            handler.post { profiles.remove(profile) }
        }
    }

    private fun closeProxy(profile: Int, proxy: BluetoothProfile) {
        runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.closeProfileProxy(profile, proxy) }
    }

    private fun carNearby(device: BluetoothDevice): Boolean = aclUp ?: profiles.values.any {
        runCatching { it.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
    }

    fun start() {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.let { a ->
            a.getProfileProxy(context, profileListener, BluetoothProfile.A2DP)
            a.getProfileProxy(context, profileListener, BluetoothProfile.HEADSET)
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        context.registerReceiver(aclReceiver, filter, null, handler, Context.RECEIVER_EXPORTED)
        if (autoConnect) handler.post { connect() }
    }

    /** Подключиться сейчас (кнопка в приложении): сбрасывает счётчик попыток. */
    fun connectNow() {
        handler.post {
            attempts = 0
            connect()
        }
    }

    /** Только на потоке моста. */
    fun stop() {
        stopped = true
        runCatching { context.unregisterReceiver(aclReceiver) }
        handler.removeCallbacks(connectLater)
        handler.removeCallbacks(ping)
        handler.removeCallbacks(stable)
        channel?.close()
        channel = null
        connector.shutdownNow()
        profiles.forEach { (profile, proxy) -> closeProxy(profile, proxy) }
        profiles.clear()
        snapshot = CarSnapshot()
    }

    fun send(command: Frame.Command): Boolean = channel?.send(command) == true

    /**
     * Открыть ссылку Lane на магнитоле. `true` — отправлено сразу; `false` — связи нет: ссылка ждёт
     * подключения, которое начинаем сами. Только на потоке моста.
     */
    fun open(url: String): Boolean {
        if (channel?.send(Frame.Open(url)) == true) return true
        pendingOpen = url
        pendingAt = SystemClock.elapsedRealtime()
        attempts = 0
        connect()
        return false
    }

    /** Ссылка так и не ушла — забыть, чтобы она не открылась неожиданно позже. */
    fun cancelOpen() {
        pendingOpen = null
    }

    private fun schedule(delayMs: Long) {
        if (stopped) return
        handler.removeCallbacks(connectLater)
        handler.postDelayed(connectLater, delayMs)
    }

    private fun connect() {
        if (stopped || connecting || channel != null) return
        if (!hasPermission(context)) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        connecting = true
        attempts++
        connector.execute {
            val socket = runCatching { device.createRfcommSocketToServiceRecord(Link.SERVICE_UUID) }.getOrNull()
            // Через посредника Bluetooth на магнитоле connect() бывает, что не возвращается вовсе —
            // закрытие сокета его прерывает.
            val abort = Runnable { runCatching { socket?.close() } }
            handler.postDelayed(abort, CONNECT_TIMEOUT_MS)
            val ok = socket != null && runCatching { socket.connect() }.isSuccess
            handler.removeCallbacks(abort)
            handler.post {
                connecting = false
                if (stopped) {
                    runCatching { socket?.close() }
                    return@post
                }
                if (!ok || socket == null) {
                    runCatching { socket?.close() }
                    retryLater(device)
                    return@post
                }
                attach(socket, runCatching { device.name }.getOrNull() ?: address)
            }
        }
    }

    private fun attach(socket: android.bluetooth.BluetoothSocket, name: String) {
        lateinit var ch: FrameChannel
        ch = FrameChannel(
            socket.inputStream,
            socket.outputStream,
            socket,
            onFrame = { frame -> handler.post { if (channel === ch) receive(frame) } },
            onClosed = { cause ->
                Log.i(LaneApp.TAG, "car link closed: ${cause?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "closed"}")
                handler.post { if (channel === ch) detached() }
            },
        )
        channel = ch
        handler.removeCallbacks(stable)
        handler.postDelayed(stable, STABLE_MS)
        snapshot = CarSnapshot(connected = true, deviceName = name)
        ch.start("car-link-read")
        ch.send(Frame.Hello(Link.VERSION, "phone"))
        handler.removeCallbacks(ping)
        handler.postDelayed(ping, PING_MS)
        pendingOpen?.let { url ->
            pendingOpen = null
            if (SystemClock.elapsedRealtime() - pendingAt < PENDING_OPEN_MS) ch.send(Frame.Open(url))
        }
        Log.i(LaneApp.TAG, "car connected: $name")
        onChange()
    }

    private fun detached() {
        channel = null
        handler.removeCallbacks(ping)
        handler.removeCallbacks(stable)
        snapshot = CarSnapshot()
        Log.i(LaneApp.TAG, "car disconnected")
        onChange()
        // Обрыв при живом Bluetooth (магнитола перезапустила приложение) — пробуем вернуться.
        // Счётчик не сбрасываем: связь, которая рвётся каждые секунды, не должна долбить магнитолу.
        if (!autoConnect || stopped) return
        val device = runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
        }.getOrNull() ?: return
        retryLater(device)
    }

    /**
     * Следующая попытка: пока Bluetooth соединён с магнитолой — с нарастающей паузой, после
     * [MAX_ATTEMPTS] — раз в минуту. Магнитолы рядом нет — ждём события ACL, ничего не тратя.
     */
    private fun retryLater(device: BluetoothDevice) {
        if (!autoConnect && pendingOpen == null) return
        if (!carNearby(device)) return
        if (attempts < MAX_ATTEMPTS) {
            schedule(RETRY_MS[(attempts - 1).coerceIn(0, RETRY_MS.lastIndex)])
        } else {
            schedule(NEARBY_RETRY_MS)
        }
    }

    private fun receive(frame: Frame) {
        when (frame) {
            is Frame.Now -> {
                val s = snapshot
                val key = frame.track?.key
                snapshot = s.copy(
                    now = frame,
                    nowAt = SystemClock.elapsedRealtime(),
                    art = s.art.takeIf { key != null && key == s.artKey },
                    artKey = s.artKey.takeIf { key != null && key == it },
                )
                onChange()
            }
            is Frame.Art -> {
                val bitmap = runCatching { BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.size) }.getOrNull() ?: return
                snapshot = snapshot.copy(art = bitmap, artKey = frame.trackKey)
                if (snapshot.now?.track?.key == frame.trackKey) onChange()
            }
            is Frame.Opened -> onOpened?.invoke(frame)
            is Frame.Hello -> {
                if (frame.version > Link.VERSION) Log.w(LaneApp.TAG, "car speaks newer protocol ${frame.version}")
            }
            else -> Unit
        }
    }

    companion object {
        private const val PING_MS = 15_000L
        private const val FIRST_DELAY_MS = 4_000L
        private const val MAX_ATTEMPTS = 10
        private const val CONNECT_TIMEOUT_MS = 10_000L
        /** Магнитола шлёт кадр раз в 15 с — три пропущенных подряд значат, что связи нет. */
        private const val IDLE_MS = 45_000L
        private const val STABLE_MS = 30_000L
        private const val NEARBY_RETRY_MS = 60_000L
        private const val PENDING_OPEN_MS = 30_000L
        private val RETRY_MS = longArrayOf(3_000, 5_000, 10_000, 20_000, 30_000, 60_000)

        fun hasPermission(context: Context) =
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /** Сопряжённые устройства для выбора магнитолы; автомобильные — первыми. */
        fun bonded(context: Context): List<BondedDevice> {
            if (!hasPermission(context)) return emptyList()
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
            return runCatching {
                adapter.bondedDevices.map { d ->
                    val cls = d.bluetoothClass?.deviceClass
                    BondedDevice(
                        address = d.address,
                        name = d.alias ?: d.name ?: d.address,
                        car = cls == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || cls == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
                    )
                }.sortedWith(compareBy({ !it.car }, { it.name.lowercase() }))
            }.getOrDefault(emptyList())
        }
    }
}
