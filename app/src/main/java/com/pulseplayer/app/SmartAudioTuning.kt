package com.pulseplayer.app

/** Original conservative EQ curves. No loudness gain, spatial decoder or PCM limiter claimed. */
internal object SmartAudioTuning {
    enum class Content { MUSIC, RADIO, DIALOGUE }
    fun gainDb(hz: Double, content: Content): Double {
        require(hz.isFinite() && hz >= 0.0)
        return when (content) {
            Content.MUSIC -> when {
                hz < 55 -> -1.0
                hz < 160 -> 0.0
                hz < 700 -> -2.0
                hz < 1800 -> -1.0
                hz < 6000 -> 0.0
                else -> -0.5
            }
            Content.RADIO -> when {
                hz < 120 -> -3.0
                hz < 300 -> -1.5
                hz < 4500 -> 0.0
                hz < 7500 -> -1.0
                else -> -2.0
            }
            Content.DIALOGUE -> when {
                hz < 150 -> -3.0
                hz < 500 -> -2.0
                hz < 4500 -> 0.0
                hz < 8000 -> -1.0
                else -> -2.0
            }
        }
    }
}
