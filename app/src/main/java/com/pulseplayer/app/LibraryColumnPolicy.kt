package com.pulseplayer.app

internal object LibraryColumnPolicy {
    enum class Mode(val title: String) {
        AUTO("Auto · dual list on wide landscape"), SINGLE("Single list"), DUAL("Dual list")
    }
    fun mode(saved: String?): Mode = Mode.entries.firstOrNull { it.name == saved } ?: Mode.AUTO

    /** Measured content width, not physical screen width. Keep at least 140dp per column. */
    fun columns(mode: Mode, contentWidthDp: Int, compact: Boolean, music: Boolean): Int {
        if (!music || contentWidthDp < 284) return 1
        return when (mode) {
            Mode.SINGLE -> 1
            Mode.DUAL -> 2
            Mode.AUTO -> if (compact && contentWidthDp >= 360) 2 else 1
        }
    }
}
