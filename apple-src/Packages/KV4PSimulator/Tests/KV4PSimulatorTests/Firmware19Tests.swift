import KV4PProtocol
import Testing

@testable import KV4PSimulator

/// What firmware 19 does differently from 17.
@Suite("Simulator firmware 19")
struct Firmware19Tests {
    static let block = [UInt8](repeating: 0x11, count: 128)

    func hello(_ simulator: inout RadioSimulator) throws -> Hello {
        guard case .hello(let hello) = try #require(try events(simulator.connect(at: .zero)).first) else {
            throw NoHello()
        }
        return hello
    }

    struct NoHello: Error {}

    @Test("HELLO carries the version, the name and the board configuration status")
    func helloName() throws {
        var vhf = RadioSimulator()
        let named = try hello(&vhf)
        #expect(named.version.version == 19)
        #expect(named.name == "kv4p-vhf-5D1234")
        #expect(named.version.features.contains(.nvsStatus))
        #expect(!named.version.features.contains(.nvsMissing))
        var uhf = RadioSimulator(scenario: .uhf)
        #expect(try hello(&uhf).name == "kv4p-uhf-5D1234")
        var scenario = Scenario()
        scenario.isNVSMissing = true
        var missing = RadioSimulator(scenario: scenario)
        #expect(try hello(&missing).version.features.isSuperset(of: [.nvsStatus, .nvsMissing]))
    }

    @Test("firmware 17 has no name and no status of the board configuration")
    func firmware17() throws {
        var simulator = RadioSimulator(scenario: .firmware17)
        let old = try hello(&simulator)
        #expect(old.version.version == 17)
        #expect(old.name == nil)
        #expect(!old.version.features.contains(.nvsStatus))
    }

    @Test("a stored crash report follows HELLO")
    func crashReport() throws {
        var scenario = Scenario()
        scenario.crashReport = "Reset reason: Exception/panic"
        var simulator = RadioSimulator(scenario: scenario)
        var parser = KISSParser()
        let frames = parser.process(simulator.connect(at: .zero))
        #expect(frames.count == 2)
        #expect(frames.last == .command(.debugCrashDump, payload: Array("Reset reason: Exception/panic".utf8)))
        scenario.firmwareVersion = 17
        var old = RadioSimulator(scenario: scenario)
        #expect(try events(old.connect(at: .zero)).count == 1)
    }

    @Test("the applied sequence follows only once the radio module took the configuration")
    func appliedSequence() throws {
        var scenario = Scenario()
        scenario.faults.radioModuleStopsResponding = true
        var simulator = RadioSimulator(scenario: scenario)
        _ = simulator.connect(at: .zero)
        let frame = FrameEncoder.desiredState(desiredState(sequence: 1, flags: [.pttRequested, .txAllowed]))
        let state = try #require(try events(simulator.receive(frame, at: .ms(10))).states.last)
        #expect(state.radio.sequence == 0)
        #expect(state.lastError == 1)
        #expect(state.mode == .stopped)
        #expect(!simulator.isStalled)
        // The same sequence is accepted again, so a resend retries.
        #expect(try events(simulator.receive(frame, at: .ms(20))).states.last?.radio.sequence == 0)
    }

    @Test("without a radio module nothing stalls, and the configuration fails")
    func noRadioModule() throws {
        var simulator = RadioSimulator(scenario: .noRadioModule)
        let hello = try hello(&simulator)
        #expect(hello.deviceState.lastError == 1)
        let frame = FrameEncoder.desiredState(desiredState(sequence: 1))
        let state = try #require(try events(simulator.receive(frame, at: .ms(10))).states.last)
        #expect(state.radio.sequence == 0)
        #expect(state.lastError == 1)
        #expect(!simulator.isStalled)
    }

    @Test("after the watchdog, PTT is gone and the applied sequence stays behind until the next state")
    func watchdog() throws {
        var simulator = RadioSimulator()
        _ = simulator.connect(at: .zero)
        let flags: StateFlags = [.pttRequested, .txAllowed, .rxAudioOpen]
        _ = simulator.receive(FrameEncoder.desiredState(desiredState(sequence: 1, flags: flags)), at: .ms(10))
        #expect(try events(simulator.advance(to: .ms(1565))).states.allSatisfy { $0.mode == .tx })
        let state = try #require(try events(simulator.advance(to: .ms(1566))).states.last)
        #expect(state.mode == .rx)
        #expect(state.radio.sequence == 1)
        #expect(!state.radio.flags.contains(.pttRequested))
        let next = FrameEncoder.desiredState(desiredState(sequence: 2, freq: 145.5))
        #expect(try events(simulator.receive(next, at: .ms(1600))).states.last?.radio.sequence == 2)
    }

    @Test("TX audio comes in whole blocks, several in one frame")
    func txAudio() {
        var simulator = RadioSimulator()
        _ = simulator.connect(at: .zero)
        let state = desiredState(sequence: 1, flags: [.pttRequested, .txAllowed])
        _ = simulator.receive(FrameEncoder.desiredState(state), at: .ms(10))
        _ = simulator.receive(FrameEncoder.txAudio(Self.block + Self.block + Self.block), at: .ms(20))
        #expect(simulator.transmittedAudioBlocks == 3)
        #expect(simulator.lastTransmittedAudio?.count == 384)
        for malformed in [[], Array(Self.block.dropLast()), Self.block + [0]] {
            _ = simulator.receive(FrameEncoder.txAudio(malformed), at: .ms(30))
        }
        #expect(simulator.transmittedAudioBlocks == 3)
    }

    @Test("the squelch override keeps the squelch open for the session that asks")
    func squelchOverride() throws {
        var scenario = Scenario()
        scenario.startSquelch = 8
        var simulator = RadioSimulator(scenario: scenario)
        _ = simulator.connect(at: .zero)
        _ = simulator.setCarrier(Carrier(rssi: 0), at: .ms(5))
        var state = desiredState(sequence: 1, flags: [.rxAudioOpen, .squelchOpenOverride])
        state.squelch = 8
        let report = try events(simulator.receive(FrameEncoder.desiredState(state), at: .ms(10))).states.last
        #expect(report?.radio.flags.contains(.squelched) == false)
        #expect(report?.radio.flags.contains(.squelchOpenOverride) == true)
        let blocks = try events(simulator.advance(to: .ms(100))).audioBlocks
        #expect(blocks.contains { $0 != blocks.first })
        _ = simulator.disconnect(at: .ms(200))
        #expect(simulator.deviceState.radio.flags.contains(.squelched))
    }

    @Test("the physical buttons are reported as they change; firmware 17 has one", arguments: [17, 19] as [UInt16])
    func buttons(firmware: UInt16) throws {
        var scenario = Scenario.ble
        scenario.firmwareVersion = firmware
        var simulator = RadioSimulator(scenario: scenario)
        _ = simulator.connect(at: .zero)
        _ = simulator.receive(FrameEncoder.desiredState(desiredState(sequence: 1)), at: .ms(1))
        let down = try events(simulator.setPhysicalButtons(first: true, second: true, at: .ms(5))).states.last
        #expect(down?.radio.flags.contains(.physicalPTTDown) == true)
        #expect(down?.radio.flags.contains(.physicalPTT2Down) == (firmware == 19))
        #expect(try events(simulator.setPhysicalButtons(first: true, second: true, at: .ms(6))).states.isEmpty)
        let up = try events(simulator.setPhysicalButtons(first: false, second: false, at: .ms(7))).states.last
        #expect(up?.radio.flags.intersection([.physicalPTTDown, .physicalPTT2Down]).isEmpty == true)
    }

    @Test("firmware 17 does not know the squelch override")
    func squelchOverride17() throws {
        var scenario = Scenario.firmware17
        scenario.startSquelch = 8
        var simulator = RadioSimulator(scenario: scenario)
        _ = simulator.connect(at: .zero)
        var state = desiredState(sequence: 1, flags: [.rxAudioOpen, .squelchOpenOverride])
        state.squelch = 8
        let report = try events(simulator.receive(FrameEncoder.desiredState(state), at: .ms(10))).states.last
        #expect(report?.radio.flags.contains(.squelched) == true)
        #expect(report?.radio.flags.contains(.squelchOpenOverride) == false)
    }
}
