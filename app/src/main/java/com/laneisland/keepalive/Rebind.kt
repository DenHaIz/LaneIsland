package com.laneisland.keepalive

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import com.laneisland.bridge.LaneListener

/**
 * Возврат слушателя уведомлений после убийства процесса. `requestRebind` на части прошивок
 * ничего не делает, поэтому, если через пару секунд слушатель так и не подключился,
 * компонент выключается и включается — система воспринимает это как новый сервис и привязывает его.
 */
object Rebind {
    private const val CHECK_DELAY_MS = 3_000L
    private const val TOGGLE_THROTTLE_MS = 10_000L

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var lastToggleAt = 0L

    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** [done] вызывается, когда проверка закончена (сразу или после попытки переподключения). */
    fun ensure(context: Context, done: () -> Unit = {}) {
        val app = context.applicationContext
        val component = ComponentName(app, LaneListener::class.java)
        val pm = app.packageManager
        // Прерванное выключение-включение могло оставить компонент выключенным — чиним.
        if (pm.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
        }
        if (!hasAccess(app) || LaneListener.instance != null) {
            done()
            return
        }
        runCatching { NotificationListenerService.requestRebind(component) }
        main.postDelayed({
            if (LaneListener.instance == null && hasAccess(app)) toggle(app, component)
            done()
        }, CHECK_DELAY_MS)
    }

    private fun toggle(context: Context, component: ComponentName) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToggleAt < TOGGLE_THROTTLE_MS) return
        lastToggleAt = now
        val pm = context.packageManager
        runCatching {
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
        runCatching {
            pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
        }
    }
}
