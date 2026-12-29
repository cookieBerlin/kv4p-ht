import KV4PDiagnostics
import KV4PSimulator
import KV4PTestSupport
import KV4PTransport
import Testing

@testable import KV4PProtocol
@testable import KV4PRadio

/// What the app does with firmware 19, and with the nightly build of 17 that it still works with.
@Suite("Radio controller, firmware 19")
struct Firmware19ControllerTests {
    struct Setup {
        let clock = ManualClock()
        let transport: SimulatorTransport<ManualClock>
        let controller: RadioController<ManualClock>
        let microphone = FakeMicrophone()
        let log = DiagnosticLog(store: MemoryLogStore(), now: { 0 })
        var snapshots: AsyncStream<RadioSnapshot>.Iterator

        init(_ scenario: Scenario = .ble, framesPerPacket: Int = 1) {
            transport = SimulatorTransport(
                simulator: RadioSimulator(scenario: scenario),
                clock: clock,
                txAudioFramesPerPacket: framesPerPacket
            )
            controller = RadioController(
                transport: transport,
                clock: clock,
                microphone: microphone,
                diagnostics: log
            )
            snapshots = controller.snapshots.makeAsyncIterator()
        }

        mutating func ready() async throws -> RadioSnapshot {
            await controller.connect()
            return try #require(await snapshots.next { $0.status == .ready && $0.isInSync })
        }

        mutating func transmitting() async throws {
            _ = try await ready()
            try await controller.tune(rx: 146.52, tx: 146.52)
            _ = try #require(await snapshots.next { $0.isInSync && $0.desired.flags.contains(.txAllowed) })
            try await controller.startTransmitting()
            let transport = transport
            #expect(await eventually { await transport.simulator.deviceState.mode == .tx })
        }
    }

    /// `count` blocks of audio.
    static func speech(_ count: Int) -> [Int16] {
        (0..<count * KV4P.audioBlockSamples).map { Int16($0 % 200) }
    }

    @Test("the radio's name and version are shown, and no update is recommended")
    func current() async throws {
        var setup = Setup()
        let snapshot = try await setup.ready()
        #expect(snapshot.deviceName == "kv4p-vhf-5D1234")
        #expect(snapshot.firmware?.version == 19)
        #expect(!snapshot.recommendsFirmwareUpdate)
        #expect(!snapshot.isBoardConfigurationMissing)
        await setup.controller.disconnect()
        #expect(await setup.controller.snapshot.deviceName == nil)
    }

