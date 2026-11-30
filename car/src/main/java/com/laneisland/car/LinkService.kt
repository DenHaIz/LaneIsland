package com.laneisland.car

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import com.laneisland.link.Frame
import com.laneisland.link.FrameChannel
import com.laneisland.link.Link

/**
 * Bluetooth-сервер на магнитоле. Без разрешения BLUETOOTH_CONNECT сервис не запускается
 * ([onStartCommand]), а отзыв разрешения убивает процесс — поэтому проверок у каждого вызова нет.
 * Телефон подключается к сервису [Link.SERVICE_UUID]. Одно
 * подключение за раз — новое вытесняет старое (телефон переподключился после обрыва).
 */
@SuppressLint("MissingPermission")
class LinkService : Service() {

    @Volatile
    private var running = false
    private var acceptThread: Thread? = null
    @Volatile
    private var server: BluetoothServerSocket? = null
    @Volatile
    private var channel: FrameChannel? = null

    private val adapter: BluetoothAdapter? by lazy { getSystemService(BluetoothManager::class.java)?.adapter }

    /** Bluetooth включили после старта — сервер поднимается сразу, не дожидаясь повтора. */
    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) wake()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(btReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!canConnect(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val foreground = runCatching {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        }.onFailure { Log.w(CarApp.TAG, "foreground start refused", it) }.isSuccess
        if (!foreground) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            acceptThread = Thread({ acceptLoop() }, "car-link-accept").apply { isDaemon = true; start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { unregisterReceiver(btReceiver) }
        runCatching { server?.close() }
        channel?.close()
        acceptThread?.interrupt()
        CarHub.update { it.copy(serverUp = false, phone = null) }
        super.onDestroy()
    }

    private fun wake() {
        acceptThread?.interrupt()
    }

    private fun acceptLoop() {
        while (running) {
            val a = adapter
            val socket = try {
                if (a == null || !a.isEnabled) throw IllegalStateException("bluetooth off")
                val s = server ?: a.listenUsingRfcommWithServiceRecord(Link.SERVICE_NAME, Link.SERVICE_UUID).also {
                    server = it
                    CarHub.update { st -> st.copy(serverUp = true) }
                    Log.i(CarApp.TAG, "link server up")
                }
                s.accept()
            } catch (e: Exception) {
                // Bluetooth выключен или стек перезапустился — сокет сервера после этого мёртв.
                runCatching { server?.close() }
                server = null
                CarHub.update { it.copy(serverUp = false) }
                if (!running) return
                Log.w(CarApp.TAG, "link server: ${e.message}")
                try {
                    Thread.sleep(RETRY_MS)
                } catch (_: InterruptedException) {
                }
                continue
            }
            attach(socket)
        }
    }

    private fun attach(socket: BluetoothSocket) {
        channel?.close()
        val name = runCatching { socket.remoteDevice.name }.getOrNull() ?: socket.remoteDevice.address
        lateinit var ch: FrameChannel
        ch = FrameChannel(
            socket.inputStream,
            socket.outputStream,
            socket,
            onFrame = { frame -> if (frame is Frame.Command) CarHub.commands?.invoke(frame) },
            onClosed = {
                if (channel === ch) {
                    channel = null
                    CarHub.sink = null
                    CarHub.update { it.copy(phone = null) }
                    Log.i(CarApp.TAG, "phone disconnected")
                }
            },
        )
        channel = ch
        CarHub.sink = { frame -> ch.send(frame) }
        CarHub.update { it.copy(phone = name) }
        ch.start("car-link-read")
        Log.i(CarApp.TAG, "phone connected: $name")
        ch.send(Frame.Hello(Link.VERSION, adapter?.name ?: "car"))
        CarHub.status.value.now?.let(ch::send)
        CarHub.lastArt?.let(ch::send)
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        val ru = resources.configuration.locales[0].language == "ru"
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, if (ru) "Связь с телефоном" else "Phone link", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, CarActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(if (ru) "Пульт для телефона" else "Remote for the phone")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "link"
        private const val NOTIFICATION_ID = 1
        private const val RETRY_MS = 10_000L

        fun canConnect(context: Context) =
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            if (!canConnect(context)) return
            runCatching { context.startForegroundService(Intent(context, LinkService::class.java)) }
                .onFailure { Log.w(CarApp.TAG, "link service start refused", it) }
        }
    }
}

/** После перезагрузки и обновления: слушатель система поднимет сама, сервер — мы. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            LinkService.start(context)
        }
    }
}
