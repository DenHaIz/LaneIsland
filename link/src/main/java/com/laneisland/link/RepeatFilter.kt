package com.laneisland.link

/**
 * Узнаёт повтор той же команды через считанные миллисекунды. Человек так быстро не нажимает:
 * это одна команда, пришедшая разными путями (система шлёт её и сессии, и получателю медиа-кнопок)
 * или пачкой после задержки в Bluetooth. Не потокобезопасен — вызывать с одного потока.
 */
class RepeatFilter(private val windowMs: Long) {
    private var lastCode = NONE
    private var lastAt = 0L

    /** Сколько миллисекунд назад была такая же команда, если это повтор; иначе `null`. */
    fun repeatOf(code: Int, now: Long): Long? {
        val since = now - lastAt
        val repeated = code == lastCode && since in 0 until windowMs
        lastCode = code
        lastAt = now
        return if (repeated) since else null
    }

    private companion object {
        const val NONE = Int.MIN_VALUE
    }
}
