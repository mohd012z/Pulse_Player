package com.pulseplayer.app

/** Fixed vocabulary: no URLs, account identifiers, headers, content or credentials. */
internal enum class PulseComponent {
    MUSIC_PAGE, VIDEO_PAGE, YOUTUBE_PAGE, RADIO_PAGE, LIBRARY_PAGE,
    YOUTUBE, YOUTUBE_MUSIC, SPOTIFY, JOOX, ARCHIVE, WIKIFLIX, NATIVE_AUDIO,
    NATIVE_VIDEO, STORIES, EXTERNAL_APP, DIAGNOSTICS
}
internal enum class PulseEvent {
    ACTIVE, OPENED, CLOSED, ROTATION, PAGE_LOADING, PAGE_FINISHED,
    PAGE_ERROR, TLS_REJECTED, BUFFERING, READY, PLAYING, NOT_PLAYING,
    ENDED, IDLE, PLAYBACK_ERROR, HANDOFF_REQUESTED, HANDOFF_FAILED
}
internal data class PulseActivityEntry(val component: PulseComponent, val event: PulseEvent, val atMs: Long)

/** Bounded, process-local metadata only; no network, disk, or background worker. */
internal class PulseActivityStore(private val capacity: Int = 100) {
    init { require(capacity in 1..200) }
    private val entries = java.util.ArrayDeque<PulseActivityEntry>()
    private var capturing = true

    @Synchronized fun enabled(): Boolean = capturing
    @Synchronized fun setEnabled(value: Boolean) { capturing = value }
    @Synchronized fun clear() { entries.clear() }
    @Synchronized fun snapshot(): List<PulseActivityEntry> = entries.toList()
    @Synchronized fun record(component: PulseComponent, event: PulseEvent) {
        if (!capturing) return
        val last = entries.peekLast()
        if (last?.component == component && last.event == event) return
        if (entries.size >= capacity) entries.removeFirst()
        entries.addLast(PulseActivityEntry(component, event, System.nanoTime() / 1_000_000L))
    }
}
internal object PulseActivityLog {
    val store = PulseActivityStore()
    fun record(component: PulseComponent, event: PulseEvent) = store.record(component, event)
    fun page(page: InfinityPage): PulseComponent = when (page) {
        InfinityPage.MUSIC -> PulseComponent.MUSIC_PAGE
        InfinityPage.VIDEO -> PulseComponent.VIDEO_PAGE
        InfinityPage.YOUTUBE -> PulseComponent.YOUTUBE_PAGE
        InfinityPage.RADIO -> PulseComponent.RADIO_PAGE
        InfinityPage.LIBRARY -> PulseComponent.LIBRARY_PAGE
    }
}
