package com.pulseplayer.app

/** Keep television and ordinary portrait unchanged; reserve compact handset height for content. */
internal object AdaptiveUiPolicy {
    fun compact(widthDp: Int, heightDp: Int, television: Boolean): Boolean =
        !television && widthDp >= 600 && heightDp in 1..479
    fun columns(widthDp: Int, compact: Boolean): Int =
        if (compact && widthDp >= 800) 4 else if (compact) 3 else 2
    fun railWidth(widthDp: Int): Int = (widthDp * 32 / 100).coerceIn(192, 264)
}
