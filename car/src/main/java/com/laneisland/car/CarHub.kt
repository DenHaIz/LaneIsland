package com.laneisland.car

import android.app.Application
import com.laneisland.link.Frame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CarApp : Application() {
    companion object {
        const val TAG = "LaneIslandCar"
    }
}

data class CarStatus(
    val listenerConnected: Boolean = false,
    /** Bluetooth-сервер слушает. */
    val serverUp: Boolean = false,
    /** Имя подключённого телефона или `null`. */
    val phone: String? = null,
    val now: Frame.Now? = null,
)

/**
 * Связка двух сервисов одного процесса: слушатель сессий ([CarListener]) публикует сюда, что
 * играет, Bluetooth-сервер ([LinkService]) отдаёт это телефону и возвращает его команды.
 */
object CarHub {
    private val state = MutableStateFlow(CarStatus())
    val status: StateFlow<CarStatus> = state.asStateFlow()

    @Volatile
    var lastArt: Frame.Art? = null
        private set

    /** Кому отдавать новые кадры: текущее подключение телефона. */
    @Volatile
    var sink: ((Frame) -> Unit)? = null

    /** Кто выполняет команды телефона: слушатель сессий. */
    @Volatile
    var commands: ((Frame.Command) -> Unit)? = null

    /** Собрать «что играет» заново и отправить: телефон только что подключился. */
    @Volatile
    var republish: (() -> Unit)? = null

    fun update(transform: (CarStatus) -> CarStatus) {
        do {
            val prev = state.value
            val next = transform(prev)
        } while (!state.compareAndSet(prev, next))
    }

    fun publishNow(now: Frame.Now) {
        update { it.copy(now = now) }
        sink?.invoke(now)
    }

    fun publishArt(art: Frame.Art) {
        lastArt = art
        sink?.invoke(art)
    }
}
