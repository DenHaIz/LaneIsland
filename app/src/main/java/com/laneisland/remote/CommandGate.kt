package com.laneisland.remote

import com.laneisland.bridge.CommandOrigin
import com.laneisland.link.Frame
import com.laneisland.link.RepeatFilter

/**
 * Решает, уйдёт ли команда на магнитолу. Наше зеркало для системы телефона — «текущий плеер»
 * (под пакетом Poweramp), и система сама шлёт ему play/pause: при подключении и отключении
 * Android Auto, при отключении Bluetooth-устройства («звук стал громким»), при смене аудиовыхода.
 * Телефонный плеер так и должен себя вести, а музыка в машине от этого остановиться не должна.
 *
 * Правила:
 * - кнопки экрана LaneIsland уходят всегда;
 * - та же команда через ≤ [REPEAT_MS] — повтор, отбрасывается (так приходят дубли системы);
 * - play/pause/stop в течение [SETTLE_MS] после «встряски» ([disrupted]: связь с магнитолой,
 *   Bluetooth, Android Auto, аудиовыход, звонок) отбрасываются, если только это не нажатие
 *   в острове/шторке/на экране блокировки при включённом экране;
 * - pause/stop не от такого нажатия ждут [HOLD_MS] ([Verdict.Hold]): системная пауза приходит
 *   одновременно с событием Bluetooth и может его опередить. Затем [recheck].
 *
 * Не потокобезопасен — только поток моста. [clock] — elapsedRealtime, [interactive] — включён ли экран.
 */
class CommandGate(
    private val clock: () -> Long,
    private val interactive: () -> Boolean,
) {
    sealed interface Verdict {
        data object Send : Verdict
        data object Hold : Verdict
        data class Drop(val reason: String) : Verdict
    }

    private val repeats = RepeatFilter(REPEAT_MS)
    private var disruptedAt = Long.MIN_VALUE
    private var disruption = ""

    /** Что-то в связи или звуке телефона поменялось — системные команды ближайшие секунды не пускаем. */
    fun disrupted(reason: String) {
        disruptedAt = clock()
        disruption = reason
    }

    /** Первая проверка, сразу при получении команды [code] (`Frame.PLAY` …). */
    fun admit(code: Int, origin: CommandOrigin): Verdict {
        val now = clock()
        val repeat = repeats.repeatOf(code, now)
        if (origin == CommandOrigin.App) return Verdict.Send
        if (repeat != null) return Verdict.Drop("repeat after $repeat ms")
        if (code !in TRANSPORT) return Verdict.Send
        if (isUserTap(origin)) return Verdict.Send
        settled(now)?.let { return Verdict.Drop(it) }
        return if (code == Frame.PAUSE || code == Frame.STOP) Verdict.Hold else Verdict.Send
    }

    /** Повторная проверка команды, удержанной в [admit] в момент [at]: не было ли встряски рядом. */
    fun recheck(at: Long): Verdict = settled(at)?.let { Verdict.Drop(it) } ?: Verdict.Send

    /** Нажатие человека: экран включён, и команда пришла от острова, шторки или экрана блокировки. */
    private fun isUserTap(origin: CommandOrigin): Boolean =
        origin is CommandOrigin.Session && origin.pkg in UI_PACKAGES && interactive()

    /** Причина отказа, если команда в момент [at] попала в окно встряски. */
    private fun settled(at: Long): String? {
        val d = disruptedAt
        if (d == Long.MIN_VALUE || d < at - SETTLE_MS) return null
        return if (d <= at) "${at - d} ms after $disruption" else "${d - at} ms before $disruption"
    }

    companion object {
        const val REPEAT_MS = 300L
        const val SETTLE_MS = 10_000L
        const val HOLD_MS = 1_000L

        private val TRANSPORT = setOf(Frame.PLAY, Frame.PAUSE, Frame.STOP)

        /**
         * Кто рисует кнопки плеера: Origin Player (остров, карточка в шторке) и SystemUI.
         * Нажатие в них при включённом экране — точно человек. Если в журнале у нажатий в острове
         * окажется другой пакет — добавить сюда.
         */
        val UI_PACKAGES = setOf("com.vivo.musicwidgetmix", "com.android.systemui")
    }
}
