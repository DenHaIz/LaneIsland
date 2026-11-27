package com.laneisland.bridge

/** Сессия-кандидат в упрощённом виде — чтобы логику выбора можно было проверить без Android. */
data class Candidate<T>(val id: T, val packageName: String, val playing: Boolean)

/**
 * Какую сессию зеркалить в остров.
 *
 * Выбор «липкий»: пока текущий источник играет, его не меняем — иначе при передаче звука
 * от одного плеера другому остров мерцает. Дальше — первый играющий, затем текущий на паузе
 * (остров показывает паузу, как у Spotify), затем любой разрешённый.
 */
object SessionPicker {
    fun <T> pick(
        candidates: List<Candidate<T>>,
        currentId: T?,
        ownPackage: String,
        allowed: (String) -> Boolean,
    ): Candidate<T>? {
        val usable = candidates.filter { it.packageName != ownPackage && allowed(it.packageName) }
        val current = usable.firstOrNull { it.id == currentId }
        if (current != null && current.playing) return current
        return usable.firstOrNull { it.playing } ?: current ?: usable.firstOrNull()
    }
}

/** Откуда открыли приложение: тап по нативному плееру OriginOS нужно перенаправить в источник. */
object IslandTap {
    /** Поверхности, с которых OriginPlayer открывает приложение-владельца сессии. */
    private val islandReferrers = setOf(
        "com.vivo.musicwidgetmix", // карточка плеера в Control Panel и сам остров
        "com.vivo.systemuiplugin", // капсула в статус-баре
        "com.android.systemui", // плеер на экране блокировки
    )

    const val EXTRA_LAUNCH_FROM = "key_launch_from"
    private const val LAUNCH_FROM_MUSIC_MIX = "vivomusicmix"

    fun isFromIsland(referrerHost: String?, launchFrom: String?): Boolean =
        referrerHost in islandReferrers || launchFrom == LAUNCH_FROM_MUSIC_MIX
}
