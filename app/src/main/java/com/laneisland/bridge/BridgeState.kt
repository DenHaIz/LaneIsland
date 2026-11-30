package com.laneisland.bridge

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Что сейчас играет — для экрана приложения. */
@Immutable
data class NowPlaying(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    /** Уменьшенная обложка, уже готовая к отрисовке (декодирована вне main-потока). */
    val art: ImageBitmap?,
    /** Битмап, из которого сделан [art]: по нему узнаём, что обложка не менялась. */
    val artSource: Bitmap?,
    val playing: Boolean,
    val durationMs: Long,
    /** Позиция на момент [positionAt] (elapsedRealtime) и скорость — чтобы UI сам вёл прогресс. */
    val positionMs: Long,
    val positionAt: Long,
    val speed: Float,
    /** Играет на магнитоле, а не на телефоне. */
    val remote: Boolean = false,
) {
    fun positionNow(now: Long = SystemClock.elapsedRealtime()): Long {
        if (!playing || speed == 0f || positionMs < 0) return positionMs.coerceAtLeast(0)
        val p = positionMs + ((now - positionAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

enum class Quiet { Call, Car }

/** Связь с магнитолой: [connected] = false — выбрана, но сейчас не на связи. */
@Immutable
data class CarStatus(
    val connected: Boolean,
    val name: String?,
    /** Громкость музыки на магнитоле; -1 — неизвестна. */
    val volume: Int = -1,
    val volumeMax: Int = 0,
)

/** Почему остров сейчас спрятан, хотя плеер есть. */
enum class Hidden { Paused, SourceOnScreen }

@Immutable
data class BridgeStatus(
    val listenerConnected: Boolean = false,
    /** Наша сессия активна и видна системе. */
    val mirroring: Boolean = false,
    val quiet: Quiet? = null,
    val hidden: Hidden? = null,
    val nowPlaying: NowPlaying? = null,
    /** `null` — магнитола не выбрана. */
    val car: CarStatus? = null,
)

/** Единственный источник правды о мосте: сервис пишет, UI читает. */
object BridgeState {
    private val state = MutableStateFlow(BridgeStatus())
    val status: StateFlow<BridgeStatus> = state.asStateFlow()

    fun update(transform: (BridgeStatus) -> BridgeStatus) {
        do {
            val prev = state.value
            val next = transform(prev)
        } while (!state.compareAndSet(prev, next))
    }
}
