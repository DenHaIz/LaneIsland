package com.laneisland.remote

import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.view.KeyEvent
import com.laneisland.bridge.Source
import com.laneisland.link.CarTrack
import com.laneisland.link.CarVolume
import com.laneisland.link.Frame

/**
 * РџР»РµРµСЂ РЅР° РјР°РіРЅРёС‚РѕР»Рµ РєР°Рє РёСЃС‚РѕС‡РЅРёРє РѕСЃС‚СЂРѕРІР°: РјРµС‚Р°РґР°РЅРЅС‹Рµ Рё СЃРѕСЃС‚РѕСЏРЅРёРµ вЂ” РёР· РєР°РґСЂРѕРІ РјР°РіРЅРёС‚РѕР»С‹,
 * РєРѕРјР°РЅРґС‹ Рё РіСЂРѕРјРєРѕСЃС‚СЊ вЂ” РѕР±СЂР°С‚РЅРѕ РµР№.
 */
class RemoteSource(private val link: CarLink) : Source {

    private var builtFor: Pair<CarTrack?, Any?>? = null
    private var builtMeta: MediaMetadata? = null

    override val id: Any get() = ID
    override val packageName: String get() = link.snapshot.now?.track?.packageName ?: ""

    override val label: String?
        get() {
            val s = link.snapshot
            val app = s.now?.track?.appLabel ?: return s.deviceName
            return listOfNotNull(app, s.deviceName).joinToString(" В· ")
        }

    override val metadata: MediaMetadata?
        get() {
            val s = link.snapshot
            // РўСЂРµРє Рё РѕР±Р»РѕР¶РєР°, Р±РµР· РїРѕР·РёС†РёРё Рё РіСЂРѕРјРєРѕСЃС‚Рё: РёРЅР°С‡Рµ РјРµС‚Р°РґР°РЅРЅС‹Рµ РїРµСЂРµСЃРѕР±РёСЂР°Р»РёСЃСЊ Р±С‹ РЅР° РєР°Р¶РґС‹Р№ РєР°РґСЂ.
            val key = s.now?.track to s.art
            if (builtFor != key) {
                builtFor = key
                builtMeta = build(s)
            }
            return builtMeta
        }

    override val playbackState: PlaybackState?
        get() {
            val s = link.snapshot
            val p = s.now?.playback ?: return null
            if (s.now.track == null) return null
            return PlaybackState.Builder()
                .setState(p.state, p.positionMs, p.speed, s.nowAt)
                .setActions(p.actions)
                .build()
        }

    override val volume: CarVolume? get() = link.snapshot.now?.volume?.takeIf { it.max > 0 }

    override fun press(keyCode: Int) {
        val code = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> Frame.PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE -> Frame.PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK ->
                if (playbackState?.state == PlaybackState.STATE_PLAYING) Frame.PAUSE else Frame.PLAY
            KeyEvent.KEYCODE_MEDIA_NEXT -> Frame.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Frame.PREVIOUS
            KeyEvent.KEYCODE_MEDIA_STOP -> Frame.STOP
            else -> return
        }
        link.send(Frame.Command(code))
    }

    override fun seekTo(positionMs: Long) {
        link.send(Frame.Command(Frame.SEEK, positionMs))
    }

    /** РљРЅРѕРїРєРё РіР°СЂРЅРёС‚СѓСЂС‹ С‚РµР»РµС„РѕРЅР° РІ СЂРµР¶РёРјРµ РјР°РіРЅРёС‚РѕР»С‹ С‚РѕР¶Рµ СѓРїСЂР°РІР»СЏСЋС‚ РјР°С€РёРЅРѕР№. */
    override fun mediaButton(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) press(event.keyCode)
        return true
    }

    override fun setVolume(value: Int) {
        link.send(Frame.Command(Frame.VOLUME_SET, value.toLong()))
    }

    override fun adjustVolume(direction: Int) {
        if (direction != 0) link.send(Frame.Command(Frame.VOLUME_ADJUST, direction.toLong()))
    }

    private fun build(s: CarSnapshot): MediaMetadata? {
        val t = s.now?.track ?: return null
        return MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, t.durationMs)
            .apply {
                t.artUrl?.let { putString(MediaMetadata.METADATA_KEY_ART_URI, it) }
                s.art?.takeIf { s.artKey == t.key }?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
            }
            .build()
    }

    companion object {
        private val ID = Any()
    }
}
