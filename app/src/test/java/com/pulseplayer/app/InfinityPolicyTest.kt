package com.pulseplayer.app

import org.junit.Assert.assertEquals
import org.junit.Test

class InfinityPolicyTest {
    @Test fun allPagesWrapBothWays() {
        val pages = InfinityPage.entries
        pages.forEachIndexed { i, page ->
            assertEquals(pages[(i+1)%pages.size], page.advance(1))
            assertEquals(pages[(i+pages.size-1)%pages.size], page.advance(-1))
            assertEquals(page, page.advance(0))
        }
        assertEquals(InfinityPage.MUSIC, InfinityPage.LIBRARY.advance(1))
    }
    @Test fun onlyHorizontalIntentNavigates() {
        assertEquals(1, InfinityGesture.step(-90f, 10f, 56f))
        assertEquals(-1, InfinityGesture.step(90f, 10f, 56f))
        assertEquals(0, InfinityGesture.step(90f, 90f, 56f))
        assertEquals(0, InfinityGesture.step(25f, 0f, 56f))
        assertEquals(0, InfinityGesture.step(Float.NaN, 0f, 56f))
        assertEquals(-300f, InfinityGesture.offset(-500f, 300f))
    }
    @Test fun transportUsesIntent() {
        assertEquals(TransportPolicy.Action.PAUSE, TransportPolicy.action(true,true,false,false))
        assertEquals(TransportPolicy.Action.PLAY, TransportPolicy.action(true,false,false,false))
        assertEquals(TransportPolicy.Action.PREPARE, TransportPolicy.action(true,false,true,false))
        assertEquals(TransportPolicy.Action.REPLAY, TransportPolicy.action(true,true,false,true))
        assertEquals(TransportPolicy.Action.NONE, TransportPolicy.action(false,false,true,false))
    }
}
