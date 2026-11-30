package com.laneisland.bridge

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Загрузка обложек по ссылке из метаданных плеера. SkLane кладёт в сессию картинку не всегда:
 * для части треков там его логотип, а настоящая обложка есть только по `ART_URI` (https).
 * Качаем сами, по одной за раз, и держим последние в памяти.
 */
class ArtLoader {
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "lane-art").apply { isDaemon = true } }
    private val cache = LruCache<String, Bitmap>(CACHE_SIZE)
    private val inFlight = HashSet<String>()
    /** Неудачные загрузки и когда они были: мобильный интернет в машине пропадает ненадолго. */
    private val failed = HashMap<String, Long>()

    @Synchronized
    fun cached(url: String): Bitmap? = cache.get(url)

    /** Начать загрузку, если её ещё не было. [onLoaded] вызывается на потоке загрузки. */
    @Synchronized
    fun request(url: String, onLoaded: () -> Unit): Boolean {
        if (executor.isShutdown || cache.get(url) != null || url in inFlight) return false
        val failedAt = failed[url]
        if (failedAt != null && android.os.SystemClock.elapsedRealtime() - failedAt < RETRY_FAILED_MS) return false
        inFlight += url
        executor.execute {
            val bitmap = runCatching { download(url) }.getOrNull()
            synchronized(this) {
                inFlight -= url
                if (bitmap != null) {
                    cache.put(url, bitmap)
                    failed.remove(url)
                } else {
                    failed[url] = android.os.SystemClock.elapsedRealtime()
                }
            }
            if (bitmap != null) onLoaded()
        }
        return true
    }

    @Synchronized
    fun isLoading(url: String): Boolean = url in inFlight

    fun shutdown() {
        executor.shutdownNow()
    }

    private fun download(url: String): Bitmap? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { input ->
                val buffer = input.readBytes()
                if (buffer.size > MAX_BYTES) return null
                buffer
            }
            // Сначала размер, потом декодирование с уменьшением — без лишней памяти.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= Artwork.SESSION_MAX && bounds.outHeight / (sample * 2) >= Artwork.SESSION_MAX) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { Artwork.fit(it, Artwork.SESSION_MAX) }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val CACHE_SIZE = 24
        private const val RETRY_FAILED_MS = 60_000L
        private const val TIMEOUT_MS = 5_000
        private const val MAX_BYTES = 8 * 1024 * 1024

        fun webUrl(value: String?): String? =
            value?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }
}
