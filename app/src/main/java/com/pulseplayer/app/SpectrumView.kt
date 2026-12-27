package com.pulseplayer.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.audiofx.Visualizer
import android.util.Log
import android.view.View
import kotlin.math.hypot

/** Foreground-only, opt-in FFT capture from the active playback session. */
class SpectrumView(context: Context, private val framesPerSecond: Int = 15) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF75E2C0.toInt() }
    private val levels = FloatArray(32)
    private val latest = FloatArray(32)
    private val frameLock = Any()
    private var framePosted = false
    private var shaderWidth = -1
    private var shaderHeight = -1
    @Volatile private var effect: Visualizer? = null

    fun start(sessionId: Int): Boolean {
        stop()
        if (sessionId <= 0) return false
        return try {
            val visualizer = Visualizer(sessionId)
            // Keep ownership even if subsequent configuration fails.
            effect = visualizer
            visualizer.captureSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(128)
            visualizer.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer?, data: ByteArray?, rate: Int) = Unit
                override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) {
                    if (fft == null || fft.size < 64) return
                    synchronized(frameLock) {
                        if (effect !== visualizer) return
                        for (i in latest.indices) {
                            // Log frequency mapping emphasizes bass and midrange.
                            val fraction = i.toDouble() / (latest.size - 1)
                            val bin = (1 + (Math.pow((fft.size / 2 - 1).toDouble(), fraction) - 1).toInt()).coerceIn(1, fft.size / 2 - 1)
                            val re = fft[bin * 2].toInt().toDouble()
                            val im = fft[bin * 2 + 1].toInt().toDouble()
                            latest[i] = (hypot(re, im) / 110.0).toFloat().coerceIn(.025f, 1f)
                        }
                        if (framePosted) return
                        framePosted = true
                    }
                    post {
                        synchronized(frameLock) {
                            if (effect === visualizer) {
                                for (i in levels.indices) levels[i] = levels[i] * .45f + latest[i] * .55f
                                framePosted = false
                            }
                        }
                        invalidate()
                    }
                }
            }, minOf(framesPerSecond.coerceIn(4, 20) * 1000, Visualizer.getMaxCaptureRate()), false, true)
            visualizer.enabled = true
            true
        } catch (ex: Exception) {
            Log.w("PulseSpectrum", "FFT visualizer is unavailable", ex)
            stop()
            false
        }
    }

    fun stop() {
        val old = effect
        effect = null
        runCatching { old?.enabled = false }
        runCatching { old?.release() }
        synchronized(frameLock) { framePosted = false; latest.fill(0f); levels.fill(0f) }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (shaderWidth != width || shaderHeight != height) {
            shaderWidth = width; shaderHeight = height
            paint.shader = android.graphics.LinearGradient(0f, height.toFloat(), 0f, 0f,
                intArrayOf(0xFF17677B.toInt(), 0xFF75E2C0.toInt(), 0xFFFFD08A.toInt()),
                null, android.graphics.Shader.TileMode.CLAMP)
        }
        val gap = width / (levels.size * 1.45f)
        val barWidth = (width - gap * (levels.size - 1)) / levels.size
        levels.forEachIndexed { idx, value ->
            val barHeight = (height * value.coerceAtLeast(0.03f)).coerceAtMost(height.toFloat())
            val left = idx * (barWidth + gap)
            canvas.drawRoundRect(left, height - barHeight, left + barWidth, height.toFloat(), barWidth / 3, barWidth / 3, paint)
        }
    }
}
