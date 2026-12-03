package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VarioToneTest {
    /** The synthesis loop exactly as it was in the Android app's VarioAudio (before it moved here), 10 ms per pass. */
    private fun reference(varios: List<Double>, sampleRate: Int = 22050): DoubleArray {
        val chunk = sampleRate / 100
        val out = DoubleArray(varios.size * chunk)
        var phase = 0.0; var freq = 700.0; var amp = 0.0; var cyclePos = 0.0
        val volume = 0.8f; val climbThreshold = 0.1; val sinkThreshold = -2.5
        for ((c, v) in varios.withIndex()) {
            val on: Boolean; val targetFreq: Double; val periodSec: Double
            when {
                v >= climbThreshold -> {
                    targetFreq = (650 + 110 * v).coerceAtMost(1900.0)
                    periodSec = (0.55 / (1 + 0.45 * v)).coerceIn(0.12, 0.55)
                    on = cyclePos < 0.55
                }
                v <= sinkThreshold -> { targetFreq = (420 + 40 * v).coerceAtLeast(180.0); periodSec = 1.0; on = true }
                else -> { on = false; targetFreq = freq; periodSec = 0.5 }
            }
            val targetAmp = if (on) volume.toDouble() else 0.0
            for (i in 0 until chunk) {
                freq += (targetFreq - freq) * 0.002
                amp += (targetAmp - amp) * 0.01
                phase += 2 * PI * freq / sampleRate
                if (phase > 2 * PI) phase -= 2 * PI
                out[c * chunk + i] = sin(phase) * amp * 0.9
            }
            cyclePos += (chunk.toDouble() / sampleRate) / periodSec
            if (cyclePos >= 1.0) cyclePos -= 1.0
        }
        return out
    }

    @Test fun sameSoundWhateverTheBufferSize() {
        // 6 s: quiet, climbing harder and harder, then strong sink
        val varios = List(600) { i -> when { i < 100 -> 0.0; i < 400 -> (i - 100) / 60.0; else -> -3.5 } }
        val want = reference(varios)
        for (bufSize in listOf(220, 512, 37, 1024, 4096)) {
            val tone = VarioTone()
            val got = FloatArray(want.size)
            val buf = FloatArray(bufSize)
            var pos = 0
            while (pos < want.size) {
                // the vario value the reference used for the 10 ms step this buffer starts in
                tone.vario = varios[pos / tone.chunk]
                val n = minOf(bufSize, want.size - pos, tone.chunk - pos % tone.chunk)
                tone.render(buf, n)
                buf.copyInto(got, pos, 0, n); pos += n
            }
            for (i in want.indices) assertEquals("sample $i, buffer $bufSize", want[i], got[i].toDouble(), 1e-6)
        }
    }
}
