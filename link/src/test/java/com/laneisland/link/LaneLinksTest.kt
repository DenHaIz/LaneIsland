package com.laneisland.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaneLinksTest {
    @Test
    fun extractsLinkFromShareText() {
        assertEquals(
            "https://sk-lane.com/share/track/abc123",
            LaneLinks.extract("Слушай в Lane: «Трек» — https://sk-lane.com/share/track/abc123."),
        )
        assertEquals("https://share.sk-lane.com/share/p/9", LaneLinks.extract("https://share.sk-lane.com/share/p/9"))
        assertEquals("lane://playlist-invites/xyz", LaneLinks.extract("go lane://playlist-invites/xyz"))
    }

    @Test
    fun skipsForeignLinksAndPicksLane() {
        assertEquals(
            "https://sk-lane.com/playlist-invites/k",
            LaneLinks.extract("https://example.com/share/x and https://sk-lane.com/playlist-invites/k"),
        )
    }

    @Test
    fun rejectsNonLane() {
        assertNull(LaneLinks.extract(null))
        assertNull(LaneLinks.extract("просто текст"))
        assertFalse(LaneLinks.isLaneLink("https://sk-lane.com/"))
        assertFalse(LaneLinks.isLaneLink("https://sk-lane.com/share/"))
        assertFalse(LaneLinks.isLaneLink("https://evil.com/share/x"))
        assertFalse(LaneLinks.isLaneLink("https://sk-lane.com.evil.com/share/x"))
        assertFalse(LaneLinks.isLaneLink("intent://share/x#Intent;end"))
        assertFalse(LaneLinks.isLaneLink("lane://settings/x"))
        assertTrue(LaneLinks.isLaneLink("lane://share/x"))
    }
}
