package com.laneisland.link

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Двусторонний канал кадров поверх потоков сокета. Чтение — в своём потоке, [onFrame] вызывается
 * из него; запись — из любого потока. [onClosed] приходит ровно один раз: при обрыве, ошибке
 * протокола или [close].
 */
class FrameChannel(
    input: InputStream,
    output: OutputStream,
    private val resource: Closeable,
    private val onFrame: (Frame) -> Unit,
    /** Причина: ошибка чтения или записи; `null` — закрыли сами или поток просто кончился. */
    private val onClosed: (Throwable?) -> Unit,
) {
    private val input = DataInputStream(BufferedInputStream(input))
    private val output = DataOutputStream(BufferedOutputStream(Chunked(output), CHUNK))
    private val closed = AtomicBoolean(false)
    private val writeLock = Any()

    val isOpen: Boolean get() = !closed.get()

    fun start(name: String) {
        Thread({ readLoop() }, name).apply { isDaemon = true }.start()
    }

    /** `false` — канал уже закрыт или запись оборвалась (тогда он закрывается). */
    fun send(frame: Frame): Boolean {
        if (closed.get()) return false
        return try {
            synchronized(writeLock) { FrameCodec.write(output, frame) }
            true
        } catch (e: Exception) {
            close(e)
            false
        }
    }

    fun close() = close(null)

    private fun close(cause: Throwable?) {
        if (!closed.compareAndSet(false, true)) return
        runCatching { resource.close() }
        onClosed(cause)
    }

    /**
     * Пишет в сокет порциями не больше [CHUNK]: на магнитолах Teyes RFCOMM идёт через посредника
     * прошивки (gocsdk), и большие записи (обложка в десятки КБ) рвут соединение.
     */
    private class Chunked(private val out: OutputStream) : OutputStream() {
        override fun write(b: Int) = out.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) {
            var pos = off
            val end = off + len
            while (pos < end) {
                val n = minOf(CHUNK, end - pos)
                out.write(b, pos, n)
                out.flush()
                pos += n
            }
        }
        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    private companion object {
        const val CHUNK = 512
    }

    private fun readLoop() {
        var cause: Throwable? = null
        try {
            while (!closed.get()) {
                val frame = FrameCodec.read(input) ?: continue
                onFrame(frame)
            }
        } catch (e: Exception) {
            // Обрыв Bluetooth, закрытие сокета или мусор в канале — всё равно конец связи.
            cause = e
        } finally {
            close(cause)
        }
    }
}
