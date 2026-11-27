package com.laneisland.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Загрузка телефона, обновление приложения и периодическая проверка — поднимаем мост. */
class KeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, ACTION_HEALTH -> {
                if (!Rebind.hasAccess(context)) return
                KeepAliveService.start(context)
                KeepAliveService.scheduleHealthCheck(context, 5 * 60_000L)
                // Проверка слушателя занимает пару секунд — держим ресивер живым, пока она не закончится.
                val pending = goAsync()
                Rebind.ensure(context) { pending.finish() }
            }
        }
    }

    companion object {
        const val ACTION_HEALTH = "com.laneisland.action.HEALTH"
    }
}
