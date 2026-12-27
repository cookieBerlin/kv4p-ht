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
        // With no room left, the stall timer and the timer of the waiting frame start.
        let sleepers = setup.clock.sleeperCount
        setup.microphone.speak(Self.speech(10))
        await setup.clock.waitForSleepers(sleepers + 2)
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
}
