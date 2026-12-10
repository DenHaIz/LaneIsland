package com.laneisland.bridge

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.AudioAttributes
import android.media.Rating
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.laneisland.LaneApp
import com.laneisland.link.CarVolume

/**
 * Наша собственная MediaSession — её OriginOS и рисует нативным плеером в острове.
 * Всё содержимое берётся у сессии источника, все команды уходят обратно в источник.
 * Работает целиком на потоке моста ([handler]).
 */
class MirrorSession(context: Context, private val handler: Handler) {

    private val session = MediaSession(context, TAG).apply {
        // Метка «это зеркало»: другой экземпляр моста (другая сборка) не должен зеркалить нас.
        setExtras(Bundle().apply { putBoolean(EXTRA_MIRROR, true) })
        // Флаги для системы давно ничего не значат, но Origin Player на них смотрит: у всех
        // настоящих плееров они стоят (flags=3 в dumpsys), а сессию без них он игнорирует.
        @Suppress("DEPRECATION")
        setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
    }

    private val buttonReceiver = ComponentName(context, MediaButtonReceiver::class.java)
    private var buttonReceiverSet = false

    /** Пользователь нажал что-то в острове (для таймера сворачивания). */
    var onCommand: (() -> Unit)? = null

    /** Плеер-источник, команды уходят в него. */
    @Volatile
    var source: Source? = null

    private var volumeProvider: VolumeProvider? = null
    /** Когда громкость последний раз меняли с телефона: эхо от магнитолы в это время не слушаем. */
    private var volumeTouchedAt = 0L
    private var lastTrack: TrackKey? = null
    private var titleBump = false
    /** Насколько надёжна обложка в острове: 0 — значок плеера … 3 — скачанная по ссылке. */
    private var artRank = 0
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

    /** Показывает ли остров сейчас этот трек (по названию и исполнителю). */
    fun shows(meta: MediaMetadata?): Boolean =
        lastTrack?.texts?.take(2) == TEXT_KEYS.take(2).map { meta?.getText(it)?.toString() }

