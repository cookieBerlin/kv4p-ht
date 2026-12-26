import Foundation
import KV4PAPRS
import KV4PAudio
import KV4PFlasher
import KV4PPersistence
import KV4PRadio
import KV4PSimulator
import KV4PTransport

/// Composition root: wires the OS adapters to the radio stack. All behaviour lives in the packages.
@MainActor
enum Composition {
    /// The simulated radio, which the settings configure.
    private static let simulator = SimulatorRadio(clock: ContinuousClock(), isOverBluetooth: isOverBluetoothOnly)

    /// iPhone and iPad reach a radio over Bluetooth only, so the simulator behaves like such a radio there.
    private static var isOverBluetoothOnly: Bool {
        #if os(iOS)
            true
        #else
            false
        #endif
    }

    /// The firmwares of the app's bundle, which only the Mac has (ADR-0049).
    private static let firmwareChoices = Bundle.main.resourceURL.map(FirmwareChoice.bundled(in:)) ?? []

    /// The log and crash data of this device (ADR-0059).
    private static let diagnosticsFolder = URL.applicationSupportDirectory.appending(path: "Diagnostics")
    private static let diagnostics = DiagnosticLog(
        store: LogFile(folder: diagnosticsFolder.appending(path: "Log")),
        now: RadioViewModel.systemTimeMs
    )
    private static var crashReports: MetricKitCrashReports?
    private static var cloudKitFailures: Task<Void, Never>?
    private static var notificationOpener: NotificationOpener?

    /// Started with this, the app shows placeholder content on the simulator and keeps nothing (ADR-0062).
    static let demoArgument = "-uitest-demo"
    private static let demoSuite = "uitest-demo"
    private static let isDemo = ProcessInfo.processInfo.arguments.contains(demoArgument)

    /// Where the views keep what they remember, such as the page shown last: in the demo mode the settings of its own,
    /// which start anew, so that each audit begins on the same page.
    static let viewDefaults = isDemo ? UserDefaults(suiteName: demoSuite) ?? .standard : .standard

    /// The UI tests' demo, `-uitest-small-demo`: with the lists of a day on air, their checks of a screen run
    /// out of the time XCTest gives them on a slow machine (ADR-0076).
    private static let isSmallDemo = ProcessInfo.processInfo.arguments.contains("-uitest-small-demo")

    /// The colour scheme of the demo mode, `-uitest-appearance light` or `dark`, so that `make screenshots` takes each
    /// screen in both; nil follows the system, as always outside the demo mode.
    static let demoAppearance = isDemo ? UserDefaults.standard.string(forKey: "uitest-appearance") : nil

    /// The signal the simulator receives in the demo mode, `-uitest-signal <0–13>`, so that the S-meter shows one on the
    /// screenshots; none without it.
    private static var demoSignal: SimulatedSignal? {
        UserDefaults.standard.string(forKey: "uitest-signal").flatMap(Int.init).flatMap(SimulatedSignal.init(rawValue:))
    }

    /// Frequencies show the decimal separator of the user's language (ADR-0064).
    private static var decimalSeparator: String { Locale.current.decimalSeparator ?? "." }

