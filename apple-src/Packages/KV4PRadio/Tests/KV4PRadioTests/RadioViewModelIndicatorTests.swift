import KV4PAPRS
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// The RX/TX and APRS indicators and the squelch button of the home screen (ADR-0090).
@MainActor
@Suite("Radio view model: indicators")
struct RadioViewModelIndicatorTests {
    @MainActor
    final class Setup {
        let simulator = Box<SimulatorTransport<ManualClock>>()
        let flashEnds = ManualClock()
        let model: RadioViewModel

        init() {
            let simulator = simulator
            let flashEnds = flashEnds
            model = RadioViewModel(
                makeController: { _, rxAudio in
                    let clock = ManualClock()
                    let transport = SimulatorTransport(simulator: RadioSimulator(scenario: .ble), clock: clock)
                    simulator.value = transport
                    return RadioController(
                        transport: transport,
                        clock: clock,
                        rxAudio: rxAudio,
                        microphone: FakeMicrophone()
                    )
                },
                serialDevices: { [] },
                aprsFlashSleep: { try await flashEnds.sleep(for: $0) }
            )
        }

        func connect() async {
            await model.connect()
            #expect(await RadioViewModelTests.eventually(model) { $0.isReady && $0.snapshot.isInSync })
        }

        /// Ends the flash, also one that a late frame starts again.
        func flashOver() async -> Bool {
            await eventually {
                flashEnds.advance(by: RadioViewModel.aprsFlash)
                return await model.aprsIndicator == .on
            }
        }

        func hear() async throws {
            let packet = try APRSParser.parse(tnc2: "N1CALL>APRS:>hello")
            await simulator.value?.hear(try packet.ax25Frame())
        }
    }

    @Test("grey without a radio and squelched, green with a signal, red while the radio transmits")
    func radio() async {
        let setup = Setup()
        #expect(setup.model.radioIndicator == .noRadio)
        #expect(setup.model.radioIndicator.title == "RX/TX")
        #expect(setup.model.radioIndicator.spoken == "No radio")
        await setup.connect()
        #expect(setup.model.radioIndicator == .idle)
        #expect(setup.model.radioIndicator.title == "RX/TX")
        #expect(setup.model.radioIndicator.spoken == "Squelched, no signal")
        await setup.simulator.value?.setCarrier(Carrier(rssi: 100))
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.radioIndicator == .rx })
        #expect(setup.model.radioIndicator.title == "RX")
        #expect(setup.model.radioIndicator.spoken == "Receiving")
        await setup.simulator.value?.setCarrier(nil)
        setup.model.callsign = "N0CALL"
        setup.model.frequencyText = "145.5"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.canTransmit && $0.snapshot.isInSync })
        await setup.model.pressPTT()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.radioIndicator == .tx })
        #expect(setup.model.radioIndicator.title == "TX")
        #expect(setup.model.radioIndicator.spoken == "Transmitting")
        #expect(!setup.model.canSelectVFO)
        #expect(!setup.model.canStepUpDown)
        await setup.model.releasePTT()
    }

    @Test("off without beacon and digipeating, on with either, and not there without APRS")
    func aprsState() {
        let model = Setup().model
        model.callsign = "N0CALL"
        #expect(model.aprsIndicator == .off)
        model.isBeaconEnabled = true
        #expect(model.aprsIndicator == .on)
        model.isListenOnly = true
        #expect(model.aprsIndicator == .off)
        model.isListenOnly = false
        model.isBeaconEnabled = false
        model.isDigipeatingEnabled = true
        #expect(model.aprsIndicator == .on)
        model.isAPRSEnabled = false
        #expect(model.aprsIndicator == nil)
        #expect(APRSIndicator.off.title == "APRS off")
        #expect(APRSIndicator.on.title == "APRS")
        #expect(APRSIndicator.flash.title == "APRS")
        #expect(APRSIndicator.off.spoken == "APRS beacon and digipeater off")
        #expect(APRSIndicator.on.spoken == "APRS beacon or digipeater on")
        #expect(APRSIndicator.flash.spoken == "APRS packet received or sent")
    }

    @Test("a packet received flashes it briefly while it is on, also the next one while it flashes")
    func flash() async throws {
        let setup = Setup()
        await setup.connect()
        setup.model.callsign = "N0CALL"
        try await setup.hear()
        #expect(await eventually { setup.flashEnds.sleeperCount == 1 })
        #expect(setup.model.aprsIndicator == .off)
        setup.flashEnds.advance(by: RadioViewModel.aprsFlash)
        setup.model.isDigipeatingEnabled = true
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.aprsIndicator == .on })
        try await setup.hear()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.aprsIndicator == .flash })
        try await setup.hear()
        #expect(await eventually { setup.flashEnds.sleeperCount >= 1 })
        #expect(await setup.flashOver())
    }

    @Test("a packet sent flashes it")
    func sent() async {
        let setup = Setup()
        await setup.connect()
        setup.model.callsign = "N0CALL"
        setup.model.isDigipeatingEnabled = true
        setup.model.frequencyText = "145.5"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.canTransmit && $0.snapshot.isInSync })
        #expect(setup.model.aprsIndicator == .on)
        setup.model.sendAPRSMessage(to: "N1CALL", text: "hi")
        #expect(setup.model.aprsIndicator == .flash)
    }

    @Test("the squelch button names the level, and only with a radio")
    func squelch() async {
        let setup = Setup()
        #expect(setup.model.squelchButtonTitle == "Squelch")
        await setup.connect()
        setup.model.changeSquelch(to: 5)
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.squelchButtonTitle == "Squelch 5" })
    }
}

@MainActor
@Suite("Radio view model: a packet goes out first")
struct RadioViewModelPacketWaitingTests {
    /// A ready snapshot with PTT held while a packet waits.
    static func snapshot(revision: Int, unanswered: Int = 0, isTransmitting: Bool = true) -> RadioSnapshot {
        var snapshot = ScriptedController.ready(revision)
        if isTransmitting {
            snapshot.desired.flags.insert(.pttRequested)
        }
        snapshot.isPacketWaiting = true
        snapshot.unansweredPTTs = unanswered
        return snapshot
    }

    @Test("PTT held meanwhile is shown as waiting, and why it ended")
    func waiting() async {
        let controller = ScriptedController()
        let model = RadioViewModel(makeController: { _, _ in controller }, serialDevices: { [] })
        await model.connect()
        controller.sent.yield(Self.snapshot(revision: 2))
        #expect(await RadioViewModelTests.eventually(model) { $0.radioIndicator == .waiting })
        #expect(model.statusText == "Sending a packet first. Wait before you speak.")
        #expect(RadioIndicator.waiting.title == "WAIT")
        #expect(RadioIndicator.waiting.spoken == "Sending a packet first, wait before you speak")
        controller.sent.yield(Self.snapshot(revision: 3, isTransmitting: false))
        #expect(
            await RadioViewModelTests.eventually(model) {
                $0.statusText == "Waiting to send a packet. Until then you hear its channel."
            }
        )
        controller.sent.yield(Self.snapshot(revision: 4, unanswered: 1, isTransmitting: false))
        #expect(await RadioViewModelTests.eventually(model) { $0.message != nil })
        #expect(model.message?.contains("free channel") == true)
    }
}
