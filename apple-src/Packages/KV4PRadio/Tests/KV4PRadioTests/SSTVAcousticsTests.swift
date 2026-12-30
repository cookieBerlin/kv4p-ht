import KV4PAudio
import KV4PPersistence
import KV4PTestSupport
import Synchronization
import Testing

@testable import KV4PRadio
@testable import KV4PSSTV

/// A device that plays what it is asked for, when the test says so.
final class PullingOutput: AudioOutput {
    struct Failure: Error {}

    private let player = Mutex<RXAudioPlayer?>(nil)
    private let log: CallLog
    private let fails: Bool

    init(log: CallLog = CallLog(), fails: Bool = false) {
        self.log = log
        self.fails = fails
    }

    var isPlaying: Bool { player.withLock { $0 != nil } }

    func start(_ player: RXAudioPlayer) throws {
        log.append("play")
        if fails { throw Failure() }
        self.player.withLock { $0 = player }
    }

    func stop() {
        log.append("quiet")
        player.withLock { $0 = nil }
    }

    func pull(_ count: Int) -> [Float] {
        var samples = [Float](repeating: 0, count: count)
        samples.withUnsafeMutableBufferPointer { buffer in player.withLock { $0 }?.render(into: buffer) }
        return samples
    }
}

/// SSTV by microphone and speaker (ADR-0082).
@MainActor
@Suite("SSTV acoustics")
struct SSTVAcousticsTests {
    @MainActor
    final class Setup {
        let log = CallLog()
        let clock = ManualClock()
        let gallery = SSTVReceptionTests.FakeGallery()
        let microphone: FakeMicrophone
        let output: PullingOutput
        let reception: SSTVReception
        let acoustics: SSTVAcoustics

        init(microphone: FakeMicrophone = FakeMicrophone(), outputFails: Bool = false, sessionFails: Bool = false) {
            self.microphone = microphone
            output = PullingOutput(log: log, fails: outputFails)
            reception = SSTVReception(gallery: gallery, notifier: nil, now: { .now }, clock: ManualClock())
            acoustics = SSTVAcoustics(
                microphone: microphone,
                output: output,
                session: FakeAudioSession(log: log, fails: sessionFails),
                reception: reception,
                clock: clock
            )
        }

        /// Another device plays the first `share` of an image in Robot 36.
        func hear(_ share: Double = 1) throws {
            let card = DemoContent.sstvCard(mode: "Robot 36 Color", width: 320, height: 240)
            let signal = GeneratedSignal.samples(try SSTVEncoder(mode: .robot36).samples(of: card))
            // A second more, as the decoder looks ahead.
            let heard = Array(signal.prefix(Int(Double(signal.count) * share))) + [Int16](repeating: 0, count: 16000)
            for start in stride(from: 0, to: heard.count, by: 1600) {
                microphone.speak(Array(heard[start..<min(start + 1600, heard.count)]))
            }
        }

        func part(lines: Int) {
            reception.handle(.progress(SSTVReceptionTests.part("Martin 1", height: 256, lines: lines)))
        }
    }

    static let signal = [Int16](repeating: 16000, count: 8000)

    @Test("an image heard with the microphone goes into the gallery")
    func listens() async throws {
        let setup = Setup()
        await setup.acoustics.startListening()
        #expect(setup.acoustics.isListening && setup.log.calls == ["activate"])
        try setup.hear()
        #expect(await eventually(timeout: .seconds(60)) { setup.reception.items.count == 1 })
        #expect(setup.reception.items.first?.mode == "Robot 36 Color")
        await setup.acoustics.stopListening()
        #expect(!setup.acoustics.isListening && setup.microphone.stops == 1)
        #expect(setup.log.calls == ["activate", "deactivate"])
        await setup.acoustics.stopListening()
        #expect(setup.microphone.stops == 1)
    }

    @Test("stopping keeps the image under way as far as it came")
    func stopKeepsPart() async {
        let setup = Setup()
        await setup.acoustics.startListening()
        setup.part(lines: 100)
        await setup.acoustics.stopListening()
        #expect(setup.reception.progress == nil && setup.reception.items.map(\.mode) == ["Martin 1"])
    }

    @Test("plays all of the signal without a gap, shows how far it got, and ends by itself")
    func plays() async {
        let setup = Setup()
        let play = Task { await setup.acoustics.play(Self.signal) }
        #expect(await eventually { setup.output.isPlaying })
        #expect(setup.acoustics.playProgress == 0)
        await setup.clock.waitForSleepers(1)
        var played = setup.output.pull(4000)
        setup.clock.advance(by: SSTVAcoustics.progressInterval)
        #expect(await eventually { setup.acoustics.playProgress == 0.5 })
        await setup.clock.waitForSleepers(1)
        played += setup.output.pull(4000)
        #expect(played.allSatisfy { $0 == Float(16000) / 32768 })
        setup.clock.advance(by: SSTVAcoustics.progressInterval)
        #expect(await eventually { setup.acoustics.playProgress == 1 })
        #expect(setup.output.isPlaying)  // the device still has the end to play
        await setup.clock.waitForSleepers(1)
        setup.clock.advance(by: SSTVAcoustics.playTail)
        _ = await play.value
        #expect(setup.acoustics.playProgress == nil && setup.microphone.starts == 0)
        #expect(setup.log.calls == ["activate", "play", "quiet", "deactivate"])
    }

