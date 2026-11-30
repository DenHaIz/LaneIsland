package com.laneisland.car

/** Плеер на магнитоле, без привязки к MediaController — ради тестов. */
data class CarCandidate(val id: Any, val packageName: String, val playing: Boolean)

/**
 * Какой плеер магнитолы показывать телефону. Играющий важнее стоящего на паузе; текущий выбор
 * не меняется, пока он играет; среди равных — SkLane.
 */
object CarPicker {
    const val PREFERRED = "com.skiy.lane"

    /**
     * Чужие сессии, которые пультом быть не должны: Bluetooth-аудио — это музыка самого телефона
     * (получилась бы петля), телеком — гарнитура в звонке.
     */
    val IGNORED = setOf("com.android.bluetooth", "com.android.server.telecom")

    fun pick(candidates: List<CarCandidate>, currentId: Any?, ownPackage: String): CarCandidate? {
        val usable = candidates.filter { it.packageName != ownPackage && it.packageName !in IGNORED }
        if (usable.isEmpty()) return null
        val current = usable.firstOrNull { it.id == currentId }
        if (current?.playing == true) return current
        val playing = usable.filter { it.playing }
        if (playing.isNotEmpty()) return playing.firstOrNull { it.packageName == PREFERRED } ?: playing.first()
        return current ?: usable.firstOrNull { it.packageName == PREFERRED } ?: usable.first()
    }
}
