package com.laneisland.link

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Связь телефона с магнитолой по Bluetooth (RFCOMM). Магнитола — сервер: слушает канал с [SERVICE_UUID].
 * Телефон подключается, когда рядом сопряжённая магнитола, получает от неё «что играет» и шлёт команды.
 */
object Link {
    val SERVICE_UUID: UUID = UUID.fromString("6f1c0a52-8d3e-4b7a-9f21-3c5e7a0d4b19")
    const val SERVICE_NAME = "LaneIsland car link"
    /** Меняется, только если старые версии перестают понимать новые кадры. */
    const val VERSION = 1
    /** Обложка 320 px в JPEG — десятки килобайт; всё, что сильно больше, — мусор в канале. */
    const val MAX_FRAME = 256 * 1024
}

/** Трек на магнитоле. */
data class CarTrack(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** Ссылка на обложку из метаданных плеера: телефон скачает её сам, быстрее, чем по Bluetooth. */
    val artUrl: String?,
) {
    /** По нему телефон сопоставляет присланную отдельно обложку с треком. */
    val key: String get() = "$packageName|$title|$artist|$durationMs"
}

/**
 * Состояние воспроизведения. [state] — константа `PlaybackState.STATE_*`; [positionMs] — позиция
 * на момент отправки: часы у устройств разные, поэтому время обновления телефон ставит свой.
 */
data class CarPlayback(val state: Int, val positionMs: Long, val speed: Float, val actions: Long)

/** Громкость музыки на магнитоле. */
data class CarVolume(val current: Int, val max: Int)

sealed interface Frame {
    /** Первым делом с обеих сторон. */
    data class Hello(val version: Int, val deviceName: String) : Frame

    /** Магнитола → телефон: что играет. [track] = null — ничего. */
    data class Now(val track: CarTrack?, val playback: CarPlayback, val volume: CarVolume) : Frame

    /** Магнитола → телефон: обложка трека [trackKey], если ссылки на неё нет. */
    class Art(val trackKey: String, val jpeg: ByteArray) : Frame

    /** Телефон → магнитола. */
    data class Command(val code: Int, val arg: Long = 0) : Frame

    /** Проверка канала: обрыв Bluetooth иначе заметен только при следующей записи. */
    data object Ping : Frame

    /** Телефон → магнитола: открыть ссылку Lane (трек, альбом, плейлист) в Lane на магнитоле. */
    data class Open(val url: String) : Frame

    /** Магнитола → телефон: чем кончилось [Open]. [ok] = false — ссылку не открыть ([reason]). */
    data class Opened(val url: String, val ok: Boolean, val reason: String = "") : Frame

    companion object {
        const val PLAY = 1
        const val PAUSE = 2
        const val NEXT = 3
        const val PREVIOUS = 4
        const val STOP = 5
        /** [Command.arg] — позиция, мс. */
        const val SEEK = 6
        /** [Command.arg] — громкость. */
        const val VOLUME_SET = 7
        /** [Command.arg] — направление: −1, +1. */
        const val VOLUME_ADJUST = 8

        /** Название команды для журнала. */
        fun commandName(code: Int): String = when (code) {
            PLAY -> "PLAY"
            PAUSE -> "PAUSE"
            NEXT -> "NEXT"
            PREVIOUS -> "PREVIOUS"
            STOP -> "STOP"
            SEEK -> "SEEK"
            VOLUME_SET -> "VOLUME_SET"
            VOLUME_ADJUST -> "VOLUME_ADJUST"
            else -> "#$code"
        }
    }
}

/**
 * Кадр: длина (int), тип (byte), содержимое. Неизвестный тип пропускается целиком — так новая
 * магнитола и старый телефон друг друга не роняют.
 */
object FrameCodec {
    private const val HELLO: Byte = 1
    private const val NOW: Byte = 2
    private const val ART: Byte = 3
    private const val COMMAND: Byte = 4
    private const val PING: Byte = 5
    private const val OPEN: Byte = 6
    private const val OPENED: Byte = 7

