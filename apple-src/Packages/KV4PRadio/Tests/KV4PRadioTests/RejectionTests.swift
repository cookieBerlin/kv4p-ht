import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PProtocol
@testable import KV4PRadio

@Suite("Radio controller, rejected settings")
struct RejectionTests {
    @Test("a rejection stays while the same settings are sent again")
    func rejectionStays() async throws {
        var simulator = RadioSimulator(scenario: .ble)
        let transport = ScriptedTransport()
        let controller = RadioController(transport: transport, clock: ManualClock())
        var snapshots = controller.snapshots.makeAsyncIterator()
        await controller.connect()
        transport.streams.deliver(simulator.connect(at: .zero))
        _ = try #require(await snapshots.next { $0.status == .ready })
        try await controller.tune(rx: 146.52, tx: 146.52)
        var radio = await controller.snapshot.desired
        radio.sequence -= 1
        let failed = DeviceState(radio: radio, radioModuleStatus: .found, mode: .rx, lastError: 1)
        transport.streams.deliver(DeviceFrameEncoder.deviceState(failed))
        _ = try #require(await snapshots.next { $0.isRejected })
        // The retry: the radio clears the error while it tries again.
        var trying = failed
        trying.lastError = 0
        trying.latestRssi = 10
        transport.streams.deliver(DeviceFrameEncoder.deviceState(trying))
        let retried = try #require(await snapshots.next { $0.deviceState?.latestRssi == 10 })
        #expect(retried.isRejected)
        // Something else is a new attempt.
        try await controller.tune(rx: 145.5, tx: 145.5)
        #expect(await !controller.snapshot.isRejected)
    }

    @Test("a new tune after a rejection is not rejected by the error of the one before")
    func newTune() async throws {
        var simulator = RadioSimulator(scenario: .ble)
        let transport = ScriptedTransport()
        let controller = RadioController(transport: transport, clock: ManualClock())
        var snapshots = controller.snapshots.makeAsyncIterator()
        await controller.connect()
        transport.streams.deliver(simulator.connect(at: .zero))
        _ = try #require(await snapshots.next { $0.status == .ready })
        try await controller.tune(rx: 146.52, tx: 146.52)
        var radio = await controller.snapshot.desired
        radio.sequence -= 1
        var report = DeviceState(radio: radio, radioModuleStatus: .found, mode: .rx, lastError: 1)
        transport.streams.deliver(DeviceFrameEncoder.deviceState(report))
        _ = try #require(await snapshots.next { $0.isRejected })
        try await controller.tune(rx: 145.5, tx: 145.5)
        #expect(await !controller.snapshot.isRejected)
        report.lastError = 0
        report.latestRssi = 10
        transport.streams.deliver(DeviceFrameEncoder.deviceState(report))
        let next = try #require(await snapshots.next { $0.deviceState?.latestRssi == 10 })
        #expect(!next.isRejected)
    }
}
