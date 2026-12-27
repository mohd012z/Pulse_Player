package com.pulseplayer.app

import java.util.Locale

/** Local search hints: not YouTube's server-side filters. */
internal object YouTubeDiscoveryPolicy {
    const val QUERY_LIMIT = 160
    const val HISTORY_LIMIT = 100
    const val FAVORITE_LIMIT = 50
    val languages = listOf("Any", "Bahasa Melayu", "English", "Indonesia", "Mandarin", "Korean", "Arabic", "Tamil", "Japanese", "Hindi")
    val content = listOf("Any", "Official channel", "Full episode", "Shorts", "Playlist", "Live", "Highlights", "Tutorial", "Documentary", "Podcast")
    val captions = listOf("Any", "Subtitles", "Malay subtitles", "English subtitles")
    val quality = listOf("Any", "HD", "4K", "SD")
    val recency = listOf("Any", "Today", "This week", "This month", "This year", "Latest", "Popular")
    val duration = listOf("Any", "Short video", "Long video", "Full length")
    fun clean(value: String): String {
        val text = value.trim().replace(Regex("\\s+"), " ").take(QUERY_LIMIT).trimEnd()
        return if (text.lastOrNull()?.let { Character.isHighSurrogate(it) } == true) text.dropLast(1) else text
    }
    fun compose(base: String, vararg hints: String): String {
        val query = clean(base)
        if (query.isEmpty()) return ""
        val parts = listOf(query) + hints.toList()
            .filter { it != "Any" && it.isNotBlank() }
        return clean(parts.joinToString(" "))
    }
    fun validVideoId(value: String): Boolean = value.matches(Regex("[A-Za-z0-9_-]{11}"))
    fun recent(items: List<String>, value: String, limit: Int = HISTORY_LIMIT): List<String> {
        val item = clean(value)
        if (item.isEmpty()) return items.take(limit)
        val key = item.lowercase(Locale.ROOT)
        return (listOf(item) + items.filter { clean(it).lowercase(Locale.ROOT) != key }).take(limit)
    }
}
