import AVFoundation
import MediaPlayer
import UIKit

/*
 * Remote buttons for the voice command and the spoken readout (Settings → Sound & voice), as Android's:
 *  - Headphone buttons (Shokz OpenRun and other Bluetooth headsets): press = voice command, double-press = 🔊 readout,
 *    triple-press = 🔊 readout (Android's double-press talks on Zello, which an iPhone app can't do for Zello).
 *    iOS gives these buttons to the app that is playing sound and not mixing with others, so while this is on
 *    SkyNav's sound no longer mixes with music (Zello and navigation voices still come through).
 *  - Bluetooth button: a camera shutter remote sends "volume up"; SkyNav catches it and puts the volume back.
 *    Tap = voice command, double-tap = 🔊 readout. The phone's own volume-up button does the same while it's on.
 */
enum AudioMode {
    /// The audio session's options: mixed with other apps, unless the headphone buttons are SkyNav's.
    static var options: AVAudioSession.CategoryOptions { AppSettings.shared.headsetKeys ? [] : [.mixWithOthers] }
}

final class RemoteButtons: NSObject {
    static let shared = RemoteButtons()
    weak var engine: FlightEngine?
    private var targets: [(MPRemoteCommand, Any)] = []
    private var volObs: NSKeyValueObservation?
    private var volView: MPVolumeView?
    private var keepVol: Float = 0.5
    private var resetting = false
    private var taps = 0
    private var tapWork: DispatchWorkItem?

    /// After start and after the settings changed.
    func apply() {
        let s = AppSettings.shared
        headset(s.headsetKeys)
        volumeButton(s.volumeKeyRemote)
    }

    private func voice() { DispatchQueue.main.async { self.engine?.voice.toggle() } }
    private func readout() { DispatchQueue.main.async { _ = self.engine?.readOut() } }

    // MARK: headphone buttons

    private func headset(_ on: Bool) {
        let c = MPRemoteCommandCenter.shared()
        for (cmd, t) in targets { cmd.removeTarget(t) }
        targets = []
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: AudioMode.options)
        guard on else { MPNowPlayingInfoCenter.default().nowPlayingInfo = nil; return }
        func add(_ cmd: MPRemoteCommand, _ f: @escaping () -> Void) {
            cmd.isEnabled = true
            targets.append((cmd, cmd.addTarget { _ in f(); return .success }))
        }
        add(c.togglePlayPauseCommand) { self.voice() }
        add(c.playCommand) { self.voice() }
        add(c.pauseCommand) { self.voice() }
        add(c.nextTrackCommand) { self.readout() }       // double-press
        add(c.previousTrackCommand) { self.readout() }   // triple-press
        try? session.setActive(true)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [MPMediaItemPropertyTitle: "SkyNav vario", MPNowPlayingInfoPropertyPlaybackRate: 1.0]
        UIApplication.shared.beginReceivingRemoteControlEvents()
    }

    // MARK: Bluetooth shutter remote (volume up)

    private func volumeButton(_ on: Bool) {
        volObs = nil
        volView?.removeFromSuperview(); volView = nil
        guard on else { return }
        let session = AVAudioSession.sharedInstance()
        try? session.setActive(true)
        // a hidden volume view: lets SkyNav put the volume back (and hides the volume bubble)
        let v = MPVolumeView(frame: CGRect(x: -200, y: -200, width: 10, height: 10))
        v.alpha = 0.01
        if let w = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first { w.addSubview(v) }
        volView = v
        keepVol = min(session.outputVolume, 0.85)            // room above it, or "volume up" changes nothing
        if session.outputVolume > 0.85 { setVolume(keepVol) }
        volObs = session.observe(\.outputVolume, options: [.new, .old]) { [weak self] _, ch in
            guard let self, let n = ch.newValue, let o = ch.oldValue else { return }
            DispatchQueue.main.async {
                if self.resetting { return }
                if n > o + 0.001 { self.setVolume(self.keepVol); self.tap() }
                else { self.keepVol = min(n, 0.85) }          // volume down: a real change, kept
            }
        }
    }

    private func setVolume(_ v: Float) {
        guard let slider = volView?.subviews.compactMap({ $0 as? UISlider }).first else { return }
        resetting = true
        slider.value = v
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { self.resetting = false }
    }

    private func tap() {
        taps += 1
        tapWork?.cancel()
        let w = DispatchWorkItem { [weak self] in
            guard let self else { return }
            let n = self.taps; self.taps = 0
            if n >= 2 { self.readout() } else { self.voice() }
        }
        tapWork = w
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: w)
    }
}
