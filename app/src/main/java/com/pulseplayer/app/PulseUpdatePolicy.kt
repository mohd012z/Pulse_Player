package com.pulseplayer.app

internal object PulseUpdatePolicy {
    const val PREFIX = "pulse-preview-"
    const val ASSET = "PulsePlayer.apk"
    const val REPO = "mohd012z/Pulse_Player"
    const val CHECK_INTERVAL_MS = 86_400_000L
    fun version(tag: String): Long? {
        if (!tag.startsWith(PREFIX)) return null
        val suffix = tag.removePrefix(PREFIX)
        if (suffix.isEmpty() || suffix.length > 10 || suffix.any { it !in '0'..'9' }) return null
        val code = suffix.toLongOrNull() ?: return null
        return code.takeIf { it in 100001L..2100000000L && suffix == it.toString() }
    }
    fun newer(tags: List<String>, installed: Long): String? =
        tags.filter { (version(it) ?: 0L) > installed }.maxByOrNull { version(it) ?: 0L }
    fun page(tag: String): String? = version(tag)?.let { "https://github.com/$REPO/releases/tag/$tag" }
    fun due(now: Long, previous: Long): Boolean = previous <= 0L || now < previous || now - previous >= CHECK_INTERVAL_MS
}
