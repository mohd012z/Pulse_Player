package com.pulseplayer.app

internal enum class InfinityPage(val title: String) {
    MUSIC("Music"), VIDEO("Video"), YOUTUBE("YouTube"), RADIO("Radio"), LIBRARY("Library");
    fun advance(step: Int): InfinityPage = entries[Math.floorMod(ordinal + step % entries.size, entries.size)]
}
internal object InfinityGesture {
    fun step(dx: Float, dy: Float, threshold: Float): Int {
        if (!dx.isFinite() || !dy.isFinite() || !threshold.isFinite() || threshold <= 0f) return 0
        if (kotlin.math.abs(dx) < threshold || kotlin.math.abs(dx) < kotlin.math.abs(dy) * 1.5f) return 0
        return if (dx < 0f) 1 else -1
    }
    fun offset(dx: Float, width: Float): Float =
        if (dx.isFinite() && width.isFinite() && width > 0f) dx.coerceIn(-width, width) else 0f
}
internal object TransportPolicy {
    enum class Action { NONE, PAUSE, PREPARE, REPLAY, PLAY }
    fun action(hasMedia: Boolean, wantsPlay: Boolean, idle: Boolean, ended: Boolean): Action = when {
        !hasMedia -> Action.NONE
        ended -> Action.REPLAY
        idle -> Action.PREPARE
        wantsPlay -> Action.PAUSE
        else -> Action.PLAY
    }
}
