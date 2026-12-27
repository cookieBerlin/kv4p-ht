import Foundation
import KV4PAPRS
import KV4PProtocol
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// Where the position beacon goes (ADR-0085).
@MainActor
@Suite("Radio view model: beacon frequency")
struct RadioViewModelBeaconFrequencyTests {
    @MainActor
    final class Setup {
        let simulator = Box<SimulatorTransport<ManualClock>>()
        let time = TestTime()
        let store: MemorySettingsStore
        let model: RadioViewModel

        init(_ settings: AppSettings? = nil, scenario: Scenario = .ble) {
            let simulator = simulator
            let time = time
            store = MemorySettingsStore(settings)
            model = RadioViewModel(
                makeController: { _, rxAudio in
                    let clock = ManualClock()
                    let transport = SimulatorTransport(simulator: RadioSimulator(scenario: scenario), clock: clock)
                    simulator.value = transport
                    return RadioController(transport: transport, clock: clock, rxAudio: rxAudio)
                },
                serialDevices: { [] },
                location: FakeLocation(),
                settings: store,
                now: { time.ms },
                aprsTickInterval: .milliseconds(5)
            )
        }

        func connect(_ frequency: String) async {
            await model.connect()
            #expect(await RadioViewModelTests.eventually(model) { $0.isReady && $0.snapshot.isInSync })
            model.frequencyText = frequency
            await model.applyFrequency()
            #expect(await RadioViewModelTests.eventually(model) { $0.snapshot.isInSync })
            model.callsign = "N0CALL"
        }

        var channels: [Float] {
            get async {
                await (simulator.value?.simulator.transmittedPackets ?? []).compactMap { $0.channel?.freqTx }
            }
        }
    }

    static var uhf: Scenario {
        var scenario = Scenario.ble
        scenario.moduleType = .sa818UHF
        return scenario
    }

    @Test("without a choice a VHF radio beacons on 144.800 MHz, and stays on its channel")
    func standard() async {
        let setup = Setup()
        await setup.connect("145.5")
        #expect(setup.model.beaconChoice == .standard)
        #expect(setup.model.beaconDefaultText == "Default (144.8000 MHz)")
        #expect(setup.model.beaconFrequencyNote == nil)
        setup.model.isBeaconEnabled = true
        #expect(await eventually { await setup.channels == [144.8] })
        #expect(setup.model.snapshot.desired.freqTx == 145.5)
        #expect(setup.model.snapshot.desired.freqRx == 145.5)
    }

    @Test("the tuned channel can be chosen and warns")
    func tuned() async {
        let setup = Setup()
        await setup.connect("145.5")
        setup.model.beaconChoice = .tuned
        #expect(setup.model.beaconChoice == .tuned)
        #expect(setup.model.beaconFrequencyNote == "Beacons go out on the tuned channel, which may be a repeater.")
        setup.model.isBeaconEnabled = true
        #expect(await eventually { await setup.channels == [145.5] })
        #expect(setup.store.settings.isBeaconOnTunedChannel)
    }

    @Test("a chosen frequency stays, and the default can be chosen again")
    func fixed() async {
        let setup = Setup()
        await setup.connect("145.5")
        setup.model.beaconChoice = .fixed(144.39)
        #expect(setup.model.beaconChoice == .fixed(144.39))
        #expect(setup.model.beaconFrequency == 144.39)
        setup.model.isBeaconEnabled = true
        #expect(await eventually { await setup.channels == [144.39] })
        setup.model.beaconChoice = .standard
        #expect(setup.model.beaconFrequency == nil)
        #expect(!setup.model.isBeaconOnTunedChannel)
    }

