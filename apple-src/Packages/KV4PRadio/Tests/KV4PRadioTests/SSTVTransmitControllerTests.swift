import Foundation
import KV4PAudio
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PProtocol
@testable import KV4PRadio

/// Sending an SSTV image in place of the microphone, as the access tone goes out (ADR-0063, roadmap 6.2b).
@Suite("Radio controller SSTV")
struct SSTVTransmitControllerTests {
    typealias Setup = AccessToneControllerTests.Setup

    /// `seconds` of a loud 1900 Hz tone.
    static func signal(seconds: Double) -> [Int16] {
        let count = Int(seconds * Double(KV4P.audioSampleRate))
        return GeneratedSignal.samples(
            (0..<count).map { Float(sin(2 * .pi * 1900 * Double($0) / Double(KV4P.audioSampleRate))) }
        )
    }

    static func isLoud(_ block: [Int16]) -> Bool { (block.map { abs(Int($0)) }.max() ?? 0) > 4000 }

    /// A window that does not run out, as the tests send no WINDOW_UPDATE.
    static var scenario: Scenario {
        var scenario = Scenario.ble
        scenario.windowSize = 1 << 24
        return scenario
    }

    @Test("sends the image once the radio transmits, shows how far it got, then stops by itself")
    func sends() async throws {
        var setup = Setup(scenario: Self.scenario)
        try await setup.ready()
        let controller = setup.controller
        let signal = Self.signal(seconds: 2)
        let task = Task { try await controller.sendSSTV(signal) }
        let started = try #require(await setup.snapshots.next { $0.sstvProgress != nil })
        #expect(started.sstvProgress == 0 && started.isTransmitting && !started.isSendingAccessTone)
        await setup.clock.waitForSleepers(1)
        setup.reportOnAir()
        #expect(try await setup.run(until: task) == .finished)
        // The snapshots wait in their stream: those of the transmission, up to its end.
        var progress: [Double] = []
        while let snapshot = await setup.snapshots.next(), let value = snapshot.sstvProgress {
            progress.append(value)
        }
        #expect(progress.contains { $0 > 0.4 && $0 < 0.6 })
        #expect(progress == progress.sorted())

        let blocks = signal.count / KV4P.audioBlockSamples
        let sender = setup
        #expect(await eventually { sender.sentAudio.count(where: Self.isLoud) >= blocks - 2 })
        let snapshot = await controller.snapshot
        #expect(snapshot.sstvProgress == nil && !snapshot.isTransmitting)
        #expect(setup.microphone.starts == 0)
    }

    @Test("it is not played on the device, and the microphone gain does not raise its level")
    func level() async throws {
        var setup = Setup(scenario: Self.scenario)
        try await setup.ready()
        await setup.controller.setMicGain(.high)
        let controller = setup.controller
        let task = Task { try await controller.sendSSTV(Self.signal(seconds: 0.5)) }
        await setup.clock.waitForSleepers(1)
        setup.reportOnAir()
        _ = try await setup.run(until: task)
        let sender = setup
        #expect(await eventually { sender.sentAudio.contains(where: Self.isLoud) })
        let peak = setup.sentAudio.flatMap { $0 }.map { abs(Int($0)) }.max() ?? 0
        #expect(peak < 20000)
        // Up to a marker of the test, the sink heard no tone.
        setup.sink.receive(block: [42])
        var heard: [RecordingSink.Event] = []
        for await event in setup.sink.events {
            if event == .block([42]) { break }
            heard.append(event)
        }
        #expect(!heard.contains { if case .tone = $0 { true } else { false } })
    }

    @Test("the app's own time limit does not end it, only its end does")
    func longerThanTheLimit() async throws {
        var setup = Setup(scenario: Self.scenario)
        try await setup.ready()
        let controller = setup.controller
        let seconds = Double(RadioController<ManualClock>.runawayTXTimeout.components.seconds) + 7
        let task = Task { try await controller.sendSSTV(Self.signal(seconds: seconds)) }
        await setup.clock.waitForSleepers(1)
        setup.reportOnAir()
        #expect(try await setup.run(until: task) == .finished)
    }

    @Test("stopping ends it at once and says so")
    func stops() async throws {
        var setup = Setup()
        try await setup.ready()
        let controller = setup.controller
        let task = Task { try await controller.sendSSTV(Self.signal(seconds: 5)) }
        _ = try #require(await setup.snapshots.next { $0.sstvProgress != nil })
        await setup.clock.waitForSleepers(1)
        setup.reportOnAir()
        setup.clock.advance(by: AccessToneControllerTests.blockPeriod * 4)
        await setup.clock.waitForSleepers(1)
        await controller.stopTransmitting()
        setup.clock.advance(by: AccessToneControllerTests.blockPeriod)
        #expect(try await task.value == .stopped)
        let snapshot = await controller.snapshot
        #expect(snapshot.sstvProgress == nil && !snapshot.isTransmitting)
    }

    @Test("without a report from the radio within 2 s, nothing goes out")
    func notOnAir() async throws {
        var setup = Setup()
        try await setup.ready()
        let controller = setup.controller
        let task = Task { try await controller.sendSSTV(Self.signal(seconds: 1)) }
        await setup.clock.waitForSleepers(1)
        setup.clock.advance(by: .milliseconds(2100))
        #expect(try await task.value == .radioNotTransmitting)
        #expect(!setup.sentAudio.contains(where: Self.isLoud))
        #expect(await controller.snapshot.sstvProgress == nil)
    }

    @Test("it needs a ready radio, a free transmitter, analog voice and an allowed frequency")
    func guards() async throws {
        let signal = Self.signal(seconds: 0.1)
        let waiting = RadioController(transport: ScriptedTransport(), clock: ManualClock())
        await #expect(throws: RadioError.notReady) { try await waiting.sendSSTV(signal) }

        var setup = Setup()
        try await setup.ready()
        var limits = TXLimits()
        limits.max2m = 146
        await setup.controller.setTXLimits(limits)
        await #expect(throws: RadioError.transmitNotAllowed) { try await setup.controller.sendSSTV(signal) }
        await setup.controller.setTXLimits(TXLimits())
        try await setup.controller.startTransmitting()
        await #expect(throws: RadioError.busy) { try await setup.controller.sendSSTV(signal) }
        await setup.controller.stopTransmitting()

        var digital = Setup()
        try await digital.ready()
        await digital.controller.update { $0.setFreeDV(true) }
        await #expect(throws: RadioError.busy) { try await digital.controller.sendSSTV(signal) }
    }
}
