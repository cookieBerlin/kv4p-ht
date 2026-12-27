import KV4PAudio
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PProtocol
@testable import KV4PRadio

/// PTT (hold or sticky), mic gain and TX messages of the radio screen (Android `MainActivity.handlePttPress`).
@MainActor
@Suite("Radio view model transmit")
struct RadioViewModelTransmitTests {
    @MainActor
    final class Setup {
        let microphone: FakeMicrophone
        let simulator = Box<SimulatorTransport<ManualClock>>()
        let model: RadioViewModel

        init(microphone: FakeMicrophone = FakeMicrophone()) {
            self.microphone = microphone
            let simulator = simulator
            model = RadioViewModel(
                makeController: { _, rxAudio in
                    let clock = ManualClock()
                    let transport = SimulatorTransport(simulator: RadioSimulator(scenario: .ble), clock: clock)
                    simulator.value = transport
                    return RadioController(transport: transport, clock: clock, rxAudio: rxAudio, microphone: microphone)
                },
                serialDevices: { [] }
            )
            model.callsign = "N0CALL"
        }

        /// Connected and tuned to `frequency`.
        func tuned(_ frequency: String = "146.52") async {
            await model.connect()
            #expect(await RadioViewModelTests.eventually(model) { $0.isReady && $0.snapshot.isInSync })
            model.frequencyText = frequency
            await model.applyFrequency()
            #expect(
                await RadioViewModelTests.eventually(model) {
                    $0.snapshot.isInSync && $0.snapshot.deviceState?.radio.freqTx == Float(frequency)
                }
            )
        }

        var deviceMode: DeviceMode? {
            get async { await simulator.value?.simulator.deviceState.mode }
        }
    }

    @Test("APRS says why it cannot send, in place of the line to write: listen-only or no callsign, then no connection")
    func aprsSendBlocked() async {
        let setup = Setup()
        let model = setup.model
        #expect(model.aprsSendBlockedText == "Connect the radio to send.")
        model.isListenOnly = true
        #expect(model.aprsSendBlockedText == "Listen only: this app does not transmit.")
        model.isListenOnly = false
        await setup.tuned()
        #expect(model.aprsSendBlockedText == nil)
        model.callsign = ""
        #expect(model.aprsSendBlockedText == "Set your callsign to transmit.")
    }

    @Test("the squelch stays as it is while transmitting")
    func squelchLocked() async {
        let setup = Setup()
        await setup.tuned()
        setup.model.changeSquelch(to: 2)
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.squelch == 2 })
        await setup.model.pressPTT()
        #expect(!setup.model.canChangeSquelch)
        setup.model.changeSquelch(to: 6)
        await Task.yield()
        #expect(setup.model.squelch == 2)
        await setup.model.releasePTT()
        // Once the radio reports that it no longer transmits.
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.canChangeSquelch })
    }

    @Test("holding PTT transmits until it is released")
    func hold() async {
        let setup = Setup()
        #expect(!setup.model.canTransmit)
        await setup.tuned()
        #expect(setup.model.canTransmit)
        await setup.model.pressPTT()
        #expect(setup.model.isTransmitting)
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isOnAir })
        #expect(await setup.deviceMode == .tx)
        await setup.model.releasePTT()
        #expect(!setup.model.isTransmitting)
        #expect(setup.microphone.stops == 1)
    }

    @Test("sticky PTT toggles with each press and ignores releases")
    func sticky() async {
        let setup = Setup()
        await setup.tuned()
        setup.model.isStickyPTT = true
        await setup.model.pressPTT()
        await setup.model.releasePTT()
        #expect(setup.model.isTransmitting)
        await setup.model.pressPTT()
        #expect(!setup.model.isTransmitting)
        #expect(setup.microphone.stops == 1)
    }

    @Test("outside the ham band PTT explains why it does not transmit")
    func outsideBand() async {
        let setup = Setup()
        await setup.tuned("150")
        #expect(!setup.model.canTransmit)
        await setup.model.pressPTT()
        #expect(setup.model.message == nil)  // `transmitBlockedText` is already on screen
        #expect(!setup.model.isTransmitting)
    }

    @Test("a microphone that does not start says so, without blaming the permission")
    func microphoneFails() async {
        let setup = Setup(microphone: FakeMicrophone(fails: true))
        await setup.tuned()
        await setup.model.pressPTT()
        #expect(setup.model.message == "The microphone could not be started. Press PTT again.")
    }

    @Test("PTT before connecting does nothing")
    func notConnected() async {
        let setup = Setup()
        await setup.model.pressPTT()
        await setup.model.releasePTT()
        #expect(setup.microphone.starts == 0)
        #expect(setup.model.message == nil)
    }

    @Test("the mic gain applies to the transmission")
    func micGain() async {
        let setup = Setup()
        #expect(setup.model.micGain == .none)
        await setup.tuned()
        setup.model.micGain = .high
        #expect(setup.model.micGain == .high)
        await setup.model.pressPTT()
        let samples = [Int16](repeating: 1000, count: KV4P.audioBlockSamples)
        setup.microphone.speak(samples)
        let simulator = setup.simulator
        #expect(await eventually { await simulator.value?.simulator.lastTransmittedAudio != nil })
        var encoder = TXAudioEncoder(gain: .high)
        #expect(await simulator.value?.simulator.lastTransmittedAudio == encoder.encode(samples).first)
    }

    @Test("TX errors are explained")
    func messages() {
        #expect(RadioViewModel.message(for: RadioError.notReady) == "The radio is not ready.")
        #expect(RadioViewModel.message(for: RadioError.frequencyOutOfRange(1)) == "The radio is not ready.")
        #expect(RadioViewModel.message(for: RadioError.busy) == "The radio is busy transmitting or scanning.")
        #expect(RadioViewModel.message(for: RadioError.invalidPacket) == "The packet cannot be sent.")
    }
}
