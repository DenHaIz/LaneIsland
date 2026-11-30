package com.laneisland.link

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class FramesTest {

    private fun roundTrip(frame: Frame): Frame? {
        val bytes = ByteArrayOutputStream()
        FrameCodec.write(DataOutputStream(bytes), frame)
        return FrameCodec.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
    }

    private val track = CarTrack(
        packageName = "com.skiy.lane",
        appLabel = "SkLane",
        title = "8 Дочек",
        artist = "Baby Melo",
        album = "",
        durationMs = 182_000,
        artUrl = "https://ru.lane-cdn.com/cover.jpg",
    )

    @Test
    fun nowSurvivesRoundTrip() {
        val now = Frame.Now(track, CarPlayback(3, 48_104, 1f, 17_403), CarVolume(11, 40))
        assertEquals(now, roundTrip(now))
    }

    @Test
    fun emptyNowAndMissingArtUrl() {
        val none = Frame.Now(null, CarPlayback(0, -1, 0f, 0), CarVolume(0, 40))
        assertEquals(none, roundTrip(none))
        val noUrl = Frame.Now(track.copy(artUrl = null), CarPlayback(2, 0, 0f, 0), CarVolume(5, 40))
        assertEquals(noUrl, roundTrip(noUrl))
    }

    @Test
    fun helloCommandPing() {
        assertEquals(Frame.Hello(Link.VERSION, "Teyes-BT"), roundTrip(Frame.Hello(Link.VERSION, "Teyes-BT")))
        assertEquals(Frame.Command(Frame.SEEK, 95_000), roundTrip(Frame.Command(Frame.SEEK, 95_000)))
        assertEquals(Frame.Ping, roundTrip(Frame.Ping))
        assertEquals(Frame.Open("https://sk-lane.com/share/t/42"), roundTrip(Frame.Open("https://sk-lane.com/share/t/42")))
        assertEquals(Frame.Opened("lane://share/x", false, "blocked"), roundTrip(Frame.Opened("lane://share/x", false, "blocked")))
    }

    @Test
    fun artBytesIntact() {
        val jpeg = ByteArray(40_000) { (it * 31).toByte() }
        val art = roundTrip(Frame.Art(track.key, jpeg)) as Frame.Art
        assertEquals(track.key, art.trackKey)
        assertArrayEquals(jpeg, art.jpeg)
    }

    @Test
    fun unknownTypeIsSkippedAndNextFrameReads() {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.writeInt(4)
        out.writeByte(99)
        out.write(byteArrayOf(1, 2, 3))
        FrameCodec.write(out, Frame.Ping)
        val input = DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        assertNull(FrameCodec.read(input))
        assertEquals(Frame.Ping, FrameCodec.read(input))
    }

    @Test(expected = IOException::class)
    fun hugeLengthRejected() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).writeInt(Link.MAX_FRAME + 1)
        FrameCodec.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
    }

    @Test(expected = IOException::class)
    fun oversizedFrameNotWritten() {
        FrameCodec.write(DataOutputStream(ByteArrayOutputStream()), Frame.Art("k", ByteArray(Link.MAX_FRAME)))
    }

    @Test
    fun channelDeliversFramesAndReportsCloseOnce() {
        val toB = PipedOutputStream()
        val bIn = PipedInputStream(toB, 1 shl 16)
        val received = LinkedBlockingQueue<Frame>()
        val closedCount = java.util.concurrent.atomic.AtomicInteger()
        val closed = CountDownLatch(1)
        val b = FrameChannel(bIn, ByteArrayOutputStream(), Closeable { bIn.close() }, { received += it }) { _ ->
            closedCount.incrementAndGet()
            closed.countDown()
        }
        b.start("test-reader")
        val a = DataOutputStream(toB)
        FrameCodec.write(a, Frame.Command(Frame.NEXT))
        FrameCodec.write(a, Frame.Ping)
        assertEquals(Frame.Command(Frame.NEXT), received.poll(2, TimeUnit.SECONDS))
        assertEquals(Frame.Ping, received.poll(2, TimeUnit.SECONDS))
        toB.close()
        assertTrue(closed.await(2, TimeUnit.SECONDS))
        b.close()
        assertEquals(1, closedCount.get())
        assertFalse(b.send(Frame.Ping))
    }
}
