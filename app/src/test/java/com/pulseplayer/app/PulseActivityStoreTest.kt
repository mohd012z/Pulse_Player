package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class PulseActivityStoreTest {
    @Test fun boundedOldestFirst() {
        val store = PulseActivityStore(2)
        store.record(PulseComponent.YOUTUBE, PulseEvent.OPENED)
        store.record(PulseComponent.YOUTUBE, PulseEvent.ROTATION)
        store.record(PulseComponent.NATIVE_AUDIO, PulseEvent.PLAYING)
        assertEquals(listOf(PulseEvent.ROTATION, PulseEvent.PLAYING), store.snapshot().map { it.event })
    }
    @Test fun duplicateEventsAreCoalesced() {
        val store = PulseActivityStore()
        repeat(1000) { store.record(PulseComponent.NATIVE_AUDIO, PulseEvent.PLAYING) }
        assertEquals(1, store.snapshot().size)
    }
    @Test fun pauseResumeAndClear() {
        val store = PulseActivityStore()
        store.setEnabled(false)
        store.record(PulseComponent.YOUTUBE, PulseEvent.OPENED)
        assertTrue(store.snapshot().isEmpty())
        store.setEnabled(true)
        store.record(PulseComponent.YOUTUBE, PulseEvent.TLS_REJECTED)
        assertEquals(PulseEvent.TLS_REJECTED, store.snapshot().single().event)
        store.clear()
        assertTrue(store.snapshot().isEmpty())
    }
    @Test fun snapshotDoesNotShareMutableStorage() {
        val store = PulseActivityStore()
        store.record(PulseComponent.NATIVE_AUDIO, PulseEvent.READY)
        val snapshot = store.snapshot()
        store.clear()
        assertEquals(1, snapshot.size)
    }
    @Test fun allPagesHaveDistinctActivityLabels() {
        assertEquals(InfinityPage.entries.size, InfinityPage.entries.map(PulseActivityLog::page).distinct().size)
    }
}
