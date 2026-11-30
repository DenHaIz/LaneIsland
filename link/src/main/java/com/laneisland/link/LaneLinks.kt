package com.laneisland.link

import java.net.URI

/**
 * Ссылки Lane, которые открывает сам Lane (`MainActivity`, по слепку пакета на магнитоле):
 * `https://sk-lane.com/share/…`, `https://share.sk-lane.com/share/…`, те же с `/playlist-invites/`
 * и `lane://share/…`, `lane://playlist-invites/…`.
 */
object LaneLinks {
    const val PACKAGE = "com.skiy.lane"

    private val HOSTS = setOf("sk-lane.com", "share.sk-lane.com")
    private val PATHS = listOf("/share/", "/playlist-invites/")
    private val LANE_HOSTS = setOf("share", "playlist-invites")
    private val CANDIDATE = Regex("""(?:https?|lane)://[^\s<>"'«»]+""", RegexOption.IGNORE_CASE)

    /** Первая ссылка Lane в тексте «Поделиться» («Слушай в Lane: https://…»); `null` — её нет. */
    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return CANDIDATE.findAll(text)
            .map { it.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':') }
            .firstOrNull(::isLaneLink)
    }

    /** Магнитола проверяет ещё раз: открывать в Lane можно только его собственные ссылки. */
    fun isLaneLink(url: String): Boolean {
        if (url.length > 2048) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val path = uri.rawPath.orEmpty()
        return when (scheme) {
            "https", "http" -> host in HOSTS && PATHS.any { path.startsWith(it) && path.length > it.length }
            "lane" -> host in LANE_HOSTS && path.trim('/').isNotEmpty()
            else -> false
        }
    }
}
