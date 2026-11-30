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
    private val onClosed: () -> Unit,
) {
    private val input = DataInputStream(BufferedInputStream(input))
    private val output = DataOutputStream(BufferedOutputStream(output))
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
        } catch (_: Exception) {
            close()
            false
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { resource.close() }
        onClosed()
    }

    private fun readLoop() {
        try {
            while (!closed.get()) {
                val frame = FrameCodec.read(input) ?: continue
                onFrame(frame)
            }
        } catch (_: Exception) {
            // Обрыв Bluetooth, закрытие сокета или мусор в канале — всё равно конец связи.
        } finally {
            close()
        }
    }
}
