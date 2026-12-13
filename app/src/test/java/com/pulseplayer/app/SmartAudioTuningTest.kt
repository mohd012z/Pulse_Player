package com.pulseplayer.app
import org.junit.Assert.*
import org.junit.Test
class SmartAudioTuningTest {
    @Test fun conservativeCurvesAcrossFrequencyRange() {
        for (kind in SmartAudioTuning.Content.entries) {
            for (hz in 0..24000 step 10) {
                val gain = SmartAudioTuning.gainDb(hz.toDouble(), kind)
                assertTrue(gain.isFinite() && gain in -3.0..0.0)
            }
        }
    }
    @Test fun profilesHaveDistinctBassAndVoiceBehavior() {
        assertEquals(0.0, SmartAudioTuning.gainDb(100.0, SmartAudioTuning.Content.MUSIC), 0.0)
        assertEquals(-3.0, SmartAudioTuning.gainDb(100.0, SmartAudioTuning.Content.DIALOGUE), 0.0)
        assertEquals(0.0, SmartAudioTuning.gainDb(2500.0, SmartAudioTuning.Content.RADIO), 0.0)
        assertTrue("Auto Enhance" in SoundPresets.names)
        assertEquals(0.0, SoundPresets.gainDb("Flat", 100.0), 0.0)
    }
    @Test(expected = IllegalArgumentException::class)
    fun invalidFrequencyRejected() { SmartAudioTuning.gainDb(Double.NaN, SmartAudioTuning.Content.MUSIC) }
}
