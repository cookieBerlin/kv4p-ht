import KV4PFlasher
import KV4PProtocol
import KV4PSimulator
import KV4PTestSupport
import KV4PTransport
import Synchronization
import Testing

@testable import KV4PRadio

/// A flasher that reports `events` and then fails with `error`, if any.
final class FakeFirmwareFlasher: FirmwareFlashing {
    private let flashed = Mutex<[String]>([])
    private let written = Mutex<[FirmwareImages]>([])
    private let events: [FlashEvent]
    private let error: FlashError?

    init(events: [FlashEvent] = [.connected, .progress(50), .progress(100)], error: FlashError? = nil) {
        self.events = events
        self.error = error
    }

    var paths: [String] { flashed.withLock { $0 } }
    var images: [FirmwareImages] { written.withLock { $0 } }

    func flash(
        _ images: FirmwareImages,
        serialPath: String,
        events report: @Sendable (FlashEvent) -> Void
    ) async throws(FlashError) {
        flashed.withLock { $0.append(serialPath) }
        written.withLock { $0.append(images) }
        events.forEach(report)
        if let error { throw error }
    }
}

/// `MainActivity.showVersionSnackbar` and `startFirmwareActivity`: firmware updates over USB (macOS).
@MainActor
@Suite("Radio view model firmware")
struct RadioViewModelFirmwareTests {
    static let path = RadioViewModelTests.serialDevice
    static let firmware = BundledFirmware(
        images: FirmwareImages(bootloader: [1], partitions: [2], bootApp0: [3], app: [9])
    )
    /// The firmware before the one the app requires.
    static let previousFirmware = firmware(KV4P.packagedFirmwareVersion - 1)

    static func firmware(_ version: UInt16) -> Scenario {
        var scenario = Scenario.ble
        scenario.firmwareVersion = version
        return scenario
    }

    static func model(_ scenario: Scenario = .ble, flasher: FakeFirmwareFlasher?) -> RadioViewModel {
        let model = RadioViewModel(
            makeController: { _, rxAudio in
                let clock = ManualClock()
                let transport = SimulatorTransport(simulator: RadioSimulator(scenario: scenario), clock: clock)
                return RadioController(transport: transport, clock: clock, rxAudio: rxAudio)
            },
            serialDevices: { [path] },
            firmware: flasher,
            bundledFirmware: flasher == nil ? nil : firmware
        )
        model.selectedConnection = .serial(path)
        return model
    }

    @Test("updates are offered for a USB radio when the app has a flasher and firmware")
    func offered() {
        #expect(!Self.model(flasher: nil).canUpdateFirmware)
        let empty = RadioViewModel(
            makeController: { _, rxAudio in RadioController(transport: SimulatorTransport(), rxAudio: rxAudio) },
            serialDevices: { [Self.path] },
            firmware: FakeFirmwareFlasher()
        )
        empty.selectedConnection = .serial(Self.path)
        #expect(!empty.canUpdateFirmware)
        let model = Self.model(flasher: FakeFirmwareFlasher())
        #expect(model.canUpdateFirmware)
        #expect(model.firmwareUpdate == .idle)
        model.selectedConnection = .bluetooth
        #expect(!model.canUpdateFirmware)
    }