    @Test("playing pauses listening, which goes on afterwards; the image under way is kept")
    func playsWhileListening() async {
        let setup = Setup()
        await setup.acoustics.startListening()
        setup.part(lines: 100)
        let play = Task { await setup.acoustics.play(Self.signal) }
        #expect(await eventually { setup.output.isPlaying })
        #expect(setup.microphone.stops == 1 && setup.acoustics.isListening)
        #expect(setup.reception.items.count == 1)
        await setup.clock.waitForSleepers(1)
        await setup.acoustics.stopPlaying()
        setup.clock.advance(by: .seconds(1))
        _ = await play.value
        #expect(setup.acoustics.playProgress == nil && setup.microphone.starts == 2)
        // One session for all of it.
        #expect(setup.log.calls == ["activate", "play", "quiet"])
        await setup.acoustics.stop()
        #expect(setup.log.calls.last == "deactivate")
    }

    @Test("without a microphone or an output, and without a signal, nothing starts")
    func missing() async {
        let setup = Setup()
        let none = SSTVAcoustics(microphone: nil, output: nil, session: nil, reception: setup.reception)
        await none.startListening()
        await none.play(Self.signal)
        #expect(!none.canListen && !none.canPlay && !none.isListening && none.playProgress == nil)
        await setup.acoustics.play([])
        #expect(setup.log.calls.isEmpty)
    }

    @Test("a microphone that does not start ends listening and says so")
    func microphoneFails() async {
        let setup = Setup(microphone: FakeMicrophone(fails: true))
        await setup.acoustics.startListening()
        #expect(!setup.acoustics.isListening)
        #expect(setup.acoustics.problem == "The microphone could not be started.")
        #expect(setup.log.calls == ["activate", "deactivate"])
    }

    @Test("an output or a session that does not start ends both and says so", arguments: [true, false])
    func outputFails(session: Bool) async {
        let setup = Setup(outputFails: !session, sessionFails: session)
        await setup.acoustics.play(Self.signal)
        #expect(setup.acoustics.playProgress == nil && !setup.output.isPlaying)
        #expect(setup.acoustics.problem == "The audio could not be started.")
        #expect(setup.log.calls.last == "deactivate")
    }

    @Test("stopping while the microphone starts leaves nothing on")
    func stoppedWhileStarting() async {
        let setup = Setup(microphone: FakeMicrophone(holdsStart: true))
        let start = Task { await setup.acoustics.startListening() }
        #expect(await eventually { setup.microphone.starts == 1 })
        let stop = Task { await setup.acoustics.stopListening() }
        #expect(await eventually { !setup.acoustics.isListening })
        setup.microphone.release()
        await start.value
        await stop.value
        #expect(setup.microphone.stops == 1 && setup.log.calls == ["activate", "deactivate"])
    }

    @Test("a call ends both; lost headphones end only playing")
    func events() async {
        let setup = Setup()
        await setup.acoustics.handle(.interruptionBegan)
        #expect(setup.acoustics.problem == nil)  // nothing was on

        await setup.acoustics.startListening()
        let play = Task { await setup.acoustics.play(Self.signal) }
        #expect(await eventually { setup.output.isPlaying })
        await setup.clock.waitForSleepers(1)
        await setup.acoustics.handle(.deviceUnavailable)
        setup.clock.advance(by: .seconds(1))
        _ = await play.value
        #expect(!setup.output.isPlaying && setup.acoustics.isListening)
        await setup.acoustics.handle(.interruptionEnded(shouldResume: true))
        #expect(setup.acoustics.isListening)
        await setup.acoustics.handle(.interruptionBegan)
        #expect(!setup.acoustics.isListening)
        #expect(setup.acoustics.problem == "The audio was interrupted. Start again to go on.")
        await setup.acoustics.startListening()
        #expect(setup.acoustics.problem == nil)
    }

    @Test("a capture the system ends starts again after a moment, and not once listening has stopped")
    func restarts() async {
        let setup = Setup()
        await setup.acoustics.startListening()
        setup.microphone.stop()
        await setup.clock.waitForSleepers(1)
        #expect(setup.microphone.starts == 1)
        setup.clock.advance(by: SSTVAcoustics.restartWait)
        #expect(await eventually { setup.microphone.starts == 2 })
        await setup.acoustics.stopListening()
        await Task.yield()
        #expect(setup.clock.sleeperCount == 0 && setup.microphone.starts == 2)
    }
}