    static func makeViewModel() -> RadioViewModel {
        if isDemo {
            #if os(macOS)
                // Only for the screenshots, which set the colour scheme.
                if demoAppearance != nil { ScreenshotWindows.keepInFront() }
            #endif
            return makeDemoViewModel()
        }
        LaunchTrace.appCodeStarts()
        defer { LaunchTrace.appCodeEnds() }
        diagnostics.log(.info, .app, "Started: \(appVersion) on \(ProblemReport.Environment.current.system)")
        cloudKitFailures = CloudKitSyncEvents.logFailures(to: diagnostics)
        // Each part on its own, to see in the log which one holds up the first frame (LaunchTrace).
        let audioOutput = LaunchTrace.measure("audio output") { AVAudioEngineOutput(diagnostics: diagnostics) }
        let audioSession = LaunchTrace.measure("audio session") { Self.audioSession() }
        let otherAppsMute = LaunchTrace.measure("other apps") { Self.otherAppsMute() }
        let memories = LaunchTrace.measure("memories") { memoryRepository() }
        let location = LaunchTrace.measure("location") { CoreLocationProvider(diagnostics: diagnostics) }
        let backgroundLocation = LaunchTrace.measure("background location") { Self.backgroundLocation() }
        let internet = LaunchTrace.measure("APRS-IS") {
            APRSISClient(
                software: "kv4p-ht",
                version: appVersion,
                connector: NetworkLineConnector(),
                diagnostics: diagnostics
            )
        }
        let firmware = LaunchTrace.measure("firmware") { firmwareFlasher() }
        let aprsHistory = LaunchTrace.measure("APRS history") { Self.aprsHistory() }
        let settings = LaunchTrace.measure("settings") { settingsStore() }
        let syncedSettings = LaunchTrace.measure("synced settings") { UbiquitousSettingsStore() }
        let bluetoothScanner = LaunchTrace.measure("Bluetooth") { BLEScanner { CoreBluetoothCentral() } }
        let model = LaunchTrace.measure("view model") {
            RadioViewModel(
                makeController: {
                    RadioController(
                        transport: transport(for: $0),
                        rxAudio: $1,
                        microphone: AVAudioEngineInput(diagnostics: diagnostics),
                        diagnostics: diagnostics
                    )
                },
                serialDevices: serialDevices,
                audioOutput: audioOutput,
                audioSession: audioSession,
                listeningMicrophone: AVAudioEngineInput(diagnostics: diagnostics, isForListening: true),
                otherAppsMute: otherAppsMute,
                memories: memories,
                location: location,
                backgroundLocation: backgroundLocation,
                internet: internet,
                firmware: firmware,
                firmwareChoices: firmwareChoices,
                aprsHistory: aprsHistory,
                settings: settings,
                syncedSettings: syncedSettings,
                bluetoothScanner: bluetoothScanner,
                failureAlerts: PlatformFailureAlerts(diagnostics: diagnostics),
                messageNotifier: SystemMessageNotifier(diagnostics: diagnostics),
                sstvGallery: FileSSTVGallery(folder: URL.applicationSupportDirectory.appending(path: "SSTV")),
                sstvNotifier: SystemMessageNotifier(diagnostics: diagnostics),
                sstvTemplates: memories?.sstvTemplates,
                permissions: SystemPermissions(),
                diagnostics: diagnostics,
                crashReports: CrashReportStore(folder: diagnosticsFolder.appending(path: "Crashes")),
                simulator: simulator
            )
        }
        model.decimalSeparator = decimalSeparator
        crashReports = LaunchTrace.measure("crash reports") { MetricKitCrashReports(model: model) }
        notificationOpener = NotificationOpener(model: model)
        return model
    }

    /// The first frame is about to show: the log gets how long the start took (LaunchTrace). Not in the demo mode,
    /// which keeps no log.
    static func firstFrameShown() {
        guard !isDemo else { return }
        LaunchTrace.firstFrame { diagnostics.log(.info, .app, $0) }
    }

    /// iOS shares the audio hardware between apps through a session; macOS has none.
    private static func audioSession() -> (any AudioSession)? {
        #if os(iOS)
            AVAudioSessionAdapter(diagnostics: diagnostics)
        #else
            nil
        #endif
    }

    /// Only iOS limits the location in the background.
    private static func backgroundLocation() -> (any BackgroundLocationKeeping)? {
        #if os(iOS)
            CoreLocationBackgroundSession()
        #else
            nil
        #endif
    }

    /// The Mac has no session, but a tap can silence other apps.
    private static func otherAppsMute() -> (any OtherAudioSwitching)? {
        #if os(macOS)
            CoreAudioOtherAppsMute(diagnostics: diagnostics)
        #else
            nil
        #endif
    }

    /// The app settings in the user defaults; the callsign, kept on its own before, moves into them once.
    private static func settingsStore() -> any SettingsStore {
        let store = UserDefaultsSettingsStore()
        if store.load() == nil, let callsign = UserDefaults.standard.string(forKey: "aprsCallsign") {
            var settings = AppSettings()
            settings.callsign = callsign
            if let data = try? settings.encoded() { store.save(data) }
        }
        return store
    }

