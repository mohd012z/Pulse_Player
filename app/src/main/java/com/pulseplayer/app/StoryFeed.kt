package com.pulseplayer.app

import java.net.URI
import java.net.URL
import java.io.ByteArrayOutputStream
import javax.net.ssl.HttpsURLConnection

/** A user-authorized, unsigned public M3U catalog. No provider scraping or unlocks. */
internal object StoryFeed {
    const val MAX_EPISODES = 150
    const val REFRESH_MS = 6 * 60 * 60 * 1000L
    fun validUrl(raw: String): Boolean {
        if (raw.length > 2048) return false
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        return uri.scheme == "https" && uri.userInfo == null && uri.rawQuery == null &&
            uri.rawFragment == null && uri.port in listOf(-1, 443) &&
            host.contains('.') && !host.endsWith(".local") && !host.endsWith(".localhost") &&
            !host.contains(':') && !host.all { it.isDigit() || it == '.' }
    }

    fun parse(text: String): List<AuthorizedM3u.Channel> =
        AuthorizedM3u.parse(text).channels.take(MAX_EPISODES)

    fun fetch(raw: String): String {
        require(validUrl(raw))
        val conn = URL(raw).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", "audio/x-mpegurl, application/x-mpegURL, text/plain")
            if (conn.responseCode != 200) throw java.io.IOException("Feed unavailable")
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (out.size() + n > AuthorizedM3u.MAX_BYTES) throw java.io.IOException("Feed too large")
                    out.write(buffer, 0, n)
                }
            }
            return out.toString("UTF-8").also { require(parse(it).isNotEmpty()) }
        } finally { conn.disconnect() }
    }
}
