import AVFoundation
import SkyNavCore

/// Plays SkyNav's vario sound. The tone itself is SkyNavCore.VarioTone (the same code the Android app plays),
/// rendered straight into AVAudioEngine's buffers. With UIBackgroundModes: audio it keeps sounding with the
/// screen off, and it mixes with Zello, music or navigation voices instead of stopping them.
final class VarioPlayer {
    private let engine = AVAudioEngine()
    private(set) var tone: VarioTone = VarioTone(sampleRate: 44100)
    private var source: AVAudioSourceNode?
    private let scratchSize = 4096
    private lazy var scratch = KotlinFloatArray(size: Int32(scratchSize))

    func start() {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .default, options: AudioMode.options)
            try session.setPreferredIOBufferDuration(0.005)     // low latency: the beep follows the lift quickly
            try session.setActive(true)
        } catch {
            print("Audio session: \(error)")
        }
        let rate = session.sampleRate > 0 ? session.sampleRate : 44100
        tone = VarioTone(sampleRate: Int32(rate))
        let format = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1)!
        let tone = self.tone
        let scratch = self.scratch
        let size = scratchSize
        let node = AVAudioSourceNode(format: format) { _, _, frameCount, audioBufferList -> OSStatus in
            let buffers = UnsafeMutableAudioBufferListPointer(audioBufferList)
            let n = Int(frameCount)
            var done = 0
            while done < n {
                let m = min(n - done, size)
                tone.render(out: scratch, n: Int32(m))
                for buffer in buffers {
                    guard let p = buffer.mData?.assumingMemoryBound(to: Float.self) else { continue }
                    for i in 0..<m { p[done + i] = scratch.get(index: Int32(i)) }
                }
                done += m
            }
            return noErr
        }
        engine.attach(node)
        engine.connect(node, to: engine.mainMixerNode, format: format)
        source = node
        do { try engine.start() } catch { print("Audio engine: \(error)") }
    }

    func stop() {
        engine.stop()
        if let s = source { engine.detach(s) }
        source = nil
    }
}
