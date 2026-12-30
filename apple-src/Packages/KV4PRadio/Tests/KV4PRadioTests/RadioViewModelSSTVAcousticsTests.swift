import KV4PAudio
import KV4PPersistence
import KV4PSimulator
import KV4PTestSupport
import KV4PTransport
import Testing

@testable import KV4PProtocol
@testable import KV4PRadio

/// SSTV without a radio (ADR-0082): when it is offered, and that a connection and it never share the audio.
@MainActor
@Suite("Radio view model: SSTV without a radio")
struct RadioViewModelSSTVAcousticsTests {
    @MainActor
    final class Setup {
        let log = CallLog()
        let output: PullingOutput
        let session: FakeAudioSession
        let microphone = FakeMicrophone()
        let gallery = SSTVReceptionTests.FakeGallery()
        let permissions = FakePermissions()
        let model: RadioViewModel

        /// `answers`: the radio says hello; otherwise the connection fails.
        init(answers: Bool = true) {
            output = PullingOutput(log: log)
            session = FakeAudioSession(log: log)
            model = RadioViewModel(
                makeController: { _, rxAudio in
                    var scenario = Scenario.ble
                    scenario.startFrequency = 146.52
                    if !answers { scenario.radioModuleStatus = .notFound }
                    let clock = ManualClock()
                    let transport = SimulatorTransport(simulator: RadioSimulator(scenario: scenario), clock: clock)
                    return RadioController(transport: transport, clock: clock, rxAudio: rxAudio)
                },
                serialDevices: { [] },
                audioOutput: output,
                audioSession: session,
                listeningMicrophone: microphone,
                sstvGallery: gallery,
                sstvTemplates: SSTVTemplateLibraryTests.FakeStore(),
                permissions: permissions
            )
            model.sstvDraft = RadioViewModelSSTVSendTests.draft
            model.makeSSTVSignal = { _, _ in [Int16](repeating: 16000, count: 8000) }
        }

        func connect() async {
            await model.connect()
            #expect(await RadioViewModelTests.eventually(model) { $0.isReady })
        }

        func fail() async {
            await model.connect()
            #expect(await RadioViewModelTests.eventually(model) { $0.hasFailed })
        }
    }

    @Test("without a radio an image is played, with no callsign and in listen-only mode too")
    func plays() async throws {
        let setup = Setup()
        let model = setup.model
        model.isListenOnly = true
        #expect(model.sstvRoute == .speaker && model.canSendSSTV && model.sstvSendBlockedText == nil)
        let send = Task { await model.sendSSTV(model.sstvDraft, over: .speaker) }
        #expect(await eventually { setup.output.isPlaying })
        #expect(model.sstvOutgoing?.route == .speaker && !model.canSendSSTV)
        #expect(!model.isTransmitting && !model.isSendingSSTV)
        #expect(try #require(model.sstvSecondsLeft) > 30)
        _ = setup.output.pull(8000)
        #expect(await send.value)
        #expect(model.sstvOutgoing == nil && !setup.output.isPlaying && model.sstvSecondsLeft == nil)
    }

    @Test("stop ends the sound at once, also while the signal is being made")
    func stops() async {
        let setup = Setup()
        let model = setup.model
        let send = Task { await model.sendSSTV(model.sstvDraft, over: .speaker) }
        #expect(await eventually { setup.output.isPlaying })
        await model.stopSSTV()
        #expect(!setup.output.isPlaying && model.sstvOutgoing == nil)
        #expect(await !send.value)
        await model.stopSSTV()

        let (gate, open) = AsyncStream.makeStream(of: Void.self)
        model.makeSSTVSignal = { _, _ in
            for await _ in gate { break }
            return [16000]
        }
        let next = Task { await model.sendSSTV(model.sstvDraft, over: .speaker) }
        #expect(await eventually { model.sstvOutgoing != nil })
        await model.stopSSTV()
        open.yield()
        _ = await next.value
        #expect(setup.log.calls.count { $0 == "play" } == 1)
    }

    @Test("an image goes only where the button said: neither on air nor aloud once the connection has changed")
    func routeChanged() async {
        let setup = Setup()
        await setup.model.sendSSTV(setup.model.sstvDraft, over: .radio)
        #expect(setup.model.sstvOutgoing == nil)
        await setup.connect()
        #expect(setup.model.sstvRoute == .radio && !setup.model.canListenForSSTV)
        await setup.model.sendSSTV(setup.model.sstvDraft, over: .speaker)
        await setup.model.startListeningForSSTV()
        #expect(!setup.model.isTransmitting && setup.model.sstvOutgoing == nil)
        #expect(setup.microphone.starts == 0)
    }

    @Test("the microphone listens on request, and its images have no frequency")
    func listens() async {
        let setup = Setup()
        let model = setup.model
        #expect(model.canListenForSSTV && !model.sstvAcoustics.isListening)
        await setup.connect()
        await model.disconnect()
        await model.startListeningForSSTV()
        #expect(model.sstvAcoustics.isListening && setup.microphone.starts == 1)
        model.sstv.handle(.progress(SSTVReceptionTests.part("Martin 1", height: 256, lines: 100)))
        await model.stopListeningForSSTV()
        #expect(!model.sstvAcoustics.isListening)
        #expect(model.sstv.items.count == 1 && model.sstv.items.first?.frequency == nil)
    }

    @Test("a connection ends listening and playing before it takes the audio")
    func connectionTakesOver() async {
        let setup = Setup()
        let model = setup.model
        await model.startListeningForSSTV()
        let send = Task { await model.sendSSTV(model.sstvDraft, over: .speaker) }
        #expect(await eventually { setup.output.isPlaying })
        await setup.connect()
        _ = await send.value
        #expect(!model.sstvAcoustics.isListening && model.sstvOutgoing == nil)
        #expect(setup.microphone.starts == setup.microphone.stops)
        // The output and the session went back before the radio got them.
        #expect(setup.log.calls.suffix(2) == ["activate", "play"])
        #expect(setup.output.isPlaying)
    }

    @Test("a failed connection gives the audio back first")
    func afterFailure() async {
        let setup = Setup(answers: false)
        await setup.fail()
        #expect(setup.model.sstvRoute == .speaker && setup.model.canListenForSSTV)
        await setup.model.startListeningForSSTV()
        #expect(setup.model.sstvAcoustics.isListening && !setup.model.hasFailed)
        await setup.fail()
        #expect(!setup.model.sstvAcoustics.isListening)
        let send = Task { await setup.model.sendSSTV(setup.model.sstvDraft, over: .speaker) }
        #expect(await eventually { setup.model.sstvAcoustics.playProgress != nil })
        #expect(!setup.model.hasFailed)
        await setup.model.stopSSTV()
        _ = await send.value
    }

    @Test("switching the page off ends listening; a call does too, and says so")
    func ends() async {
        let setup = Setup()
        let model = setup.model
        await model.startListeningForSSTV()
        model.sstv.isEnabled = false
        #expect(await eventually { !model.sstvAcoustics.isListening })
        await model.startListeningForSSTV()
        #expect(!model.sstvAcoustics.isListening)
        model.sstv.isEnabled = true
        await model.startListeningForSSTV()
        setup.session.send(.interruptionBegan)
        #expect(await eventually { model.sstvAcoustics.problem != nil })
        #expect(!model.sstvAcoustics.isListening)
    }
}
