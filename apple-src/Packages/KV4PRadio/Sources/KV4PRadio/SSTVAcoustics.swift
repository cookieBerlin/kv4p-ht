import KV4PAudio
import Observation

/// SSTV without a radio (ADR-0082): images heard with the microphone, and images played as sound. It has the audio
/// for itself, so the view model uses it only without a connection. Playing pauses listening, as the app would
/// receive its own image.
@MainActor
@Observable
public final class SSTVAcoustics {
    /// How often the progress of playing is looked at.
    static let progressInterval = Duration.milliseconds(250)
    /// What the device has not played yet when the last samples are handed over.
    static let playTail = Duration.milliseconds(500)
    /// Before the microphone starts again after the system changed it, such as for a headset.
    static let restartWait = Duration.milliseconds(500)

    /// The user wants to listen; while an image plays, the microphone is off nevertheless.
    public private(set) var isListening = false
    /// How much of the image has been played, from 0 to 1; `nil` while none plays.
    public private(set) var playProgress: Double?
    /// Why listening or playing ended by itself or did not start.
    public private(set) var problem: String?

    var canListen: Bool { microphone != nil }
    var canPlay: Bool { output != nil }

    private let microphone: (any AudioInput)?
    private let output: (any AudioOutput)?
    private let session: (any AudioSession)?
    private let reception: SSTVReception
    private let clock: any Clock<Duration>

    /// What should play; what does is `activePlayer`.
    private var player: RXAudioPlayer?
    /// Numbers what is played, so that one that was stopped does not go on.
    private var playCount = 0

    private var isSessionActive = false
    private var activePlayer: RXAudioPlayer?
    private var capture: Task<Void, Never>?
    private var settling: Task<Void, Never>?

    init(
        microphone: (any AudioInput)?,
        output: (any AudioOutput)?,
        session: (any AudioSession)?,
        reception: SSTVReception,
        clock: any Clock<Duration> = ContinuousClock()
    ) {
        self.microphone = microphone
        self.output = output
        self.session = session
        self.reception = reception
        self.clock = clock
    }

    func startListening() async {
        guard canListen else { return }
        problem = nil
        isListening = true
        await settle()
    }

    /// An image under way is kept as far as it came.
    func stopListening() async {
        guard isListening else { return }
        reception.endUnderWay()
        isListening = false
        await settle()
    }

    /// Plays `signal`, and returns when it is over or was stopped: `true` if all of it was played.
    @discardableResult
    func play(_ signal: [Int16]) async -> Bool {
        guard canPlay, !signal.isEmpty else { return false }
        problem = nil
        playCount += 1
        let current = playCount
        let player = await Task.detached(priority: .userInitiated) { Self.player(with: signal) }.value
        guard current == playCount else { return false }
        if isListening { reception.endUnderWay() }
        self.player = player
        playProgress = 0
        await settle()
        while current == playCount {
            let left = player.statistics.buffered
            playProgress = 1 - Double(left) / Double(signal.count)
            try? await clock.sleep(for: left > 0 ? Self.progressInterval : Self.playTail)
            if left == 0 { break }
        }
        guard current == playCount else { return false }
        await stopPlaying()
        return true
    }

    func stopPlaying() async {
        playCount += 1
        player = nil
        playProgress = nil
        await settle()
    }

    func stop() async {
        await stopListening()
        await stopPlaying()
    }

    /// A call or another app ends both. Without the headphones, an image would go on aloud, so it ends; the
    /// microphone goes on with another one.
    func handle(_ event: AudioSessionEvent) async {
        guard isListening || player != nil else { return }
        switch event {
        case .interruptionBegan, .mediaServicesReset:
            await stop()
            problem = "The audio was interrupted. Start again to go on."
        case .deviceUnavailable: await stopPlaying()
        case .interruptionEnded: break
        }
    }

    /// Holds all of the signal, so that nothing that keeps the app busy makes a gap, which would shift the image.
    private nonisolated static func player(with signal: [Int16]) -> RXAudioPlayer {
        let player = RXAudioPlayer(buffer: JitterBuffer(prefill: 1, capacity: signal.count), fadesIn: false)
        player.receive(tone: signal)
        return player
    }

    // MARK: The audio

    /// Brings the audio to what is wanted, one change after the other, as each of them takes time.
    private func settle() async {
        let previous = settling
        let next = Task {
            await previous?.value
            await apply()
        }
        settling = next
        await next.value
    }

    private func apply() async {
        if capture != nil, !isListening || player != nil { endCapture() }
        if let activePlayer, activePlayer !== player {
            output?.stop()
            self.activePlayer = nil
        }
        guard isListening || player != nil else { return await releaseSession() }
        do {
            if !isSessionActive {
                isSessionActive = true
                try await session?.activate()
            }
            if let player, activePlayer == nil {
                try output?.start(player)
                activePlayer = player
            }
        } catch {
            return await fail("The audio could not be started.")
        }
        guard isListening, player == nil, capture == nil, let microphone else { return }
        do {
            let samples = try await microphone.start()
            capture = Task { [weak self, receiver = reception.receiver] in
                for await chunk in samples { receiver.listen(chunk) }
                await self?.captureEnded()
            }
        } catch {
            await fail("The microphone could not be started.")
        }
    }

    private func endCapture() {
        capture?.cancel()
        capture = nil
        microphone?.stop()
    }

    /// The system ended the capture, as when a headset comes or goes: it starts again with what is there now.
    private func captureEnded() async {
        guard !Task.isCancelled else { return }
        capture = nil
        microphone?.stop()
        try? await clock.sleep(for: Self.restartWait)
        await settle()
    }

    private func fail(_ text: String) async {
        isListening = false
        playCount += 1
        player = nil
        playProgress = nil
        problem = text
        if activePlayer != nil { output?.stop() }
        activePlayer = nil
        await releaseSession()
    }

    private func releaseSession() async {
        guard isSessionActive else { return }
        isSessionActive = false
        await session?.deactivate()
    }
}
