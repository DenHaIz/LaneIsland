package com.laneisland

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.laneisland.bridge.IslandTap
import com.laneisland.bridge.LaneListener
import com.laneisland.keepalive.KeepAliveService
import com.laneisland.keepalive.Rebind
import com.laneisland.ui.HomeScreen
import com.laneisland.ui.theme.LaneTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // OriginPlayer открывает по тапу приложение-владельца сессии, то есть нас. Сразу передаём
        // его настоящему плееру и закрываемся, не оставляя пустой карточки в «Недавних».
        if (savedInstanceState == null && redirectToSource(intent)) {
            super.onCreate(savedInstanceState)
            if (isTaskRoot) finishAndRemoveTask() else finish()
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Rebind.hasAccess(this)) {
            KeepAliveService.start(this)
            Rebind.ensure(this)
        }
        setContent {
            LaneTheme {
                HomeScreen()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        LaneApp.uiForeground = true
    }

    override fun onStop() {
        super.onStop()
        LaneApp.uiForeground = false
        // Origin Player прятал остров, пока мы были на экране, — проверим, что он вернулся.
        LaneListener.instance?.checkIslandSoon()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Приложение уже открыто, а пользователь тапнул по острову — тоже уходим в плеер.
        redirectToSource(intent)
    }

    /**
     * Активность экспортирована, а referrer может подставить кто угодно, поэтому здесь открываем
     * только обычную стартовую активность плеера — никаких чужих PendingIntent.
     */
    private fun redirectToSource(intent: Intent?): Boolean {
        if (intent == null) return false
        // Своё уведомление тоже открывается «из SystemUI», а карточка из «Недавних» повторяет старый интент.
        if (intent.getBooleanExtra(EXTRA_OPEN_UI, false)) return false
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
        val fromIsland = IslandTap.isFromIsland(
            referrerHost = referrer?.host,
            launchFrom = intent.getStringExtra(IslandTap.EXTRA_LAUNCH_FROM),
        )
        if (!fromIsland) return false
        // Музыка играет в машине: тап по острову открывает пульт — этот экран.
        if (LaneListener.instance?.isRemote == true) return false
        if (LaneListener.instance?.openSource(this, viaSession = false) == true) return true
        // Мост ещё не поднялся — хотя бы откроем сам плеер.
        val launch = packageManager.getLaunchIntentForPackage(LaneApp.SOURCE_PACKAGE) ?: return false
        return runCatching { startActivity(launch) }.isSuccess
    }

    companion object {
        const val EXTRA_OPEN_UI = "com.laneisland.extra.OPEN_UI"
    }
}
