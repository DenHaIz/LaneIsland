package com.laneisland.car

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import com.laneisland.link.Frame
import com.laneisland.link.LaneLinks

/**
 * Ссылка Lane с телефона («Поделиться» → магнитола) открывается в Lane на магнитоле.
 *
 * Android 14 не даёт фоновому приложению открывать окна: без разрешения «поверх других окон»
 * запуск молча отбрасывается. Поэтому без него дублируем ссылку уведомлением — его достаточно
 * нажать на экране магнитолы.
 */
object LinkOpener {
    private const val CHANNEL_ID = "links"
    private const val NOTIFICATION_ID = 2

    fun open(context: Context, url: String): Frame.Opened {
        if (!LaneLinks.isLaneLink(url)) return Frame.Opened(url, false, REASON_NOT_LANE)
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            .setPackage(LaneLinks.PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return Frame.Opened(url, false, REASON_NO_LANE)
        val overlay = Settings.canDrawOverlays(context)
        val started = runCatching { context.startActivity(intent) }
            .onFailure { Log.w(CarApp.TAG, "open link failed", it) }
            .isSuccess
        Log.i(CarApp.TAG, "open link: started=$started overlay=$overlay")
        if (started && overlay) return Frame.Opened(url, true)
        notify(context, intent)
        return Frame.Opened(url, started, if (overlay) "" else REASON_BACKGROUND)
    }

    private fun notify(context: Context, intent: Intent) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val ru = context.resources.configuration.locales[0].language == "ru"
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, if (ru) "Ссылки с телефона" else "Links from the phone", NotificationManager.IMPORTANCE_HIGH),
        )
        val pi = PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island)
            .setContentTitle(if (ru) "Открыть в Lane" else "Open in Lane")
            .setContentText(if (ru) "Трек с телефона — нажмите, чтобы включить" else "A track from the phone — tap to play")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setTimeoutAfter(TIMEOUT_MS)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    /** Ссылка не Lane — магнитола её не откроет. */
    const val REASON_NOT_LANE = "not_lane"
    /** На магнитоле нет Lane. */
    const val REASON_NO_LANE = "no_lane"
    /** Нет разрешения «поверх других окон» — открыть могли не дать, ссылка ждёт в уведомлении. */
    const val REASON_BACKGROUND = "background"
    private const val TIMEOUT_MS = 2 * 60_000L
}
