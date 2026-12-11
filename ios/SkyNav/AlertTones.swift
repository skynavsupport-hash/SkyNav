import AVFoundation

/// Alert sounds played through SkyNav's own audio (as the vario and the voice), so they're heard with the ringer
/// switch on silent too: iOS's system sounds (AudioServicesPlaySystemSound) stay quiet then, which left airspace and
/// ceiling warnings with only the voice (Dec 2026). Soft sine tones with a gentle start and end, as Android's beeps.
enum AlertTones {
    private static var players: [AVAudioPlayer] = []
    private static let rate = 44_100.0

    /// One short beep (near an airspace, entering the ceiling band).
    static func beep() { play([(880, 0.15)]) }
    /// A soft double beep (inside an airspace, above the ceiling).
    static func double() { play([(660, 0.22), (0, 0.26), (660, 0.22)]) }   // two clear beeps (the 0.12 s gap ran them together)
    /// Aircraft too close: three quick higher beeps.
    static func alarm() { play([(1000, 0.16), (0, 0.08), (1000, 0.16), (0, 0.08), (1000, 0.16)]) }
    /// Turnpoint tagged: three beeps.
    static func tagged() { play([(988, 0.12), (0, 0.14), (988, 0.12), (0, 0.14), (988, 0.12)]) }
    /// Goal: three rising notes.
    static func goal() { play([(523, 0.18), (659, 0.18), (784, 0.32)]) }

    private static func play(_ notes: [(Double, Double)]) {
        let data = wav(notes)
        DispatchQueue.main.async {
            guard let p = try? AVAudioPlayer(data: data) else { return }
            p.volume = 0.9
            players.removeAll { !$0.isPlaying }
            players.append(p)
            p.play()
        }
    }

    /// 16-bit mono PCM WAV of the notes (frequency 0 = silence), each with 10 ms fade in and out.
    private static func wav(_ notes: [(Double, Double)]) -> Data {
        var samples: [Int16] = []
        for (f, d) in notes {
            let n = Int(d * rate), fade = Int(0.01 * rate)
            for i in 0..<n {
                guard f > 0 else { samples.append(0); continue }
                let env = min(1.0, Double(min(i, n - 1 - i)) / Double(fade))
                samples.append(Int16(sin(2 * Double.pi * f * Double(i) / rate) * env * 0.6 * 32767))
            }
        }
        var d = Data()
        func u32(_ v: UInt32) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 4)) }
        func u16(_ v: UInt16) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 2)) }
        let bytes = UInt32(samples.count * 2)
        d.append("RIFF".data(using: .ascii)!); u32(36 + bytes); d.append("WAVE".data(using: .ascii)!)
        d.append("fmt ".data(using: .ascii)!); u32(16); u16(1); u16(1); u32(UInt32(rate)); u32(UInt32(rate) * 2); u16(2); u16(16)
        d.append("data".data(using: .ascii)!); u32(bytes)
        samples.withUnsafeBufferPointer { d.append(Data(buffer: $0)) }
        return d
    }
}
