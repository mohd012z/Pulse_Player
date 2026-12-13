package com.pulseplayer.app

import java.net.URI
import java.util.Locale

/** Native player only; never inspects provider network requests or resolves hidden streams. */
internal object FloatingPlaybackPolicy {
    fun canFloat(supported: Boolean, playing: Boolean, hasMedia: Boolean) =
        supported && playing && hasMedia

    fun pauseOnStop(changingConfiguration: Boolean, inPip: Boolean) =
        !changingConfiguration && !inPip

    fun aspectRatio(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val ratio = width.toDouble() / height
        return if (ratio in 0.5..2.0) width to height else 16 to 9
    }

    // Only explicitly supplied unsigned HTTPS file links. Never expose query strings,
    // local content URIs, manifests, or provider page/stream discovery results.
    fun publicDirectLink(raw: String): String? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.userInfo != null || uri.rawQuery != null ||
            uri.rawFragment != null || uri.port !in listOf(-1, 443)) return null
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        if (!host.contains('.') || host.endsWith(".local") || host.endsWith(".localhost") ||
            host.contains(':') || host.all { it.isDigit() || it == '.' }) return null
        if (listOf("youtube.com", "youtu.be", "googlevideo.com").any { host == it || host.endsWith(".$it") }) return null
        val ext = uri.path.orEmpty().substringAfterLast('.').lowercase(Locale.ROOT)
        return raw.takeIf { ext in setOf("mp4", "webm", "mkv", "mov", "m4v") }
    }
}