    @Test("the nightly build of firmware 17 works, with the recommendation to update")
    func previous() async throws {
        var setup = Setup(.firmware17)
        let snapshot = try await setup.ready()
        #expect(snapshot.deviceName == nil)
        #expect(snapshot.recommendsFirmwareUpdate)
        #expect(
            await RadioController<ManualClock>(transport: ScriptedTransport(), clock: ManualClock())
                .snapshot.recommendsFirmwareUpdate == false
        )
    }

    @Test("a missing board configuration is told")
    func boardConfigurationMissing() async throws {
        var scenario = Scenario.ble
        scenario.isNVSMissing = true
        var setup = Setup(scenario)
        #expect(try await setup.ready().isBoardConfigurationMissing)
    }

    @Test("a crash report goes into the log")
    func crashReport() async throws {
        var scenario = Scenario.ble
        scenario.crashReport = "Reset reason: Exception/panic"
        var setup = Setup(scenario)
        _ = try await setup.ready()
        #expect(setup.log.read().contains("The radio reports a crash:\nReset reason: Exception/panic"))
    }

    @Test("over Bluetooth, TX audio goes in full packets; the rest of a transmission is left out")
    func batches() async throws {
        var setup = Setup(framesPerPacket: 3)
        try await setup.transmitting()
        setup.microphone.speak(Self.speech(7))
        let transport = setup.transport
        #expect(await eventually { await transport.simulator.transmittedAudioBlocks == 6 })
        #expect(await transport.simulator.lastTransmittedAudio?.count == 3 * KV4P.audioBlockBytes)
        await setup.controller.stopTransmitting()
        #expect(await eventually { await transport.simulator.deviceState.mode == .rx })
        #expect(await transport.simulator.transmittedAudioBlocks == 6)
    }

    @Test("with firmware 17 each frame carries one block")
    func noBatchesBefore19() async throws {
        var setup = Setup(.firmware17, framesPerPacket: 3)
        try await setup.transmitting()
        setup.microphone.speak(Self.speech(2))
        let transport = setup.transport
        #expect(await eventually { await transport.simulator.transmittedAudioBlocks == 2 })
        #expect(await transport.simulator.lastTransmittedAudio?.count == KV4P.audioBlockBytes)
    }

    @Test("TX audio that finds no room for 100 ms is dropped, so that the release of PTT gets through")
    func staleVoice() async throws {
        var scenario = Scenario.ble
        // Room for some voice, and then still for the release of PTT.
        scenario.windowSize = 1050
        // Nothing comes back into the window.
        scenario.faults.dropsWindowUpdates = true
        var setup = Setup(scenario)
        try await setup.transmitting()
        let transport = setup.transport
        // Until the radio's report arrives, the on-air timer sleeps as well; counted then, it would be missed later.
        let controller = setup.controller
        #expect(await eventually { await controller.snapshot.deviceState?.radio.flags.contains(.txActive) == true })
        await setup.clock.waitForSleepers(2)  // simulator ticker and runaway timer
        // With no room left, the stall timer and the timer of the waiting frame start.
        setup.microphone.speak(Self.speech(10))
        await setup.clock.waitForSleepers(4)
        await setup.controller.stopTransmitting()
        // 1.2 s: less than the TX watchdog, which would end TX as well.
        for _ in 0..<12 {
            for _ in 0..<200 { await Task.yield() }
            setup.clock.advance(by: .milliseconds(100))
        }
        #expect(await eventually { await transport.simulator.deviceState.mode == .rx })
        #expect(await transport.simulator.transmittedAudioBlocks < 10)
        #expect(setup.log.read().contains("TX audio was dropped"))
    }

    /// A radio whose module no longer takes a configuration.
    static var rejecting: Scenario {
        var scenario = Scenario.ble
        scenario.faults.radioModuleStopsResponding = true
        return scenario
    }

    @Test("rejected settings are told, and tuning the same frequency again sends them again")
    func rejected() async throws {
        var setup = Setup(Self.rejecting)
        await setup.controller.connect()
        _ = try #require(await setup.snapshots.next { $0.status == .ready })
        try await setup.controller.tune(rx: 146.52, tx: 146.52)
        let rejected = try #require(await setup.snapshots.next { $0.isRejected })
        #expect(!rejected.isInSync)
        let controller = setup.controller
        let log = setup.log
        let transport = setup.transport
        let before = await transport.simulator.receivedDesiredStates
        try await controller.tune(rx: 146.52, tx: 146.52)
        #expect(await eventually { await transport.simulator.receivedDesiredStates > before })
        #expect(log.read().contains("The radio rejected the settings"))
    }

    @Test("the applied sequence lagging behind is not a rejection")
    func lag() async throws {
        var setup = Setup()
        let ready = try await setup.ready()
        #expect(!ready.isRejected)
        var behind = ready
        behind.isInSync = false
        #expect(!behind.isRejected)
    }

    @Test("a PTT the radio does not follow ends after 2 s")
    func pttWithoutTransmission() async throws {
        var setup = Setup(Self.rejecting)
        await setup.controller.connect()
        _ = try #require(await setup.snapshots.next { $0.status == .ready })
        try await setup.controller.tune(rx: 146.52, tx: 146.52)
        _ = try #require(await setup.snapshots.next { $0.desired.flags.contains(.txAllowed) })
        try await setup.controller.startTransmitting()
        let controller = setup.controller
        let clock = setup.clock
        #expect(
            await eventually {
                clock.advance(by: .milliseconds(100))
                return await !controller.snapshot.isTransmitting
            }
        )
        #expect(await controller.snapshot.unansweredPTTs == 1)
        #expect(setup.microphone.stops == 1)
    }

    @Test("a PTT the radio follows goes on")
    func pttWithTransmission() async throws {
        var setup = Setup()
        try await setup.transmitting()
        let controller = setup.controller
        _ = try #require(await setup.snapshots.next { $0.deviceState?.mode == .tx })
        setup.clock.advance(by: .seconds(1))
        setup.microphone.speak(Self.speech(1))
        setup.clock.advance(by: .milliseconds(1100))
        for _ in 0..<200 { await Task.yield() }
        #expect(await controller.snapshot.unansweredPTTs == 0)
        #expect(await controller.snapshot.isTransmitting)
    }

    @Test("the squelch override is only asked for with firmware 19 or later", arguments: [17, 19] as [UInt16])
    func squelchOverride(version: UInt16) {
        var desired = DesiredStateController()
        desired.seed(
            FirmwareVersion(
                version: version,
                radioModuleStatus: .found,
                windowSize: 4096,
                moduleType: .sa818VHF,
                minRadioFreq: 134,
                maxRadioFreq: 174,
                features: []
            )
        )
        desired.setSquelchOpenOverride(true)
        #expect(desired.desired.flags.contains(.squelchOpenOverride) == (version >= 19))
    }

    @Test("a disconnect while HELLO is being handled stays a disconnect")
    func disconnectDuringHello() async {
        let transport = SlowTransport()
        let controller = RadioController(transport: transport, clock: ManualClock())
        await transport.whileAsked { await controller.disconnect() }
        await controller.connect()
        var simulator = RadioSimulator(scenario: .ble)
        transport.base.streams.deliver(simulator.connect(at: .zero))
        #expect(await eventually { await transport.wasAsked })
        for _ in 0..<500 { await Task.yield() }
        #expect(await controller.snapshot.status == .disconnected)
    }
}

/// Lets a test act while the controller asks the transport something.
private actor SlowTransport: RadioTransport {
    nonisolated let base = ScriptedTransport()
    private var action: (@Sendable () async -> Void)?
    private(set) var wasAsked = false

    nonisolated var incoming: AsyncStream<[UInt8]> { base.streams.incoming }
    nonisolated var states: AsyncStream<TransportState> { base.streams.states }

    func whileAsked(_ action: @escaping @Sendable () async -> Void) { self.action = action }
    func connect() async throws(TransportError) { try await base.connect() }
    func send(_ bytes: [UInt8]) async throws(TransportError) { try await base.send(bytes) }
    func disconnect() async { await base.disconnect() }

    var txAudioFramesPerPacket: Int {
        get async {
            await action?()
            wasAsked = true
            return 3
        }
    }
}
