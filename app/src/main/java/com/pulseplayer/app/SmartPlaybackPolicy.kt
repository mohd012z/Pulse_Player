package com.pulseplayer.app

/** Pure limits for recovery and episode navigation. */
internal object SmartPlaybackPolicy {
    const val MAX_RECOVERY_ATTEMPTS = 3
    fun retryDelay(attempt: Int, networkError: Boolean, wantsPlayback: Boolean): Long? =
        if (networkError && wantsPlayback && attempt in 0 until MAX_RECOVERY_ATTEMPTS)
            2_000L shl attempt else null

    fun nextEpisode(index: Int, count: Int): Int? =
        (index + 1).takeIf { index >= 0 && it in 0 until count }

    fun swipeStep(dx: Float, dy: Float, distance: Float): Int =
        if (kotlin.math.abs(dy) >= distance && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.5f)
            if (dy < 0) 1 else -1 else 0

    fun resumePosition(position: Long, duration: Long, ended: Boolean): Long =
        if (ended) 0L else position.coerceAtLeast(0L).let {
            if (duration > 0L) it.coerceAtMost(duration) else it
        }
}