    /**
     * Копирует метаданные источника. Ничего не отправляет, если трек не изменился.
     * [webArt] — обложка, скачанная по ссылке из метаданных: она точнее всего, плеер иногда
     * кладёт в сессию свой логотип вместо картинки;
     * [extraArt] — обложка из другого места (карточка плеера в уведомлении), если в сессии её нет;
     * [fallbackArt] — значок приложения, когда обложки нет нигде.
     */
    fun syncMetadata(meta: MediaMetadata?, webArt: Bitmap?, extraArt: () -> Bitmap?, fallbackArt: () -> Bitmap?): MetaChange {
        val sessionArt = meta?.let { m -> ART_KEYS.firstNotNullOfOrNull { m.getBitmap(it) } }
        val extra = if (webArt == null && sessionArt == null) extraArt() else null
        val rawArt = webArt ?: sessionArt ?: extra
        val rank = when {
            webArt != null -> 3
            sessionArt != null -> 2
            extra != null -> 1
            else -> 0
        }
        val art = rawArt?.let(Artwork::software)
        val key = TrackKey(
            texts = TEXT_KEYS.map { meta?.getText(it)?.toString() },
            longs = LONG_KEYS.map { if (meta?.containsKey(it) == true) meta.getLong(it) else null },
            ratings = RATING_KEYS.map { meta?.getRating(it)?.toString() },
            art = art?.let(Artwork::fingerprint),
        )
        if (key == lastTrack) return MetaChange.None
        val sameTrack = lastTrack?.let { it.texts == key.texts && it.longs == key.longs } == true
        val previousRank = artRank
        artRank = rank
        lastTrack = key
        // Плеер часто присылает настоящую обложку на пару секунд позже названия. Origin Player
        // обновление картинки без смены названия не перерисовывает — поэтому для него название
        // чуть-чуть меняется: невидимый символ в конце то появляется, то исчезает.
        titleBump = if (sameTrack) !titleBump else false
        Log.i(
            LaneApp.TAG,
            "track: keys=${meta?.keySet()} rank=$rank sessionArt=${sessionArt?.let { "${it.width}x${it.height}" }} " +
                "artUri=${meta?.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)}",
        )

        val builder = MediaMetadata.Builder()
        if (meta != null) {
            TEXT_KEYS.forEach { k -> meta.getText(k)?.let { builder.putText(k, it) } }
            if (titleBump) meta.getText(MediaMetadata.METADATA_KEY_TITLE)?.let { builder.putText(MediaMetadata.METADATA_KEY_TITLE, "$it​") }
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
        return when {
            !sameTrack -> MetaChange.Track
            rank > previousRank -> MetaChange.RealArt
            else -> MetaChange.Art
        }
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

    /**
     * Громкость удалённого источника: кнопки громкости телефона и ползунки системы управляют
     * магнитолой, как у Spotify Connect. `null` — обычная громкость телефона.
     */
    fun syncVolume(volume: CarVolume?) {
        if (volume == null) {
            if (volumeProvider != null) {
                volumeProvider = null
                session.setPlaybackToLocal(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            }
            return
        }
        val current = volumeProvider
        if (current == null || current.maxVolume != volume.max) {
            val provider = object : VolumeProvider(VOLUME_CONTROL_ABSOLUTE, volume.max, volume.current) {
                override fun onSetVolumeTo(value: Int) {
                    val v = value.coerceIn(0, maxVolume)
                    volumeTouchedAt = SystemClock.elapsedRealtime()
                    currentVolume = v
                    source?.setVolume(v)
                }

                override fun onAdjustVolume(direction: Int) {
                    // Только шаг вверх и вниз: «без звука» и прочие режимы магнитоле не передаём.
                    if (direction != 1 && direction != -1) return
                    volumeTouchedAt = SystemClock.elapsedRealtime()
                    currentVolume = (currentVolume + direction).coerceIn(0, maxVolume)
                    source?.adjustVolume(direction)
                }
            }
            volumeProvider = provider
            session.setPlaybackToRemote(provider)
        } else if (SystemClock.elapsedRealtime() - volumeTouchedAt > VOLUME_ECHO_MS && current.currentVolume != volume.current) {
            current.currentVolume = volume.current
        }
    }

    fun activate() {
        // У всех настоящих плееров есть media button receiver; без него OriginPlayer сессию не подхватывает.
        // Как у них — компонентом, а не PendingIntent.
        if (!buttonReceiverSet) {
            session.setMediaButtonBroadcastReceiver(buttonReceiver)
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
        session.setMediaButtonBroadcastReceiver(null)
        buttonReceiverSet = false
        session.isActive = false
        lastTrack = null
        lastState = null
        // uiArt оставляем: экран приложения показывает обложку и пока остров спрятан.
    }

    fun release() {
        stop()
        session.release()
    }

    /**
     * Убрать сессию, которую уже заменила новая. Без STOPPED и без деактивации: для Origin Player
     * такие шаги означают «плеер закрыт», и остров успел бы исчезнуть до перехода на новую сессию.
     */
    fun discard() {
        source = null
        session.release()
    }

    /**
     * Все команды из острова, экрана блокировки и гарнитуры — в источник. Основные кнопки уходят
     * нажатием медиа-клавиши: плееры на media3 (SkLane в их числе) команды transportControls от
     * посторонних приложений молча игнорируют, а медиа-клавиши обрабатывают всегда.
     */
    private inner class Forwarder : MediaSession.Callback() {
        private val controls get() = source?.transportControls

        /** Кто прислал текущую команду: остров, шторка, Android Auto, система (`android`). */
        private fun caller(): String? = runCatching { session.currentControllerInfo.packageName }.getOrNull()

        private fun press(keyCode: Int) {
            onCommand?.invoke()
            source?.press(keyCode, CommandOrigin.Session(caller(), key = false))
        }

        override fun onPlay() = press(KeyEvent.KEYCODE_MEDIA_PLAY)
        override fun onPause() = press(KeyEvent.KEYCODE_MEDIA_PAUSE)
        override fun onStop() = press(KeyEvent.KEYCODE_MEDIA_STOP)
        override fun onSkipToNext() = press(KeyEvent.KEYCODE_MEDIA_NEXT)
        override fun onSkipToPrevious() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        override fun onFastForward() = press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
        override fun onRewind() = press(KeyEvent.KEYCODE_MEDIA_REWIND)
        override fun onSeekTo(pos: Long) {
            onCommand?.invoke()
            source?.seekTo(pos)
        }
        override fun onSetRating(rating: Rating) { controls?.setRating(rating) }
        override fun onSetPlaybackSpeed(speed: Float) { controls?.setPlaybackSpeed(speed) }
        override fun onSkipToQueueItem(id: Long) { controls?.skipToQueueItem(id) }
        override fun onCustomAction(action: String, extras: Bundle?) { controls?.sendCustomAction(action, extras) }

        /** Кнопки гарнитуры отдаём источнику как есть — он сам знает, что делать с двойным нажатием и т.п. */
        override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
            val event = mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            val src = source ?: return super.onMediaButtonEvent(mediaButtonIntent)
            return if (event != null) src.mediaButton(event, CommandOrigin.Session(caller(), key = true)) else super.onMediaButtonEvent(mediaButtonIntent)
        }
    }

    /** [RealArt] — вместо заглушки пришла настоящая обложка того же трека. */
    enum class MetaChange { None, Art, RealArt, Track }

    private data class TrackKey(
        val texts: List<String?>,
        val longs: List<Long?>,
        val ratings: List<String?>,
        val art: Long?,
    )

    companion object {
        const val TAG = "LaneIsland"
        const val EXTRA_MIRROR = "com.laneisland.MIRROR"
        private const val VOLUME_ECHO_MS = 800L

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
