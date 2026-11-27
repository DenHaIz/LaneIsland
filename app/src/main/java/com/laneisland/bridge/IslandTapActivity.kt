package com.laneisland.bridge

import android.app.Activity
import android.os.Bundle
import com.laneisland.LaneApp

/**
 * Невидимый трамплин для тапа по плееру: сразу открывает плеер-источник и исчезает,
 * не оставляя ни кадра интерфейса, ни карточки в «Недавних». Не экспортирован —
 * запускается только нашим же PendingIntent из сессии.
 */
class IslandTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (LaneListener.instance?.openSource(this, viaSession = true) != true) {
            packageManager.getLaunchIntentForPackage(LaneApp.SOURCE_PACKAGE)?.let { runCatching { startActivity(it) } }
        }
        finishAndRemoveTask()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }
}
