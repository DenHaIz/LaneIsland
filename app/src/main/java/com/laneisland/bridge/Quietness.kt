package com.laneisland.bridge

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioManager

/** Когда плееру в острове не место: идёт звонок или телефон подключён к машине. */
object Quietness {
    private val callModes = setOf(
        AudioManager.MODE_IN_CALL,
        AudioManager.MODE_IN_COMMUNICATION,
        AudioManager.MODE_CALL_SCREENING,
        AudioManager.MODE_CALL_REDIRECT,
        AudioManager.MODE_COMMUNICATION_REDIRECT,
    )

    fun detect(context: Context): Quiet? {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio.mode in callModes) return Quiet.Call
        // Мессенджеры (Teams, Telegram) иногда не переключают режим — ловим голосовой поток.
        val voice = runCatching {
            audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_VOICE_COMMUNICATION }
        }.getOrDefault(false)
        if (voice) return Quiet.Call
        // В машине Android Auto показывает свой плеер — второй, наш, там только мешает.
        val ui = context.getSystemService(UiModeManager::class.java)
        if (ui.currentModeType == Configuration.UI_MODE_TYPE_CAR) return Quiet.Car
        return null
    }
}
