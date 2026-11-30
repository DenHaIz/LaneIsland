package com.laneisland.bridge

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Handler
import android.os.PowerManager
import android.os.Process

/**
 * Открыт ли плеер-источник на экране. Нативные плееры сами пропадают из острова, пока их
 * приложение на переднем плане; у моста владелец сессии — он сам, поэтому за источником следим
 * по событиям использования приложений (нужен «Доступ к истории использования»).
 *
 * Системного колбэка на смену приложения нет, поэтому, пока идёт наблюдение, события
 * подтягиваются дважды в секунду — это лёгкий запрос за последние полсекунды. Работает на потоке моста.
 */
class SourceOnScreen(private val context: Context, private val handler: Handler, private val onChange: () -> Unit) {

    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var pkg: String? = null
    private var watching = false
    private var lastQueryAt = 0L

    /** Последнее известное состояние для [pkg]. */
    var onScreen = false
        private set

    private val poll = object : Runnable {
        override fun run() {
            if (!watching) return
            // Экран погашен — плеер на нём быть не может; события не теряются, их заберёт следующий запрос.
            if (power?.isInteractive == false) {
                handler.postDelayed(this, SCREEN_OFF_POLL_MS)
                return
            }
            update()
            handler.postDelayed(this, POLL_MS)
        }
    }

    /** Следить за [packageName], пока [enabled]; без разрешения всегда «не на экране». */
    fun watch(packageName: String?, enabled: Boolean) {
        if (packageName != pkg) {
            pkg = packageName
            onScreen = false
            lastQueryAt = 0L
        }
        val shouldWatch = enabled && packageName != null && hasAccess(context)
        if (shouldWatch == watching) return
        watching = shouldWatch
        handler.removeCallbacks(poll)
        if (shouldWatch) {
            update(notify = false)
            handler.postDelayed(poll, POLL_MS)
        } else {
            // При следующем старте наблюдения состояние узнаём заново.
            onScreen = false
            lastQueryAt = 0L
        }
    }

    fun stop() {
        watching = false
        handler.removeCallbacks(poll)
        pkg = null
        onScreen = false
    }

    private fun update(notify: Boolean = true) {
        val target = pkg ?: return
        val now = System.currentTimeMillis()
        // Первый запрос — за последние полчаса, чтобы узнать, открыт ли плеер прямо сейчас.
        val from = if (lastQueryAt == 0L) now - LOOKBACK_MS else lastQueryAt
        lastQueryAt = now
        val events = runCatching { usage.queryEvents(from, now) }.getOrNull() ?: return
        var state: Boolean? = null
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.packageName != target) continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> state = true
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> state = false
            }
        }
        if (state != null && state != onScreen) {
            onScreen = state
            if (notify) onChange()
        }
    }

    companion object {
        private const val POLL_MS = 500L
        private const val SCREEN_OFF_POLL_MS = 3_000L
        private const val LOOKBACK_MS = 30 * 60_000L

        fun hasAccess(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            return mode == AppOpsManager.MODE_ALLOWED
        }
    }
}
