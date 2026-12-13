package com.pulseplayer.app

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.media3.common.C
import kotlin.math.roundToInt

/** Service-owned optional platform effects. Never share across playback sessions. */
class AudioEffectsManager {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var currentSessionId = C.AUDIO_SESSION_ID_UNSET

    private var content = SmartAudioTuning.Content.MUSIC

    var preset: String = "Auto Enhance"
        private set
    var bass: Int = 0
        private set

    var customBassDb = 0
        private set
    var customMidDb = 0
        private set
    var customTrebleDb = 0
        private set

    fun setCustom(bassDb: Int, midDb: Int, trebleDb: Int): Boolean {
        customBassDb = bassDb.coerceIn(-6, 6)
        customMidDb = midDb.coerceIn(-6, 6)
        customTrebleDb = trebleDb.coerceIn(-6, 6)
        return setPreset("Custom")
    }

    val hasEqualizer: Boolean get() = equalizer != null
    val hasBassBoost: Boolean get() = bassBoost != null

    internal fun setContentKind(kind: SmartAudioTuning.Content) {
        if (kind == content) return
        content = kind
        if (preset == "Auto Enhance") setPreset(preset)
    }

    internal fun loadSettings(context: android.content.Context, kind: SmartAudioTuning.Content) {
        val prefs = context.getSharedPreferences("player_state", android.content.Context.MODE_PRIVATE)
        content = kind
        setCustom(prefs.getInt("custom_bass", 0), prefs.getInt("custom_mid", 0), prefs.getInt("custom_treble", 0))
        setPreset(prefs.getString("preset", "Auto Enhance")?.takeIf { it in SoundPresets.names } ?: "Auto Enhance")
        setBass(prefs.getInt("bass", 0))
    }

    fun attach(sessionId: Int) {
        if (sessionId == currentSessionId) return
        release()
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        currentSessionId = sessionId
        equalizer = runCatching { Equalizer(0, sessionId) }.onFailure {
            Log.w("PulseAudio", "Equalizer unavailable: ${it.message}")
        }.getOrNull()
        bassBoost = runCatching { BassBoost(0, sessionId) }.onFailure {
            Log.w("PulseAudio", "BassBoost unavailable: ${it.message}")
        }.getOrNull()
        setPreset(preset)
        setBass(bass)
    }

    fun setPreset(name: String): Boolean {
        if (name !in SoundPresets.names) return false
        preset = name
        // Auto mode uses no positive bass boost; manual setting is retained for manual presets.
        applyBass()
        val effect = equalizer ?: return false
        return runCatching {
            if (name == "Flat") {
                effect.enabled = false
            } else {
                val range = effect.bandLevelRange
                for (index in 0 until effect.numberOfBands.toInt()) {
                    val centerHz = effect.getCenterFreq(index.toShort()) / 1000.0
                    val db = if (name == "Auto Enhance") SmartAudioTuning.gainDb(centerHz, content)
                        else SoundPresets.gainDb(name, centerHz, customBassDb, customMidDb, customTrebleDb)
                    val gain = (db * 100.0)
                        .roundToInt()
                        .coerceIn(range[0].toInt(), range[1].toInt())
                    effect.setBandLevel(index.toShort(), gain.toShort())
                }
                effect.enabled = true
            }
            true
        }.onFailure { Log.w("PulseAudio", "EQ preset failed", it) }.getOrDefault(false)
    }

    fun setBass(level: Int): Boolean {
        bass = level.coerceIn(0, 1000)
        val applied = applyBass()
        return applied && (preset != "Auto Enhance" || bass == 0)
    }

    private fun applyBass(): Boolean {
        val effect = bassBoost ?: return false
        return runCatching {
            if (bass == 0 || preset == "Auto Enhance") {
                effect.enabled = false
            } else {
                effect.setStrength(bass.toShort())
                effect.enabled = true
            }
            true
        }.onFailure { Log.w("PulseAudio", "BassBoost failed", it) }.getOrDefault(false)
    }

    fun release() {
        runCatching { equalizer?.enabled = false }
        runCatching { bassBoost?.enabled = false }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        currentSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}