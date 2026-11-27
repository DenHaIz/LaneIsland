package com.laneisland.bridge

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.provider.Settings
import org.json.JSONObject

/**
 * Раскрыт ли сейчас плеер в острове. OriginOS пишет состояние острова в системную настройку
 * `island_state_json`: у раскрытого плеера Origin Player `islandBaseState` = 4 (у капсулы — 2).
 * Если прошивка не даёт её читать, наблюдатель просто не запускается.
 */
class IslandExpandWatcher(
    context: Context,
    private val handler: Handler,
    private val onShownChange: (Boolean) -> Unit,
    private val onChange: (Boolean) -> Unit,
) {

    private val resolver = context.contentResolver
    private val uri: Uri = Settings.Secure.getUriFor(KEY)
    private val shownUri: Uri = Settings.Secure.getUriFor(KEY_SHOWN)
    private var registered = false

    var expanded = false
        private set

    /** Виден ли сейчас остров вообще (`current_island_state` ≠ 0). */
    var shown = true
        private set

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = check()
    }
    private val shownObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            val now = runCatching { Settings.Secure.getInt(resolver, KEY_SHOWN) }.getOrNull()?.let { it != 0 } ?: return
            if (now != shown) {
                shown = now
                onShownChange(now)
            }
        }
    }

    /** `false` — состояние острова прочитать нельзя, функция недоступна. */
    fun start(): Boolean {
        if (registered) return true
        if (read() == null) return false
        runCatching { resolver.registerContentObserver(uri, false, observer) }.onFailure { return false }
        runCatching { resolver.registerContentObserver(shownUri, false, shownObserver) }
        registered = true
        check()
        return true
    }

    fun stop() {
        if (registered) {
            runCatching { resolver.unregisterContentObserver(observer) }
            runCatching { resolver.unregisterContentObserver(shownObserver) }
        }
        registered = false
        expanded = false
    }

    private fun check() {
        val json = read() ?: return
        val now = parseExpanded(json)
        if (now != expanded) {
            expanded = now
            onChange(now)
        }
    }

    private fun read(): String? = runCatching { Settings.Secure.getString(resolver, KEY) }.getOrNull()

    companion object {
        private const val KEY = "island_state_json"
        private const val KEY_SHOWN = "current_island_state"
        private const val ORIGIN_PLAYER = "com.vivo.musicwidgetmix"
        private const val BASE_EXPANDED = 4

        fun parseExpanded(json: String): Boolean = runCatching {
            val o = JSONObject(json)
            o.optString("sourcePackageName") == ORIGIN_PLAYER && o.optInt("islandBaseState") == BASE_EXPANDED
        }.getOrDefault(false)

        fun readable(context: Context): Boolean =
            runCatching { Settings.Secure.getString(context.contentResolver, KEY) }.getOrNull() != null
    }
}