    /// `CFBundleShortVersionString`, sent in the APRS-IS login.
    private static var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "unknown"
    }

    /// For the accessibility audit: the simulator, stores in memory only (the SSTV images in a temporary folder), settings of their own that start anew, no
    /// iCloud, no notifications and no permission asked, so that nothing in it depends on the device.
    private static func makeDemoViewModel() -> RadioViewModel {
        let defaults = viewDefaults
        defaults.removePersistentDomain(forName: demoSuite)
        var settings = AppSettings()
        settings.callsign = "N0CALL"
        settings.isSimulatorChosen = true
        settings.isSettingsSyncEnabled = false
        settings.notifiesAboutMessages = false
        // It connects below, once the demo content is there.
        settings.connectsAtStart = false
        let store = UserDefaultsSettingsStore(defaults: defaults)
        if let data = try? settings.encoded() { store.save(data) }
        // The SSTV images of the demo, anew at each start.
        let sstvFolder = FileManager.default.temporaryDirectory.appending(path: demoSuite + "-sstv")
        try? FileManager.default.removeItem(at: sstvFolder)
        let memories = try? SwiftDataMemoryRepository.inMemory()
        let model = RadioViewModel(
            makeController: { _, rxAudio in RadioController(transport: simulator.makeTransport(), rxAudio: rxAudio) },
            serialDevices: { [] },
            memories: memories,
            aprsHistory: try? SwiftDataAPRSHistory.inMemory(),
            settings: store,
            sstvGallery: FileSSTVGallery(folder: sstvFolder),
            sstvTemplates: memories?.sstvTemplates,
            simulator: simulator
        )
        model.decimalSeparator = decimalSeparator
        Task {
            await model.loadDemoContent(small: isSmallDemo)
            await model.connect()
            model.simulatedSignal = demoSignal
        }
        return model
    }

    /// The memories live in the app's Application Support folder; without it the app runs without memories. They sync
    /// if the user wants that at this start (ADR-0052); if the store does not open with iCloud, it does without.
    private static func memoryRepository() -> SwiftDataMemoryRepository? {
        let folder = URL.applicationSupportDirectory
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let url = folder.appending(path: "Memories.store")
        let syncs = AppSettings(data: UserDefaultsSettingsStore().load()).isSettingsSyncEnabled
        do {
            return try SwiftDataMemoryRepository(storeURL: url, syncs: syncs)
        } catch {
            diagnostics.log(.error, .storage, "Memories with sync: \(DiagnosticLog.describe(error))")
        }
        do {
            return try SwiftDataMemoryRepository(storeURL: url, syncs: false)
        } catch {
            diagnostics.log(.error, .storage, "Memories: \(DiagnosticLog.describe(error))")
            return nil
        }
    }

    /// The APRS packets, in a store of their own that never syncs (ADR-0057).
    private static func aprsHistory() -> (any APRSHistoryStoring)? {
        let folder = URL.applicationSupportDirectory
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        do {
            return try SwiftDataAPRSHistory.inFolder(folder)
        } catch {
            diagnostics.log(.error, .storage, "APRS history: \(DiagnosticLog.describe(error))")
            return nil
        }
    }

    private static func transport(for connection: RadioViewModel.Connection) -> any RadioTransport {
        switch connection {
        case .bluetooth:
            return BLETransport(central: CoreBluetoothCentral(diagnostics: diagnostics))
        case .bluetoothDevice(let device):
            return BLETransport(central: CoreBluetoothCentral(diagnostics: diagnostics), peripheral: device.id)
        case .serial(let path):
            return serialTransport(path)
        case .simulator:
            return simulator.makeTransport()
        }
    }

    #if os(macOS)
        /// Flashing keeps the Mac awake.
        private static func firmwareFlasher() -> (any FirmwareFlashing)? {
            guard !firmwareChoices.isEmpty else {
                diagnostics.log(.error, .firmware, "The app has no firmware to offer")
                return nil
            }
            guard let stub = try? FlasherStub.esp32() else {
                diagnostics.log(.error, .firmware, "The flasher stub could not be read")
                return nil
            }
            let flasher = FirmwareFlasher(stub: stub, clock: ContinuousClock()) {
                SerialBootloaderPort(port: POSIXSerialPort(path: $0), clock: ContinuousClock())
            }
            return AwakeFirmwareFlasher(flasher: flasher)
        }

        /// The radio restarts on connect so that it sends HELLO.
        private static func serialTransport(_ path: String) -> any RadioTransport {
            SerialTransport(port: POSIXSerialPort(path: path), resetOnConnect: true)
        }

        private static func serialDevices() -> [String] {
            POSIXSerialPort.devices()
        }
    #else
        private static func firmwareFlasher() -> (any FirmwareFlashing)? {
            nil
        }

        private static func serialTransport(_ path: String) -> any RadioTransport {
            SimulatorTransport()
        }

        private static func serialDevices() -> [String] {
            []
        }
    #endif
}

/// Keeps the Mac from sleeping while the firmware is written.
private struct AwakeFirmwareFlasher: FirmwareFlashing {
    let flasher: any FirmwareFlashing

    func flash(
        _ images: FirmwareImages,
        serialPath: String,
        events: @Sendable (FlashEvent) -> Void
    ) async throws(FlashError) {
        let activity = ProcessInfo.processInfo.beginActivity(
            options: [.userInitiated, .idleSystemSleepDisabled],
            reason: "Updating the radio's firmware"
        )
        defer { ProcessInfo.processInfo.endActivity(activity) }
        try await flasher.flash(images, serialPath: serialPath, events: events)
    }
}