    @Test("an update disconnects, flashes with progress and reconnects")
    func update() async {
        let flasher = FakeFirmwareFlasher()
        let model = Self.model(flasher: flasher)
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.isReady })
        var states: [RadioViewModel.FirmwareUpdate] = []
        let watcher = Task { @MainActor in
            while !Task.isCancelled {
                if states.last != model.firmwareUpdate { states.append(model.firmwareUpdate) }
                await Task.yield()
            }
        }
        await model.updateFirmware()
        #expect(flasher.paths == [Self.path])
        #expect(flasher.images == [Self.firmware.images])
        #expect(model.firmwareUpdate == .finished)
        #expect(await RadioViewModelTests.eventually(model) { $0.isReady })
        watcher.cancel()
        #expect(states.first == .idle)
        #expect(states.last == .finished)
        #expect(model.firmwareUpdate.isRunning == false)
        #expect(RadioViewModel.FirmwareUpdate.connecting.isRunning)
        #expect(RadioViewModel.FirmwareUpdate.flashing(percent: 5).isRunning)
    }

    @Test("a failed update stays in the status line until the next connection")
    func statusLine() async {
        let failing = Self.model(flasher: FakeFirmwareFlasher(error: .noAnswer))
        #expect(!failing.isStatusFailure)
        await failing.updateFirmware()
        #expect(failing.statusText == RadioViewModel.message(for: FlashError.noAnswer))
        #expect(failing.isStatusFailure)
        await failing.connect()
        #expect(failing.firmwareUpdate == .idle)
    }

    @Test("while the update runs, the status line shows its progress, also after a failed connection")
    func statusLineRunning() async {
        var scenario = Scenario.ble
        scenario.firmwareVersion = 16
        let model = Self.model(scenario, flasher: FakeFirmwareFlasher())
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.isStatusFailure })
        var texts: [String] = []
        var failures: [Bool] = []
        let watcher = Task { @MainActor in
            while !Task.isCancelled {
                if model.firmwareUpdate.isRunning {
                    texts.append(model.statusText)
                    failures.append(model.isStatusFailure)
                }
                await Task.yield()
            }
        }
        #expect(!model.statusText.isEmpty)
        await model.updateFirmware()
        watcher.cancel()
        #expect(texts.allSatisfy { $0 == "Starting the bootloader…" || $0.hasPrefix("Updating firmware… ") })
        #expect(failures.allSatisfy { !$0 })
        #expect(RadioViewModel.statusLine(for: .connecting) == "Starting the bootloader…")
        #expect(RadioViewModel.statusLine(for: .flashing(percent: 40)) == "Updating firmware… 40 %")
        #expect(RadioViewModel.statusLine(for: .idle) == nil)
        #expect(RadioViewModel.statusLine(for: .finished) == nil)
    }

    @Test("with a firmware problem, the Mac offers the way to the settings, and asks for USB if needed")
    func wayToSettings() async {
        let model = Self.model(Self.previousFirmware, flasher: FakeFirmwareFlasher())
        #expect(!model.offersFirmwareSettings)
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.offersFirmwareSettings })
        #expect(model.firmwareUpdateHint == nil)
        model.selectedConnection = .bluetooth
        #expect(model.firmwareUpdateHint == "Connect the radio by USB and choose it under Radio.")
        #expect(!model.isFirmwareSettingsRequested)
        model.requestFirmwareSettings()
        #expect(model.isFirmwareSettingsRequested)
        model.firmwareSettingsShown()
        #expect(!model.isFirmwareSettingsRequested)
        let phone = Self.model(Self.previousFirmware, flasher: nil)
        await phone.connect()
        #expect(await RadioViewModelTests.eventually(phone) { $0.needsFirmwareUpdateElsewhere })
        #expect(!phone.offersFirmwareSettings)
        #expect(phone.firmwareUpdateHint == nil)
    }

    @Test("a failed update says why and leaves the radio disconnected")
    func failed() async {
        let model = Self.model(flasher: FakeFirmwareFlasher(events: [.connected, .progress(40)], error: .noAnswer))
        await model.updateFirmware()
        #expect(model.firmwareUpdate == .failed(RadioViewModel.message(for: FlashError.noAnswer)))
        #expect(!model.isReady)
    }

    @Test("a radio with old or missing firmware is outdated")
    func outdated() async {
        var scenario = Scenario.ble
        scenario.firmwareVersion = 16
        let model = Self.model(scenario, flasher: FakeFirmwareFlasher())
        #expect(!model.isFirmwareOutdated)
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.isFirmwareOutdated })
        #expect(model.canUpdateFirmware)
        var missing = Scenario.ble
        missing.faults.omitsHello = true
        let silent = RadioViewModel(
            makeController: { _, rxAudio in
                let clock = ManualClock()
                let transport = SimulatorTransport(simulator: RadioSimulator(scenario: missing), clock: clock)
                let controller = RadioController(
                    transport: transport,
                    clock: clock,
                    helloTimeout: .zero,
                    rxAudio: rxAudio
                )
                return controller
            },
            serialDevices: { [Self.path] }
        )
        await silent.connect()
        #expect(await RadioViewModelTests.eventually(silent) { $0.isFirmwareOutdated })
    }

    @Test("a later firmware does not match either and can be flashed, as in Android")
    func later() async {
        let model = Self.model(Self.firmware(KV4P.packagedFirmwareVersion + 1), flasher: FakeFirmwareFlasher())
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.isFirmwareOutdated })
        #expect(model.statusText == RadioViewModel.message(for: .firmwareMismatch(KV4P.packagedFirmwareVersion + 1)))
        #expect(model.canUpdateFirmware)
        #expect(!model.needsFirmwareUpdateElsewhere)
    }

    @Test("without a flasher (iOS), outdated firmware and firmware without BLE point elsewhere")
    func elsewhere() async {
        var scenario = Scenario.ble
        scenario.firmwareVersion = 16
        let model = Self.model(scenario, flasher: nil)
        model.selectedConnection = .bluetooth
        #expect(!model.needsFirmwareUpdateElsewhere)
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.isFirmwareOutdated })
        #expect(model.needsFirmwareUpdateElsewhere)
        let flashing = Self.model(scenario, flasher: FakeFirmwareFlasher())
        await flashing.connect()
        #expect(await RadioViewModelTests.eventually(flashing) { $0.isFirmwareOutdated })
        #expect(!flashing.needsFirmwareUpdateElsewhere)
        #expect(
            FirmwareHelp.manualAddress
                == "https://github.com/cookieBerlin/kv4p-ht/blob/main/docs/apple/manual.md#firmware-updates"
        )
        #expect(FirmwareHelp.webFlasherAddress == "https://kv4p.com/firmware.html")
    }

    @Test(
        "flash errors explain what to do",
        arguments: [
            FlashError.noAnswer, .timeout(opcode: 2), .commandFailed(opcode: 3, error: 5), .stubNotStarted,
            .unsupportedChip(9), .verifyFailed(offset: 0x1000), .port(.connectionLost),
        ]
    )
    func messages(error: FlashError) {
        #expect(!RadioViewModel.message(for: error).isEmpty)
    }
}
