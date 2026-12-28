import KV4PAudio
import KV4PPersistence
import KV4PProtocol
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// The buttons of the radio and what they do (`RadioAudioService.handlePhysicalButtons`).
@MainActor
@Suite("Radio view model: physical buttons")
struct PhysicalButtonTests {
    @MainActor
    final class Setup {
        let simulator = Box<SimulatorTransport<ContinuousClock>>()
        let microphone = FakeMicrophone()
        let location = FakeLocation()
        let store: MemorySettingsStore
        let model: RadioViewModel

        init(
            settings: AppSettings = AppSettings(),
            firmware: UInt16 = 19,
            module: RFModuleType = .sa818VHF,
            held: (first: Bool, second: Bool) = (false, false),
            memories: SwiftDataMemoryRepository? = nil
        ) {
            let simulator = simulator
            let microphone = microphone
            store = MemorySettingsStore(settings)
            location.set(GeoPoint(latitude: 49, longitude: -72))
            var scenario = Scenario.ble
            scenario.firmwareVersion = firmware
            scenario.moduleType = module
            model = RadioViewModel(
                makeController: { _, rxAudio in
                    let clock = ContinuousClock()
                    var radio = RadioSimulator(scenario: scenario)
                    _ = radio.setPhysicalButtons(first: held.first, second: held.second, at: .zero)
                    let transport = SimulatorTransport(simulator: radio)
                    simulator.value = transport
                    return RadioController(transport: transport, clock: clock, rxAudio: rxAudio, microphone: microphone)
                },
                serialDevices: { [] },
                memories: memories,
                location: location,
                settings: store,
                aprsTickInterval: .milliseconds(5)
            )
        }

        func connect(callsign: String = "N0CALL") async {
            await model.connect()
            #expect(await RadioViewModelTests.eventually(model) { $0.isReady && $0.snapshot.isInSync })
            model.frequencyText = "144.8"
            await model.applyFrequency()
            #expect(await RadioViewModelTests.eventually(model) { $0.canTransmit && $0.snapshot.isInSync })
            model.callsign = callsign
        }

        func buttons(_ first: Bool, _ second: Bool = false) async {
            await simulator.value?.setPhysicalButtons(first: first, second: second)
        }

        var sent: Int {
            get async { await simulator.value?.simulator.transmittedPackets.count ?? 0 }
        }

        var mode: DeviceMode? {
            get async { await simulator.value?.simulator.deviceState.mode }
        }

        /// A while in which a button would have taken effect.
        func settle() async {
            try? await Task.sleep(for: .milliseconds(60))
        }
    }

    private func transmits(_ setup: Setup) async -> Bool {
        await eventually { await setup.mode == .tx }
    }

    private func receives(_ setup: Setup) async -> Bool {
        await eventually { await setup.mode == .rx }
    }

    @Test("both buttons are PTT without a choice, held to talk, also with sticky PTT")
    func pushToTalk() async {
        var settings = AppSettings()
        settings.isStickyPTT = true
        let setup = Setup(settings: settings)
        await setup.connect()
        #expect(setup.model.buttonAction1 == .ptt && setup.model.buttonAction2 == .ptt)
        await setup.buttons(true)
        #expect(await transmits(setup))
        await setup.buttons(false)
        #expect(await receives(setup))
        await setup.buttons(false, true)
        #expect(await transmits(setup))
        await setup.buttons(false)
        #expect(await receives(setup))
        #expect(await eventually { setup.microphone.stops == 2 })
    }

    @Test("a button passes the same gates as PTT")
    func gates() async {
        let setup = Setup()
        await setup.connect(callsign: "")
        await setup.buttons(true)
        await setup.settle()
        #expect(setup.microphone.starts == 0)
        await setup.buttons(false)
        setup.model.callsign = "N0CALL"
        setup.model.isListenOnly = true
        await setup.buttons(true)
        await setup.settle()
        #expect(setup.microphone.starts == 0)
    }

    @Test("a lost link ends the transmission")
    func lostLink() async {
        let setup = Setup()
        await setup.connect()
        await setup.buttons(true)
        #expect(await transmits(setup))
        await setup.simulator.value?.loseConnection()
        #expect(await RadioViewModelTests.eventually(setup.model) { !$0.isTransmitting })
        #expect(await eventually { setup.microphone.stops == 1 })
        await setup.model.disconnect()
    }

