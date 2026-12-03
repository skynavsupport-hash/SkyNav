package com.skynav.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.skynav.core.VarioTone

/**
 * Low-latency vario tone generator.
 *
 * Climb: beeping tone, pitch rises and beeps get faster with climb rate (like Flyskyhy / XC Tracer).
 * Sink:  continuous low tone below [sinkThreshold], pitch falls with sink rate.
 * Phase-continuous synthesis with short amplitude ramps, so there are no clicks.
 */
class VarioAudio {
    /** The sound itself (shared with the iPhone app); this class only plays it through AudioTrack. */
    private val tone = VarioTone(sampleRate = 22050)
    var vario: Double get() = tone.vario; set(v) { tone.vario = v }
    var enabled: Boolean get() = tone.enabled; set(v) { tone.enabled = v }
    var volume: Float get() = tone.volume; set(v) { tone.volume = v }
    var climbThreshold: Double get() = tone.climbThreshold; set(v) { tone.climbThreshold = v }
    var sinkThreshold: Double get() = tone.sinkThreshold; set(v) { tone.sinkThreshold = v }

    private val sampleRate = tone.sampleRate
    private val chunk = tone.chunk // 10 ms
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread(::loop, "vario-audio").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    private fun loop() {
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, chunk * 2 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track.play()

        val samples = FloatArray(chunk)
        val buf = ShortArray(chunk)
        while (running) {
            tone.render(samples, chunk)
            for (i in 0 until chunk) buf[i] = (samples[i] * Short.MAX_VALUE).toInt().toShort()
            track.write(buf, 0, chunk) // blocking: paces the loop in real time
        }
        track.stop()
        track.release()
    }
}
