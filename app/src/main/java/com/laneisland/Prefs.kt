package com.laneisland

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class Settings(
    /** `false` — в остров попадает только SkLane; `true` — любой плеер с активной сессией. */
    val anyPlayer: Boolean = false,
    /**
     * Беззвучный трек держится всё время, пока источник играет. Без него остров на части прошивок
     * появляется и сразу гаснет. Выключено — короткие импульсы только при старте воспроизведения.
     */
    val continuousAnchor: Boolean = true,
    /** Не показывать плеер в острове во время звонка и в режиме автомобиля. */
    val quietInCalls: Boolean = true,
    /** Через 5 секунд после паузы остров уходит, как у Spotify и Яндекс Музыки. */
    val hideOnPause: Boolean = true,
    /** Раскрытый плеер сворачивается в капсулу через столько секунд без нажатий; 0 — никогда. */
    val collapseAfterSec: Int = 20,
    /** Bluetooth-адрес магнитолы с LaneIsland Car; `null` — пульт магнитолы выключен. */
    val carAddress: String? = null,
    /** Закреплённая магнитола: стоит первой в списке, даже когда пульт выключен. */
    val carPinned: String? = null,
    /** Подключаться к магнитоле самому, как только телефон соединился с ней по Bluetooth. */
    val carAutoConnect: Boolean = true,
)

/** Настройки в SharedPreferences: их мало, а читать их нужно синхронно из сервисов. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("lane", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val settings: StateFlow<Settings> = state.asStateFlow()
    val current: Settings get() = state.value

    fun update(transform: (Settings) -> Settings) {
        val next = transform(state.value)
        sp.edit()
            .putBoolean(KEY_ANY, next.anyPlayer)
            .putBoolean(KEY_CONTINUOUS, next.continuousAnchor)
            .putBoolean(KEY_QUIET, next.quietInCalls)
            .putBoolean(KEY_HIDE_ON_PAUSE, next.hideOnPause)
            .putInt(KEY_COLLAPSE, next.collapseAfterSec)
            .putString(KEY_CAR, next.carAddress)
            .putString(KEY_CAR_PINNED, next.carPinned)
            .putBoolean(KEY_CAR_AUTO, next.carAutoConnect)
            .apply()
        state.value = next
    }

    private fun read() = Settings(
        anyPlayer = sp.getBoolean(KEY_ANY, false),
        continuousAnchor = sp.getBoolean(KEY_CONTINUOUS, true),
        quietInCalls = sp.getBoolean(KEY_QUIET, true),
        hideOnPause = sp.getBoolean(KEY_HIDE_ON_PAUSE, true),
        collapseAfterSec = sp.getInt(KEY_COLLAPSE, 20),
        carAddress = sp.getString(KEY_CAR, null),
        carPinned = sp.getString(KEY_CAR_PINNED, null),
        carAutoConnect = sp.getBoolean(KEY_CAR_AUTO, true),
    )

    private companion object {
        const val KEY_ANY = "any_player"
        const val KEY_CONTINUOUS = "continuous_anchor"
        const val KEY_QUIET = "quiet_in_calls"
        const val KEY_HIDE_ON_PAUSE = "hide_on_pause"
        const val KEY_COLLAPSE = "collapse_after_sec"
        const val KEY_CAR = "car_address"
        const val KEY_CAR_PINNED = "car_pinned"
        const val KEY_CAR_AUTO = "car_auto_connect"
    }
}
