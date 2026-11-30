package com.laneisland.link

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Двусторонний канал кадров поверх потоков сокета. Чтение и запись — каждое в своём потоке:
 * [onFrame] вызывается из потока чтения, а [send] лишь ставит кадр в очередь и сразу возвращается.
 * Так подвисший Bluetooth (магнитола уехала, посредник прошивки застрял) не останавливает поток,
 * который отправляет. [onClosed] приходит ровно один раз: при обрыве, ошибке протокола или [close].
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
    /** Очередь на отправку; замена «что играет» — под её монитором. */
    private val queue = LinkedBlockingDeque<Frame>()
    @Volatile
    private var writer: Thread? = null

    val isOpen: Boolean get() = !closed.get()

    /** elapsedRealtime-независимые миллисекунды ([System.nanoTime]) последнего принятого кадра. */
    @Volatile
    var lastReadAt: Long = now()
        private set

    /** Сколько миллисекунд ничего не приходило: магнитола шлёт кадр не реже раза в 15 с. */
    val idleMs: Long get() = now() - lastReadAt

    fun start(name: String) {
        Thread({ readLoop() }, name).apply { isDaemon = true }.start()
        writer = Thread({ writeLoop() }, "$name-write").apply { isDaemon = true; start() }
    }

    /**
     * Поставить кадр в очередь. Состояние «что играет» устаревает — в очереди остаётся только
     * последнее. `false` — канал уже закрыт или очередь переполнена (связь стоит — закрываем).
     */
    fun send(frame: Frame): Boolean {
        if (closed.get()) return false
        val overflow = synchronized(queue) {
            if (frame is Frame.Now) queue.removeIf { it is Frame.Now }
            if (frame is Frame.Ping && queue.isNotEmpty()) return true
            queue.addLast(frame)
            queue.size > MAX_QUEUE
        }
        if (overflow) {
            close(java.io.IOException("send queue stuck"))
            return false
        }
        return true
    }

    fun close() = close(null)

    private fun close(cause: Throwable?) {
        if (!closed.compareAndSet(false, true)) return
        runCatching { resource.close() }
        queue.clear()
        writer?.interrupt()
        onClosed(cause)
    }

    private fun writeLoop() {
        try {
            while (true) {
                val frame = queue.take()
                if (closed.get()) return
                FrameCodec.write(output, frame)
            }
        } catch (_: InterruptedException) {
        } catch (e: Exception) {
            close(e)
        }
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
        /** Кадры маленькие и редкие: столько в очереди — значит, запись стоит. */
        const val MAX_QUEUE = 32

        fun now(): Long = System.nanoTime() / 1_000_000
    }

    private fun readLoop() {
        var cause: Throwable? = null
        try {
            while (!closed.get()) {
                val frame = FrameCodec.read(input)
                lastReadAt = now()
                if (frame != null) onFrame(frame)
            }
        } catch (e: Exception) {
            // Обрыв Bluetooth, закрытие сокета или мусор в канале — всё равно конец связи.
            cause = e
        } finally {
            close(cause)
        }
    }
}
