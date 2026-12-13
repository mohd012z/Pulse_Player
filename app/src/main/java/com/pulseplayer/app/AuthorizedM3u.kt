package com.pulseplayer.app

import java.net.URI
import java.util.Locale

/** User-selected local playlist only. No discovery, credential handling or stream extraction. */
internal object AuthorizedM3u {
    const val MAX_BYTES = 1024 * 1024
    const val MAX_CHANNELS = 500
    enum class Format { HLS, DASH, FILE }
    data class Channel(val title: String, val group: String, val url: String, val format: Format)
    data class Result(val channels: List<Channel>, val skipped: Int)
    fun parse(input: String): Result {
        require(input.toByteArray(Charsets.UTF_8).size <= MAX_BYTES)
        val lines = input.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.firstOrNull()?.let { it == "#EXTM3U" || it.startsWith("#EXTM3U ") } == true)
        require(lines.none { it.startsWith("#EXT-X-", true) })
        val channels = linkedMapOf<String, Channel>()
        var title = ""; var group = ""; var skipped = 0
        var unsupportedOptions = false
        val groupPattern = Regex("group-title=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        for (line in lines.drop(1)) {
            if (line.startsWith("#EXTINF:", true)) {
                title = line.substringAfterLast(',').trim().take(160)
                group = groupPattern.find(line)?.groupValues?.get(1)?.take(80).orEmpty()
                unsupportedOptions = false
            } else if (line.startsWith("#EXTVLCOPT", true) || line.startsWith("#KODIPROP", true)) {
                unsupportedOptions = true
            } else if (!line.startsWith('#')) {
                val item = if (unsupportedOptions) null else classify(line)
                if (item == null || channels.size >= MAX_CHANNELS) skipped++
                else if (!channels.containsKey(line)) channels[line] = Channel(title.ifBlank { "Channel ${channels.size + 1}" }, group, line, item)
                title = ""; group = ""; unsupportedOptions = false
            }
        }
        return Result(channels.values.toList(), skipped)
    }
    private fun classify(raw: String): Format? {
        if (raw.length > 2048) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null || uri.port !in listOf(-1,443)) return null
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        if (!host.contains('.') || host.endsWith(".local") || host.endsWith(".localhost") || host.contains(':') || host.all { it.isDigit() || it == '.' }) return null
        return when (uri.path.orEmpty().substringAfterLast('.').lowercase(Locale.ROOT)) {
            "m3u8" -> Format.HLS
            "mpd" -> Format.DASH
            "mp4", "webm", "mkv", "mov", "m4v" -> Format.FILE
            else -> null
        }
    }
}
