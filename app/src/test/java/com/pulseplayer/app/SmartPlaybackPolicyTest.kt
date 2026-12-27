package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class SmartPlaybackPolicyTest {
    @Test fun retriesBoundedAndRespectPause() {
        assertEquals(2000L, SmartPlaybackPolicy.retryDelay(0, true, true))
        assertEquals(4000L, SmartPlaybackPolicy.retryDelay(1, true, true))
        assertEquals(8000L, SmartPlaybackPolicy.retryDelay(2, true, true))
        assertNull(SmartPlaybackPolicy.retryDelay(3, true, true))
        assertNull(SmartPlaybackPolicy.retryDelay(0, true, false))
        assertNull(SmartPlaybackPolicy.retryDelay(0, false, true))
    }
    @Test fun episodeOrderAndResume() {
        assertEquals(1, SmartPlaybackPolicy.nextEpisode(0, 2))
        assertNull(SmartPlaybackPolicy.nextEpisode(1, 2))
        assertNull(SmartPlaybackPolicy.nextEpisode(-1, 2))
        assertEquals(0L, SmartPlaybackPolicy.resumePosition(123, 500, true))
        assertEquals(500L, SmartPlaybackPolicy.resumePosition(800, 500, false))
        assertEquals(123L, SmartPlaybackPolicy.resumePosition(123, -1, false))
    }
    @Test fun verticalSwipeNotHorizontal() {
        assertEquals(1, SmartPlaybackPolicy.swipeStep(10f, -100f, 90f))
        assertEquals(-1, SmartPlaybackPolicy.swipeStep(10f, 100f, 90f))
        assertEquals(0, SmartPlaybackPolicy.swipeStep(150f, 100f, 90f))
        assertEquals(0, SmartPlaybackPolicy.swipeStep(0f, 10f, 90f))
    }
    @Test fun authorizedFeedOnly() {
        assertTrue(StoryFeed.validUrl("https://example.org/episodes.m3u"))
        assertFalse(StoryFeed.validUrl("http://example.org/episodes.m3u"))
        assertFalse(StoryFeed.validUrl("https://example.org/episodes.m3u?token=secret"))
        assertFalse(StoryFeed.validUrl("https://127.0.0.1/list.m3u"))
        val feed = "#EXTM3U\n#EXTINF:-1,Episode 1\nhttps://example.org/episode.mp4\n#EXTINF:-1,Page\nhttps://example.org/paywall\n"
        assertEquals(1, StoryFeed.parse(feed).size)
        assertEquals("Episode 1", StoryFeed.parse(feed).first().title)
    }
}
