package com.laneisland.remote

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.laneisland.bridge.LaneListener
import com.laneisland.link.LaneLinks

/**
 * «Поделиться» → «На магнитолу»: Lane на телефоне делится треком, альбомом или плейлистом, а
 * мост отправляет ссылку на магнитолу, где её открывает Lane. Окна нет — только всплывающие подсказки.
 */
class ShareToCarActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        val url = LaneLinks.extract(text)
        val listener = LaneListener.instance
        when {
            url == null -> say("Это не ссылка Lane — поделитесь треком или плейлистом из Lane", "That's not a Lane link — share a track or playlist from Lane")
            listener == null -> say("LaneIsland не запущен — откройте его и выдайте доступ к уведомлениям", "LaneIsland isn't running — open it and grant notification access")
            else -> listener.shareToCar(url)
        }
        finish()
    }

    private fun say(ru: String, en: String) {
        val text = if (resources.configuration.locales[0].language == "ru") ru else en
        Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
    }
}
