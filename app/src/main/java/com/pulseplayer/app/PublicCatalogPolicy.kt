package com.pulseplayer.app

import java.net.URI

/** Public catalog metadata only. No account access or playback URL extraction. */
internal object PublicCatalogPolicy {
    enum class Source(val title: String) {
        SONGS("Songs"), ALBUMS("Albums"), MOVIES("Movies"), SERIES("TV series")
    }
    fun query(value: String): String? = value.trim().takeIf { it.length in 2..100 }
    fun link(source: Source, raw: String): String? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
        val host = uri.host?.lowercase(java.util.Locale.ROOT) ?: return null
        val allowed = when (source) {
            Source.SERIES -> host == "www.tvmaze.com" || host == "tvmaze.com"
            else -> host in setOf("music.apple.com", "itunes.apple.com", "tv.apple.com", "movies.apple.com")
        }
        return raw.takeIf { allowed }
    }
}