    @Test("a UHF radio has no default: nothing goes out and the app says so, once")
    func uhfWithoutChoice() async {
        let setup = Setup(scenario: Self.uhf)
        await setup.connect("433.5")
        #expect(setup.model.beaconDefaultText == "Not set (off)")
        #expect(setup.model.beaconFrequencyNote == RadioViewModel.beaconFrequencyMissingText)
        setup.model.isBeaconEnabled = true
        #expect(
            await RadioViewModelTests.eventually(setup.model) {
                $0.message == RadioViewModel.beaconFrequencyMissingText
            }
        )
        #expect(setup.model.aprsIndicator == .off)
        setup.model.dismissNotice()
        setup.time.advance(by: 600_000)
        try? await Task.sleep(for: .milliseconds(30))
        #expect(setup.model.message == nil)
        #expect(await setup.channels.isEmpty)
        setup.model.beaconChoice = .fixed(432.5)
        setup.time.advance(by: 600_000)
        #expect(await eventually { await setup.channels == [432.5] })
    }

    @Test("a choice for the other band counts as none")
    func otherBand() async {
        let setup = Setup(scenario: Self.uhf)
        await setup.connect("433.5")
        setup.model.beaconChoice = .fixed(144.39)
        #expect(setup.model.beaconFrequencyNote == RadioViewModel.beaconFrequencyMissingText)
    }

    @Test("the choices are those of the module, all of them before a radio is known, and include the chosen one")
    func options() async {
        let setup = Setup(scenario: Self.uhf)
        setup.model.beaconChoice = .fixed(432.5)
        #expect(setup.model.beaconFrequencyNote == nil)
        setup.model.beaconChoice = .standard
        #expect(
            setup.model.beaconFrequencyOptions
                == AppSettings.beaconFrequencyOptions + AppSettings.uhfBeaconFrequencyOptions
        )
        await setup.connect("433.5")
        #expect(setup.model.beaconFrequencyOptions == [432.5, 432.575, 433.8, 439.1])
        setup.model.beaconChoice = .fixed(144.39)
        #expect(setup.model.beaconFrequencyOptions == [432.5, 432.575, 433.8, 439.1, 144.39])
    }

    @Test("a VHF radio offers the VHF frequencies")
    func vhfOptions() async {
        let setup = Setup()
        await setup.connect("145.5")
        #expect(setup.model.beaconFrequencyOptions == AppSettings.beaconFrequencyOptions)
    }

    @Test("the TX limits apply to the beacon frequency")
    func limits() async {
        var settings = AppSettings()
        settings.txLimits.max2m = 146
        settings.beaconFrequency = 147
        let setup = Setup(settings)
        await setup.connect("145.5")
        setup.model.isBeaconEnabled = true
        try? await Task.sleep(for: .milliseconds(40))
        #expect(await setup.channels.isEmpty)
    }

    @Test("listen only and no callsign send nothing")
    func blocked() async {
        let setup = Setup()
        await setup.connect("145.5")
        setup.model.isListenOnly = true
        setup.model.isBeaconEnabled = true
        try? await Task.sleep(for: .milliseconds(40))
        #expect(await setup.channels.isEmpty)
    }

    @Test("a beacon that is due waits while scanning")
    func waits() async {
        let setup = Setup()
        await setup.connect("145.5")
        await setup.model.toggleScan()
        setup.model.isBeaconEnabled = true
        try? await Task.sleep(for: .milliseconds(40))
        #expect(await setup.channels.isEmpty)
        await setup.model.toggleScan()
        #expect(await eventually { await setup.channels == [144.8] })
    }

    /// Settings as a version before this one stored them, with the beacon on the current frequency.
    static func former(beacon: Bool) -> MemorySettingsStore {
        MemorySettingsStore(data: Data(#"{"callsign":"N0CALL","isBeaconEnabled":\#(beacon)}"#.utf8))
    }

    @Test("who beacons without a choice is told once that the frequency changed")
    func notice() {
        let store = Self.former(beacon: true)
        let model = RadioViewModelSettingsTests.model(store)
        #expect(model.isBeaconNoticeDue)
        #expect(!store.settings.isBeaconNoticeSeen)
        model.dismissBeaconNotice()
        #expect(!model.isBeaconNoticeDue)
        #expect(!RadioViewModelSettingsTests.model(store).isBeaconNoticeDue)
    }

    @Test("no notice for a new installation, with the beacon off, or with a chosen frequency")
    func noNotice() {
        #expect(!RadioViewModelSettingsTests.model(MemorySettingsStore()).isBeaconNoticeDue)
        let off = Self.former(beacon: false)
        let model = RadioViewModelSettingsTests.model(off)
        #expect(!model.isBeaconNoticeDue)
        model.isBeaconEnabled = true
        #expect(!model.isBeaconNoticeDue)
        #expect(!RadioViewModelSettingsTests.model(off).isBeaconNoticeDue)
        let chosen = MemorySettingsStore(data: Data(#"{"isBeaconEnabled":true,"beaconFrequency":144.39}"#.utf8))
        #expect(!RadioViewModelSettingsTests.model(chosen).isBeaconNoticeDue)
    }
}
