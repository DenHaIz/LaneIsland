package com.laneisland.keepalive

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.laneisland.LaneApp
import com.laneisland.MainActivity
import com.laneisland.R

/**
 * Держит процесс моста живым: OriginOS охотно усыпляет фоновые приложения, а без процесса
 * нет и нашей сессии в острове. Уведомление — на канале минимальной важности, в шторке оно
 * свёрнуто и не даёт значка в статус-баре.
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val foreground = runCatching {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        }.onFailure { Log.w(LaneApp.TAG, "foreground start refused", it) }.isSuccess
        if (!Rebind.hasAccess(this)) {
            // Доступ к уведомлениям отозван — без него мост бесполезен, процесс держать незачем.
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!foreground) {
            // Без startForeground система через несколько секунд убьёт процесс целиком — лучше остановиться самим.
            Rebind.ensure(this)
            scheduleHealthCheck(this, HEALTH_INTERVAL_MS)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Rebind.ensure(this)
        scheduleHealthCheck(this, HEALTH_INTERVAL_MS)
        return START_STICKY
    }

    /** Смахнули из недавних — через секунду поднимаемся снова. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        scheduleHealthCheck(this, 1_000L)
        super.onTaskRemoved(rootIntent)
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        val ru = resources.configuration.locales[0].language == "ru"
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, if (ru) "Работа моста" else "Bridge service", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_UI, true),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(if (ru) "Плеер выводится в остров" else "Showing the player in the island")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "bridge"
        private const val NOTIFICATION_ID = 1
        private const val HEALTH_INTERVAL_MS = 5 * 60_000L

        fun stop(context: Context) {
            context.stopService(Intent(context, KeepAliveService::class.java))
        }

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, KeepAliveService::class.java)) }
                .onFailure { Log.w(LaneApp.TAG, "keep-alive start refused", it) }
        }

        /** Периодическая проверка: жив ли сервис и привязан ли слушатель. */
        fun scheduleHealthCheck(context: Context, delayMs: Long) {
            val alarm = context.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, KeepAliveReceiver::class.java).setAction(KeepAliveReceiver.ACTION_HEALTH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs, pi)
        }
    }
}
