package com.laneisland.bridge

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent

/**
 * Наша собственная MediaSession — её OriginOS и рисует нативным плеером в острове.
 * Всё содержимое берётся у сессии источника, все команды уходят обратно в источник.
 * Работает целиком на потоке моста ([handler]).
 */
class MirrorSession(context: Context, handler: Handler) {

    private val session = MediaSession(context, TAG).apply {
        // Метка «это зеркало»: другой экземпляр моста (другая сборка) не должен зеркалить нас.
        setExtras(Bundle().apply { putBoolean(EXTRA_MIRROR, true) })
    }

    private val buttonReceiver = PendingIntent.getBroadcast(
        context,
        0,
        Intent(Intent.ACTION_MEDIA_BUTTON).setClass(context, MediaButtonReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )
    private var buttonReceiverSet = false

    /** Сессия плеера-источника, команды уходят в неё. */
    @Volatile
    var source: MediaController? = null

    private var lastTrack: TrackKey? = null
    private var lastState: PlaybackState? = null

    /** Уменьшенная обложка текущего трека для экрана приложения. */
    var uiArt: Bitmap? = null
        private set

    init {
        session.setCallback(Forwarder(), handler)
        // Тап по плееру — в невидимый трамплин, который сразу открывает источник.
        session.setSessionActivity(
            PendingIntent.getActivity(
                context,
                1,
                Intent(context, IslandTapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    /**
     * Копирует метаданные источника. Ничего не отправляет, если трек не изменился.
     * [fallbackArt] — значок приложения, когда у трека нет обложки вовсе.
     * Возвращает `true`, если метаданные обновились.
     */
    fun syncMetadata(meta: MediaMetadata?, fallbackArt: () -> Bitmap?): Boolean {
        val rawArt = meta?.let { m -> ART_KEYS.firstNotNullOfOrNull { m.getBitmap(it) } }
        val art = rawArt?.let(Artwork::software)
        val key = TrackKey(
            texts = TEXT_KEYS.map { meta?.getText(it)?.toString() },
            longs = LONG_KEYS.map { if (meta?.containsKey(it) == true) meta.getLong(it) else null },
            ratings = RATING_KEYS.map { meta?.getRating(it)?.toString() },
            art = art?.let(Artwork::fingerprint),
        )
        if (key == lastTrack) return false
        lastTrack = key

        val builder = MediaMetadata.Builder()
        if (meta != null) {
            TEXT_KEYS.forEach { k -> meta.getText(k)?.let { builder.putText(k, it) } }
            LONG_KEYS.forEach { k -> if (meta.containsKey(k)) builder.putLong(k, meta.getLong(k)) }
            RATING_KEYS.forEach { k -> meta.getRating(k)?.let { builder.putRating(k, it) } }
        }
        // URI обложек не передаём: доступа к чужому content:// у нас нет, а http система не грузит.
        // Без битмапа показываем значок плеера — пустой квадрат в острове хуже.
        val cover = (art ?: fallbackArt()?.let(Artwork::software))?.let { Artwork.fit(it, Artwork.SESSION_MAX) }
        if (cover != null) {
            // Генерический контроллер OriginPlayer ищет обложку по очереди в этих ключах — кладём во все.
            ART_KEYS.forEach { builder.putBitmap(it, cover) }
        }
        uiArt = cover?.let { Artwork.fit(it, Artwork.UI_MAX) }
        session.setMetadata(builder.build())
        return true
    }

    /**
     * Копирует состояние воспроизведения: позицию, скорость, действия. Свои кнопки источника
     * (лайк, повтор) не переносим: их значки лежат в чужом APK, и система не смогла бы их нарисовать.
     */
    fun syncState(src: PlaybackState?) {
        val next = if (src != null) {
            PlaybackState.Builder()
                .setState(src.state, src.position, src.playbackSpeed, src.lastPositionUpdateTime)
                .setBufferedPosition(src.bufferedPosition)
                .setActions(src.actions or BASE_ACTIONS)
                .setActiveQueueItemId(src.activeQueueItemId)
                .setErrorMessage(src.errorMessage)
                .build()
        } else {
            // Источник ещё не сообщил состояние — показываем паузу, а не «играет»: так ничего не залипнет.
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                .setActions(BASE_ACTIONS)
                .build()
        }
        if (sameState(lastState, next)) return
        lastState = next
        session.setPlaybackState(next)
    }

    fun activate() {
        // У всех настоящих плееров есть media button receiver; без него OriginPlayer сессию не подхватывает.
        // Именно PendingIntent-вариант: с ним OriginPlayer проверен в деле.
        if (!buttonReceiverSet) {
            @Suppress("DEPRECATION")
            session.setMediaButtonReceiver(buttonReceiver)
            buttonReceiverSet = true
        }
        if (!session.isActive) session.isActive = true
    }

    /**
     * Явный STOPPED перед деактивацией: без него капсула в острове остаётся «играющей»,
     * хотя сессии уже нет.
     */
    fun stop() {
        source = null
        if (lastTrack == null && lastState == null && !session.isActive) return
        session.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_STOPPED, 0, 0f).build())
        session.setMetadata(null)
        // Пока зеркала нет, кнопки гарнитуры должны снова идти в сам плеер, а не к нам.
        @Suppress("DEPRECATION")
        session.setMediaButtonReceiver(null)
        buttonReceiverSet = false
        session.isActive = false
        lastTrack = null
        lastState = null
        uiArt = null
    }

    fun release() {
        stop()
        session.release()
    }

    /** Все команды из острова, экрана блокировки и гарнитуры — в источник. */
    private inner class Forwarder : MediaSession.Callback() {
        private val controls get() = source?.transportControls

        override fun onPlay() { controls?.play() }
        override fun onPause() { controls?.pause() }
        override fun onStop() { controls?.stop() }
        override fun onSkipToNext() { controls?.skipToNext() }
        override fun onSkipToPrevious() { controls?.skipToPrevious() }
        override fun onSeekTo(pos: Long) { controls?.seekTo(pos) }
        override fun onFastForward() { controls?.fastForward() }
        override fun onRewind() { controls?.rewind() }
        override fun onSetRating(rating: Rating) { controls?.setRating(rating) }
        override fun onSetPlaybackSpeed(speed: Float) { controls?.setPlaybackSpeed(speed) }
        override fun onSkipToQueueItem(id: Long) { controls?.skipToQueueItem(id) }
        override fun onCustomAction(action: String, extras: Bundle?) { controls?.sendCustomAction(action, extras) }

        /** Кнопки гарнитуры отдаём источнику как есть — он сам знает, что делать с двойным нажатием и т.п. */
        override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
            val event = mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            val src = source ?: return super.onMediaButtonEvent(mediaButtonIntent)
            return if (event != null) src.dispatchMediaButtonEvent(event) else super.onMediaButtonEvent(mediaButtonIntent)
        }
    }

    private data class TrackKey(
        val texts: List<String?>,
        val longs: List<Long?>,
        val ratings: List<String?>,
        val art: Long?,
    )

    companion object {
        const val TAG = "LaneIsland"
        const val EXTRA_MIRROR = "com.laneisland.MIRROR"

        /** Кнопки, которые остров показывает всегда; если источник их не умеет, команда просто ничего не сделает. */
        private const val BASE_ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP

        private val ART_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        )
        private val TEXT_KEYS = listOf(
            MediaMetadata.METADATA_KEY_TITLE,
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_AUTHOR,
            MediaMetadata.METADATA_KEY_WRITER,
            MediaMetadata.METADATA_KEY_COMPOSER,
            MediaMetadata.METADATA_KEY_COMPILATION,
            MediaMetadata.METADATA_KEY_DATE,
            MediaMetadata.METADATA_KEY_GENRE,
            MediaMetadata.METADATA_KEY_DISPLAY_TITLE,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
            MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION,
            MediaMetadata.METADATA_KEY_MEDIA_ID,
            MediaMetadata.METADATA_KEY_MEDIA_URI,
        )
        private val LONG_KEYS = listOf(
            MediaMetadata.METADATA_KEY_DURATION,
            MediaMetadata.METADATA_KEY_YEAR,
            MediaMetadata.METADATA_KEY_TRACK_NUMBER,
            MediaMetadata.METADATA_KEY_NUM_TRACKS,
            MediaMetadata.METADATA_KEY_DISC_NUMBER,
            MediaMetadata.METADATA_KEY_BT_FOLDER_TYPE,
        )
        private val RATING_KEYS = listOf(MediaMetadata.METADATA_KEY_USER_RATING, MediaMetadata.METADATA_KEY_RATING)

        private fun sameState(a: PlaybackState?, b: PlaybackState): Boolean =
            a != null &&
                a.state == b.state &&
                a.position == b.position &&
                a.lastPositionUpdateTime == b.lastPositionUpdateTime &&
                a.playbackSpeed == b.playbackSpeed &&
                a.actions == b.actions &&
                a.bufferedPosition == b.bufferedPosition &&
                a.activeQueueItemId == b.activeQueueItemId
    }
}