    fun write(out: DataOutputStream, frame: Frame) {
        val body = ByteArrayOutputStream()
        val d = DataOutputStream(body)
        val type = when (frame) {
            is Frame.Hello -> {
                d.writeInt(frame.version)
                d.writeStr(frame.deviceName)
                HELLO
            }
            is Frame.Now -> {
                d.writeBoolean(frame.track != null)
                frame.track?.let { t ->
                    d.writeStr(t.packageName)
                    d.writeStr(t.appLabel)
                    d.writeStr(t.title)
                    d.writeStr(t.artist)
                    d.writeStr(t.album)
                    d.writeLong(t.durationMs)
                    d.writeBoolean(t.artUrl != null)
                    t.artUrl?.let { d.writeStr(it) }
                }
                d.writeInt(frame.playback.state)
                d.writeLong(frame.playback.positionMs)
                d.writeFloat(frame.playback.speed)
                d.writeLong(frame.playback.actions)
                d.writeInt(frame.volume.current)
                d.writeInt(frame.volume.max)
                NOW
            }
            is Frame.Art -> {
                d.writeStr(frame.trackKey)
                d.writeInt(frame.jpeg.size)
                d.write(frame.jpeg)
                ART
            }
            is Frame.Command -> {
                d.writeInt(frame.code)
                d.writeLong(frame.arg)
                COMMAND
            }
            Frame.Ping -> PING
            is Frame.Open -> {
                d.writeStr(frame.url)
                OPEN
            }
            is Frame.Opened -> {
                d.writeStr(frame.url)
                d.writeBoolean(frame.ok)
                d.writeStr(frame.reason)
                OPENED
            }
        }
        d.flush()
        val bytes = body.toByteArray()
        if (bytes.size + 1 > Link.MAX_FRAME) throw IOException("frame too large: ${bytes.size}")
        out.writeInt(bytes.size + 1)
        out.writeByte(type.toInt())
        out.write(bytes)
        out.flush()
    }

    /** Следующий кадр; `null` — кадр незнакомого типа (пропущен). Конец потока — [java.io.EOFException]. */
    fun read(input: DataInputStream): Frame? {
        val length = input.readInt()
        if (length < 1 || length > Link.MAX_FRAME) throw IOException("bad frame length: $length")
        val type = input.readByte()
        val bytes = ByteArray(length - 1)
        input.readFully(bytes)
        val d = DataInputStream(bytes.inputStream())
        return when (type) {
            HELLO -> Frame.Hello(d.readInt(), d.readStr())
            NOW -> {
                val track = if (d.readBoolean()) {
                    CarTrack(
                        packageName = d.readStr(),
                        appLabel = d.readStr(),
                        title = d.readStr(),
                        artist = d.readStr(),
                        album = d.readStr(),
                        durationMs = d.readLong(),
                        artUrl = if (d.readBoolean()) d.readStr() else null,
                    )
                } else {
                    null
                }
                Frame.Now(
                    track = track,
                    playback = CarPlayback(d.readInt(), d.readLong(), d.readFloat(), d.readLong()),
                    volume = CarVolume(d.readInt(), d.readInt()),
                )
            }
            ART -> {
                val key = d.readStr()
                val size = d.readInt()
                if (size < 0 || size > bytes.size) throw IOException("bad art size: $size")
                Frame.Art(key, ByteArray(size).also { d.readFully(it) })
            }
            COMMAND -> Frame.Command(d.readInt(), d.readLong())
            PING -> Frame.Ping
            OPEN -> Frame.Open(d.readStr())
            OPENED -> Frame.Opened(d.readStr(), d.readBoolean(), d.readStr())
            else -> null
        }
    }

    /** UTF-8 с длиной в int: `writeUTF` ограничен 64 КБ и кодирует нули по-своему. */
    private fun DataOutputStream.writeStr(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        writeInt(b.size)
        write(b)
    }

    private fun DataInputStream.readStr(): String {
        val n = readInt()
        if (n < 0 || n > Link.MAX_FRAME) throw IOException("bad string length: $n")
        return String(ByteArray(n).also { readFully(it) }, Charsets.UTF_8)
    }
}
