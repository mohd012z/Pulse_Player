package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class YouTubeDiscoveryPolicyTest {
    @Test fun blankQueryDoesNotSearch() {
        assertEquals("", YouTubeDiscoveryPolicy.compose("  ", "English", "Live", "HD"))
    }
    @Test fun queryHintsAndUnicodeArePreserved() {
        assertEquals("القرآن Bahasa Melayu Live HD",
            YouTubeDiscoveryPolicy.compose(" القرآن  ", "Bahasa Melayu", "Live", "HD"))
        assertEquals("radio Malaysia", YouTubeDiscoveryPolicy.compose("radio  Malaysia", "Any", "Any", "Any"))
    }
    @Test fun queryLengthIsBounded() {
        assertEquals(160, YouTubeDiscoveryPolicy.compose("a".repeat(180), "English", "Live", "HD").length)
    }
    @Test fun recentIsDeduplicatedAndBounded() {
        assertEquals(listOf("RADIO", "news"), YouTubeDiscoveryPolicy.recent(listOf("radio", "news", "old"), " RADIO ", 2))
        assertEquals(listOf("news"), YouTubeDiscoveryPolicy.recent(listOf("news"), " "))
        assertEquals(100, YouTubeDiscoveryPolicy.recent((1..150).map { "q$it" }, "new").size)
    }
    @Test fun onlyCanonicalVideoIdsAllowed() {
        assertTrue(YouTubeDiscoveryPolicy.validVideoId("aBcd_123-xy"))
        assertFalse(YouTubeDiscoveryPolicy.validVideoId("https://example.com"))
        assertFalse(YouTubeDiscoveryPolicy.validVideoId("abc"))
    }
}
