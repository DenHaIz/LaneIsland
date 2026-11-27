package com.laneisland.bridge

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import com.laneisland.LaneApp

/**
 * Кнопки гарнитуры, пришедшие на нашу сессию, — в плеер-источник. Система запоминает последнего
 * «звучавшего» получателя кнопок, и это может оказаться мост; если моста сейчас нет (процесс только
 * поднялся, плеер закрыт), отдаём нажатие самому SkLane — иначе продолжить музыку с наушников не выйдет.
 */
class MediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return
        val event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return
        val listener = LaneListener.instance
        if (listener != null) listener.dispatchMediaButton(event) else forwardToSource(context, event)
    }

    companion object {
        fun forwardToSource(context: Context, event: KeyEvent) {
            val probe = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(LaneApp.SOURCE_PACKAGE)
            val receivers = runCatching { context.packageManager.queryBroadcastReceivers(probe, 0) }.getOrDefault(emptyList())
            receivers.forEach { info ->
                val target = Intent(Intent.ACTION_MEDIA_BUTTON)
                    .setComponent(ComponentName(info.activityInfo.packageName, info.activityInfo.name))
                    .putExtra(Intent.EXTRA_KEY_EVENT, event)
                runCatching { context.sendBroadcast(target) }
            }
        }
    }
}
