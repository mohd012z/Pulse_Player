package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class FloatingPlaybackPolicyTest {
    @Test fun guardRequiresSupportedActiveVideo() {
        assertTrue(FloatingPlaybackPolicy.canFloat(true, true, true))
        assertFalse(FloatingPlaybackPolicy.canFloat(false, true, true))
        assertFalse(FloatingPlaybackPolicy.canFloat(true, false, true))
        assertFalse(FloatingPlaybackPolicy.canFloat(true, true, false))
    }
    @Test fun visibleFloatingVideoDoesNotPauseOnStop() {
        assertFalse(FloatingPlaybackPolicy.pauseOnStop(false, true))
        assertFalse(FloatingPlaybackPolicy.pauseOnStop(true, false))
        assertTrue(FloatingPlaybackPolicy.pauseOnStop(false, false))
    }
    @Test fun aspectRatioIsBounded() {
        assertEquals(1920 to 1080, FloatingPlaybackPolicy.aspectRatio(1920, 1080))
        assertEquals(1080 to 1920, FloatingPlaybackPolicy.aspectRatio(1080, 1920))
        assertEquals(16 to 9, FloatingPlaybackPolicy.aspectRatio(0, 0))
        assertEquals(16 to 9, FloatingPlaybackPolicy.aspectRatio(10000, 1))
    }
    @Test fun sourceOnlyAllowsUnsignedDirectHttpsFiles() {
        assertEquals("https://example.org/movie.mp4", FloatingPlaybackPolicy.publicDirectLink("https://example.org/movie.mp4"))
        listOf("https://example.org/movie.mp4?token=x", "https://example.org/movie.mp4#x",
            "https://example.org/master.m3u8", "https://example.org/movie.mpd",
            "https://r1.googlevideo.com/movie.mp4", "https://user@example.org/movie.mp4",
            "http://example.org/movie.mp4", "content://media/video/1", "https://127.0.0.1/movie.mp4").forEach {
            assertNull(FloatingPlaybackPolicy.publicDirectLink(it))
        }
    }
}
