package com.skynav.core

import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The vario sound, as numbers: fills audio buffers with SkyNav's tone. Shared by Android (AudioTrack) and iOS
 * (AVAudioEngine), so both phones sound exactly alike.
 *
 * Climb: beeping tone, pitch rises and beeps get faster with climb rate (like Flyskyhy / XC Tracer).
 * Sink:  continuous low tone below [sinkThreshold], pitch falls with sink rate.
 * Phase-continuous synthesis with short amplitude ramps, so there are no clicks.
 *
 * The beep pattern is decided every 10 ms, whatever buffer size the platform asks for, so the rhythm is the same on
 * every phone. [render] is called from the audio thread; the settings may be changed from any thread.
 */
class VarioTone(val sampleRate: Int = 22050) {
    @Volatile var vario = 0.0
    @Volatile var enabled = true
    @Volatile var volume = 0.8f
    @Volatile var climbThreshold = 0.1
    @Volatile var sinkThreshold = -2.5

    /** Samples per 10 ms step. */
    val chunk = sampleRate / 100

    private var phase = 0.0
    private var freq = 700.0
    private var amp = 0.0
    private var cyclePos = 0.0      // 0..1 position inside the beep period
    private var posInChunk = 0
    private var targetFreq = 700.0
    private var targetAmp = 0.0
    private var periodSec = 1.0

    private fun decide() {
        val v = vario
        val on: Boolean
        when {
            !enabled -> { on = false; targetFreq = freq; periodSec = 1.0 }
            v >= climbThreshold -> {
                targetFreq = (650 + 110 * v).coerceAtMost(1900.0)
                periodSec = (0.55 / (1 + 0.45 * v)).coerceIn(0.12, 0.55)
                on = cyclePos < 0.55 // beep duty cycle
            }
            v <= sinkThreshold -> {
                targetFreq = (420 + 40 * v).coerceAtLeast(180.0)
                periodSec = 1.0
                on = true
            }
            else -> { on = false; targetFreq = freq; periodSec = 0.5 }
        }
        targetAmp = if (on) volume.toDouble() else 0.0
    }

    /** Writes the next [n] samples (−0.9…0.9) into [out], starting at index 0. */
    fun render(out: FloatArray, n: Int = out.size) {
        var i = 0
        while (i < n) {
            if (posInChunk == 0) decide()
            val take = min(n - i, chunk - posInChunk)
            for (k in 0 until take) {
                freq += (targetFreq - freq) * 0.002        // smooth pitch glide
                amp += (targetAmp - amp) * 0.01            // ~2 ms ramp, removes clicks
                phase += 2 * PI * freq / sampleRate
                if (phase > 2 * PI) phase -= 2 * PI
                out[i + k] = (sin(phase) * amp * 0.9).toFloat()
            }
            i += take; posInChunk += take
            if (posInChunk == chunk) {
                posInChunk = 0
                cyclePos += (chunk.toDouble() / sampleRate) / periodSec
                if (cyclePos >= 1.0) cyclePos -= 1.0
            }
        }
    }
}