    @Test("connecting again at once after a lost link shows the new radio", arguments: [true, false])
    func reconnectAtOnce(byButton: Bool) async {
        for _ in 0..<10 {
            let setup = Setup()
            await setup.connect()
            if byButton {
                await setup.buttons(true)
            } else {
                await setup.model.pressPTT()
            }
            #expect(await transmits(setup))
            await setup.simulator.value?.loseConnection()
            #expect(await RadioViewModelTests.eventually(setup.model) { !$0.isReady })
            let release = Task { await setup.model.releasePTT() }
            await setup.model.connect()
            await release.value
            #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReady })
            await setup.model.disconnect()
        }
    }

    @Test("releasing a button leaves the PTT of the screen")
    func screenPTT() async {
        let setup = Setup()
        await setup.connect()
        await setup.model.pressPTT()
        #expect(await transmits(setup))
        await setup.buttons(true)
        await setup.buttons(false)
        await setup.settle()
        #expect(setup.model.isTransmitting)
        await setup.model.releasePTT()
    }

    @Test("a button pressed during the access tone counts again after its release")
    func duringTone() async {
        var settings = AppSettings()
        settings.accessToneHz = 1750
        let setup = Setup(settings: settings)
        await setup.connect()
        let tone = Task { await setup.model.pressAccessTone() }
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.snapshot.isSendingAccessTone })
        await setup.buttons(true)
        await setup.settle()
        await setup.model.releaseAccessTone()
        await tone.value
        #expect(await RadioViewModelTests.eventually(setup.model) { !$0.isTransmitting })
        await setup.buttons(true, true)
        await setup.settle()
        #expect(!setup.model.isTransmitting)
        await setup.buttons(false)
        await setup.buttons(true)
        #expect(await transmits(setup))
        await setup.buttons(false)
    }

    @Test("a button does not transmit during a scan")
    func scanning() async throws {
        let setup = Setup(memories: try SwiftDataMemoryRepository.inMemory())
        await setup.connect()
        await setup.model.save(ChannelMemory(name: "A", frequency: 145.5))
        await setup.model.toggleScan()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isScanning })
        await setup.buttons(true)
        await setup.settle()
        #expect(setup.microphone.starts == 0)
        #expect(setup.model.isScanning)
    }

    @Test("Open squelch holds the squelch open while the button is down, and sends nothing")
    func openSquelch() async {
        let setup = Setup()
        await setup.connect()
        setup.model.buttonAction1 = .openSquelch
        #expect(setup.store.settings.buttonAction1 == .openSquelch)
        await setup.buttons(true)
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReceiving })
        #expect(setup.model.snapshot.desired.flags.contains(.squelchOpenOverride))
        #expect(setup.microphone.starts == 0)
        await setup.buttons(false)
        #expect(await RadioViewModelTests.eventually(setup.model) { !$0.isReceiving })
        #expect(!setup.model.snapshot.desired.flags.contains(.squelchOpenOverride))
    }

    @Test("a new choice takes effect on a button that is down")
    func choiceWhileDown() async {
        let setup = Setup()
        await setup.connect()
        await setup.buttons(true)
        #expect(await transmits(setup))
        setup.model.buttonAction1 = .openSquelch
        #expect(await receives(setup))
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReceiving })
        await setup.buttons(false)
    }

    @Test("Beacon sends one beacon at each press")
    func beacon() async {
        var settings = AppSettings()
        settings.buttonAction2 = .beacon
        let setup = Setup(settings: settings)
        await setup.connect()
        await setup.buttons(false, true)
        #expect(await eventually { await setup.sent == 1 })
        #expect(setup.microphone.starts == 0)
        await setup.buttons(true, true)
        await setup.settle()
        #expect(await setup.sent == 1, "Still held, so no second beacon")
        await setup.buttons(false)
        await setup.settle()
        await setup.buttons(false, true)
        #expect(await eventually { await setup.sent == 2 })
    }

    @Test("Beacon says why nothing goes out")
    func beaconBlocked() async {
        var settings = AppSettings()
        settings.buttonAction1 = .beacon
        let setup = Setup(settings: settings)
        await setup.connect(callsign: "")
        func press() async {
            await setup.buttons(true)
            await setup.settle()
            await setup.buttons(false)
            await setup.settle()
        }
        await press()
        #expect(setup.model.message == "Set your callsign to beacon your position.")
        setup.model.callsign = "N0CALL"
        setup.model.isListenOnly = true
        await press()
        #expect(setup.model.message == "Listen only: this app does not transmit.")
        setup.model.isListenOnly = false
        setup.model.beaconChoiceVHF = .fixed(400)
        await press()
        #expect(setup.model.message == "The beacon frequency is outside your TX limits.")
        setup.model.isAPRSEnabled = false
        await press()
        #expect(setup.model.message == "APRS is off.")
        #expect(await setup.sent == 0)
    }

    @Test("Beacon goes to the tuned channel if chosen, and nowhere without a frequency or during a transmission")
    func beaconWhere() async {
        var settings = AppSettings()
        settings.buttonAction1 = .beacon
        settings.beaconChoiceVHF = .tuned
        let setup = Setup(settings: settings)
        await setup.connect()
        await setup.buttons(true)
        #expect(await eventually { await setup.sent == 1 })
        await setup.buttons(false)
        await setup.model.pressPTT()
        #expect(await transmits(setup))
        await setup.buttons(true)
        await setup.settle()
        await setup.buttons(false)
        await setup.model.releasePTT()
        #expect(await receives(setup))
        #expect(await setup.sent == 1)
    }

    @Test("Beacon without a beacon frequency says so")
    func noBeaconFrequency() async {
        var settings = AppSettings()
        settings.buttonAction1 = .beacon
        let setup = Setup(settings: settings, module: .sa818UHF)
        await setup.model.connect()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReady && $0.snapshot.isInSync })
        setup.model.callsign = "N0CALL"
        await setup.buttons(true)
        #expect(
            await RadioViewModelTests.eventually(setup.model) {
                $0.message?.hasPrefix("No beacon frequency") == true
            }
        )
        #expect(await setup.sent == 0)
    }

    @Test(
        "a button held when the radio becomes ready does nothing until it is released",
        arguments: ButtonAction.allCases
    )
    func heldAtConnect(action: ButtonAction) async {
        var settings = AppSettings()
        settings.callsign = "N0CALL"
        settings.buttonAction1 = action
        settings.buttonAction2 = action
        let setup = Setup(settings: settings, held: (true, true))
        await setup.connect()
        await setup.settle()
        await expectNothing(setup)
        await setup.buttons(false)
        await setup.settle()
        await setup.buttons(true)
        await expectEffect(of: action, setup)
        await setup.buttons(false)
    }

    @Test("a button held over a lost link does nothing after the reconnect", arguments: ButtonAction.allCases)
    func heldAtReconnect(action: ButtonAction) async {
        var settings = AppSettings()
        settings.callsign = "N0CALL"
        settings.buttonAction2 = action
        let setup = Setup(settings: settings, held: (false, true))
        await setup.connect()
        await setup.simulator.value?.loseConnection()
        #expect(await RadioViewModelTests.eventually(setup.model) { !$0.isReady })
        await setup.model.disconnect()
        await setup.connect()
        await setup.settle()
        await expectNothing(setup)
        await setup.buttons(false)
        await setup.settle()
        await setup.buttons(false, true)
        await expectEffect(of: action, setup)
        await setup.buttons(false)
    }

    @Test("a held button leaves the other one to work")
    func otherButton() async {
        let setup = Setup(held: (true, false))
        await setup.connect()
        await setup.buttons(true, true)
        #expect(await transmits(setup))
        await setup.buttons(true)
        #expect(await receives(setup))
    }

    private func expectNothing(_ setup: Setup) async {
        #expect(setup.microphone.starts == 0)
        #expect(await setup.sent == 0)
        #expect(!setup.model.snapshot.desired.flags.contains(.squelchOpenOverride))
    }

    private func expectEffect(of action: ButtonAction, _ setup: Setup) async {
        switch action {
        case .ptt: #expect(await transmits(setup))
        case .openSquelch: #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReceiving })
        case .beacon: #expect(await eventually { await setup.sent == 1 })
        }
    }

    @Test("the release of a refused button leaves a later transmission of the screen")
    func refused() async {
        let setup = Setup()
        await setup.connect()
        setup.model.frequencyText = "150"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { !$0.canTransmit && $0.snapshot.isInSync })
        await setup.buttons(true)
        await setup.settle()
        setup.model.frequencyText = "144.8"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.canTransmit && $0.snapshot.isInSync })
        await setup.model.pressPTT()
        #expect(await transmits(setup))
        await setup.buttons(false)
        await setup.settle()
        #expect(setup.model.isTransmitting)
        await setup.model.releasePTT()
    }

    @Test("only older firmware is told what its button cannot do")
    func note() async {
        let old = Setup(firmware: 17)
        #expect(old.model.physicalButtonNote == nil)
        await old.connect()
        #expect(
            old.model.physicalButtonNote
                == "Firmware 17 reports button 1 only, as PTT or Beacon. Button 2 and Open squelch need firmware 19."
        )
        let new = Setup()
        await new.connect()
        #expect(new.model.physicalButtonNote == nil)
        #expect(ButtonAction.allCases.map(\.title) == ["PTT", "Open squelch", "Beacon"])
    }
}
