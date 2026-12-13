package com.pulseplayer.app
import org.junit.Assert.*
import org.junit.Test
class AdaptiveUiPolicyTest {
    @Test fun compactHeightUsesRailOnlyOnWideHandset() {
        assertTrue(AdaptiveUiPolicy.compact(850, 390, false))
        assertTrue(AdaptiveUiPolicy.compact(600, 479, false))
        assertFalse(AdaptiveUiPolicy.compact(390, 850, false))
        assertFalse(AdaptiveUiPolicy.compact(850, 480, false))
        assertFalse(AdaptiveUiPolicy.compact(850, 390, true))
    }
    @Test fun gridsAndRailAreBounded() {
        assertEquals(4, AdaptiveUiPolicy.columns(850, true))
        assertEquals(3, AdaptiveUiPolicy.columns(600, true))
        assertEquals(2, AdaptiveUiPolicy.columns(390, false))
        assertTrue(AdaptiveUiPolicy.railWidth(850) in 192..264)
    }
}
