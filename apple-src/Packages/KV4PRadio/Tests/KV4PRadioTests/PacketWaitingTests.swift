import KV4PAudio
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PProtocol
@testable import KV4PRadio

/// PTT and the access tone while a packet on another channel waits in the radio, which cannot key until it has gone
/// (`ax25TxLoop()` of the firmware).
@Suite("Radio controller, a packet goes out first")
struct PacketWaitingTests {
    static let frame: [UInt8] = Array(repeating: 0x41, count: 20)

    /// A ready radio on 146.52 MHz, whose reports the test gives.
    struct Setup {
        let clock = ManualClock()
        let transport = ScriptedTransport()
        let microphone: FakeMicrophone
        let controller: RadioController<ManualClock>
        var snapshots: AsyncStream<RadioSnapshot>.Iterator

        init(microphone: FakeMicrophone = FakeMicrophone()) async throws {
            self.microphone = microphone
            var simulator = RadioSimulator(scenario: .ble)
            controller = RadioController(transport: transport, clock: clock, microphone: microphone)
            snapshots = controller.snapshots.makeAsyncIterator()
            await controller.connect()
            transport.streams.deliver(simulator.connect(at: .zero))
            _ = try #require(await snapshots.next { $0.status == .ready })
            try await controller.tune(rx: 146.52, tx: 146.52)
        }

        /// A report of the radio, with or without `TX_ACTIVE`. `behind` states that the radio has not applied, as while
        /// it sends a packet and PTT waits.
        func report(transmitting: Bool, behind: UInt32 = 0) async {
            var radio = await controller.snapshot.desired
            radio.sequence -= behind
            radio.flags.remove(.txActive)
            if transmitting {
                radio.flags.insert(.txActive)
            }
            let state = DeviceState(radio: radio, radioModuleStatus: .found, mode: transmitting ? .tx : .rx)
            let revision = await controller.snapshot.revision
            transport.streams.deliver(DeviceFrameEncoder.deviceState(state))
            let controller = controller
            #expect(await eventually { await controller.snapshot.revision > revision })
        }

        /// Lets `duration` pass in steps.
        func pass(_ duration: Duration) async {
            for _ in 0..<Int(duration / .milliseconds(100)) {
                for _ in 0..<50 { await Task.yield() }
                clock.advance(by: .milliseconds(100))
            }
            for _ in 0..<200 { await Task.yield() }
        }
    }

    @Test("a packet on the tuned channel does not delay PTT")
    func tunedChannel() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 146.52)
        #expect(await !setup.controller.snapshot.isPacketWaiting)
    }

    @Test("PTT waits longer for the radio, and the packet's own transmission is not taken for it")
    func waits() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        #expect(await setup.controller.snapshot.isPacketWaiting)
        try await setup.controller.startTransmitting()
        await setup.pass(.seconds(5))
        #expect(await setup.controller.snapshot.isTransmitting)
        await setup.report(transmitting: true, behind: 1)
        #expect(await setup.controller.snapshot.isPacketWaiting)
        await setup.report(transmitting: false, behind: 1)
        #expect(await !setup.controller.snapshot.isPacketWaiting)
        await setup.report(transmitting: true)
        await setup.pass(.seconds(8))
        #expect(await setup.controller.snapshot.isTransmitting)
        #expect(await setup.controller.snapshot.unansweredPTTs == 0)
    }

    @Test("on a channel that stays busy PTT ends after 10 s, and says why")
    func busyChannel() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        try await setup.controller.startTransmitting()
        await setup.pass(.seconds(11))
        #expect(await !setup.controller.snapshot.isTransmitting)
        #expect(await setup.controller.snapshot.unansweredPTTs == 1)
        #expect(await setup.controller.snapshot.isPacketWaiting)
        #expect(setup.microphone.stops == 1)
    }

    @Test("the radio transmitting for PTT counts, also when the packet's report was lost or it was dropped")
    func lostReport() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        await setup.pass(.seconds(30))
        try await setup.controller.startTransmitting()
        await setup.report(transmitting: true)
        #expect(await !setup.controller.snapshot.isPacketWaiting)
        await setup.pass(.seconds(20))
        #expect(await setup.controller.snapshot.isTransmitting)
        #expect(await setup.controller.snapshot.unansweredPTTs == 0)
    }

    @Test("the access tone goes out although the packet's report was lost")
    func lostReportAccessTone() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        let controller = setup.controller
        let tone = Task { try await controller.sendAccessTone(AccessTone(frequency: 1750, lengthMs: 250, waitMs: 0)) }
        await setup.pass(.seconds(1))
        await setup.report(transmitting: true)
        await setup.pass(.seconds(12))
        #expect(try await tone.value == .finished)
    }

    @Test("the packet's transmission is not taken for PTT's while the microphone starts")
    func slowMicrophone() async throws {
        let setup = try await Setup(microphone: FakeMicrophone(holdsStart: true))
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        let controller = setup.controller
        let keying = Task { try await controller.startTransmitting() }
        #expect(await eventually { setup.microphone.starts == 1 })
        await setup.report(transmitting: true)
        await setup.report(transmitting: false)
        #expect(await !setup.controller.snapshot.isPacketWaiting)
        setup.microphone.release()
        try await keying.value
    }

    @Test("a packet the radio never sends no longer counts after 2 min")
    func dropped() async throws {
        let setup = try await Setup()
        let sleepers = setup.clock.sleeperCount
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        await setup.clock.waitForSleepers(sleepers + 1)  // the timer that forgets the packet
        await setup.pass(.seconds(121))
        #expect(await !setup.controller.snapshot.isPacketWaiting)
    }

    @Test("the access tone waits for the packet too")
    func accessTone() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        let controller = setup.controller
        let tone = Task {
            try await controller.sendAccessTone(AccessTone(frequency: 1750, lengthMs: 1000, waitMs: 200))
        }
        await setup.pass(.seconds(3))
        await setup.report(transmitting: true, behind: 1)
        await setup.pass(.seconds(8))
        #expect(try await tone.value == .radioNotTransmitting)
    }

    @Test("a disconnect forgets the packet")
    func disconnect() async throws {
        let setup = try await Setup()
        try await setup.controller.transmitAX25(Self.frame, frequency: 144.8)
        await setup.controller.disconnect()
        #expect(await !setup.controller.snapshot.isPacketWaiting)
    }
}
