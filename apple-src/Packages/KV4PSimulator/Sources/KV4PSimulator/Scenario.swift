import Foundation
import KV4PProtocol

/// Describes the simulated device and the faults it injects (ADR-0014 C).
public struct Scenario: Equatable, Sendable {
    public var firmwareVersion = Firmware.version
    public var radioModuleStatus = RadioModuleStatus.found
    public var moduleType = RFModuleType.sa818VHF
    /// MHz; `nil` for the default of the firmware.
    public var startFrequency: Float?
    /// The squelch of a new device, 0 as in the firmware.
    public var startSquelch: UInt8 = 0
    public var features: FirmwareFeatures = [.highLowPower, .esp32AFSK, .freeDV2400B]
    /// The board configuration (NVS) is missing; firmware 19 tells.
    public var isNVSMissing = false
    /// The crash summary that firmware 19 sends after `HELLO`; `nil` without a crash.
    public var crashReport: String?
    public var windowSize = Firmware.usbWindowSize
    /// Desired state stored in flash; `nil` for a new device.
    public var storedState: RadioState?
    /// A signal on the receive frequency from power-on; `nil` for an idle channel.
    public var carrier: Carrier?
    public var faults = Faults()

    public init() {}

    public static let uhf = Scenario().with { $0.moduleType = .sa818UHF }
    public static let ble = Scenario().with { $0.windowSize = Firmware.bleWindowSize }
    public static let noRadioModule = Scenario().with { $0.radioModuleStatus = .notFound }
    /// The nightly build of firmware 17 with the FreeDV modem, which earlier testers have flashed.
    public static let firmware17 = Scenario().with { $0.firmwareVersion = KV4P.minimumFirmwareVersion }
    public static let noRadioModule17 = firmware17.with { $0.radioModuleStatus = .notFound }
    /// A later firmware that happens to lack the FreeDV 2400B modem, which firmware 19 has.
    public static let noFreeDVModem = ble.with {
        $0.firmwareVersion = Firmware.version + 1
        $0.features.remove(.freeDV2400B)
    }
    /// The released firmware 17: Opus voice for the Android app, without the FreeDV bit (ADR-0084).
    public static let androidFirmware = ble.with {
        $0.firmwareVersion = KV4P.minimumFirmwareVersion
        $0.features.remove(.freeDV2400B)
    }

    /// The firmware behaves like 19 or later.
    var isFirmware19: Bool { firmwareVersion >= Firmware.firstNamedVersion }

    /// `formatDeviceName`; `nil` with firmware 17, which sends none.
    var deviceName: String? {
        isFirmware19 ? "kv4p-\(moduleType == .sa818UHF ? "uhf" : "vhf")-\(Firmware.deviceId)" : nil
    }

    /// The feature bits of `HELLO`.
    var reportedFeatures: FirmwareFeatures {
        guard isFirmware19 else { return features }
        return features.union(isNVSMissing ? [.nvsStatus, .nvsMissing] : .nvsStatus)
    }

    /// `moduleMinRadioFreq()` … `moduleMaxRadioFreq()`, MHz.
    var frequencyRange: ClosedRange<Float> { moduleType.frequencyRange }

    /// `moduleDefaultRadioFreq()`, MHz.
    var defaultFrequency: Float { startFrequency ?? (moduleType == .sa818UHF ? 435 : 144) }

    private func with(_ change: (inout Scenario) -> Void) -> Scenario {
        var scenario = self
        change(&scenario)
        return scenario
    }
}

/// A received signal: it opens the squelch and plays a tone (the squelch level is not simulated). A FreeDV 2400B
/// signal carries `voiceFrames`, which the modem decodes in FreeDV mode; analog, it still sounds like the tone.
public struct Carrier: Equatable, Sendable {
    public var toneHz: Int
    public var amplitude: Int16
    /// The level of the noise added to the tone; 0 for a clean signal.
    public var noiseAmplitude: Int16 = 0
    /// The tone is clipped, as in an overloaded receiver.
    public var isDistorted = false
    /// Raw SA818 RSSI, reported with `RSSI_ENABLED`.
    public var rssi: UInt8
    /// Codec2 1300 frames, repeated; empty for an analog signal.
    public var voiceFrames: [[UInt8]]

    public init(toneHz: Int = 1000, amplitude: Int16 = 8000, rssi: UInt8 = 100, voiceFrames: [[UInt8]] = []) {
        self.toneHz = toneHz
        self.amplitude = amplitude
        self.rssi = rssi
        self.voiceFrames = voiceFrames
    }

    /// How far an overload drives the tone beyond the level it is clipped to.
    private static let overdrive = 3.0

    /// A FreeDV 2400B signal: in FreeDV mode a voiced sound with rising pitch, analog the tone. The frames are the
    /// "voiced" vector of `tools/codec2-vectors`, which pins them.
    public static let freeDVVoice = Carrier(
        voiceFrames: [
            [0xF3, 0x9B, 0x06, 0x57, 0x5C, 0xDD, 0x20], [0xF2, 0xF4, 0x06, 0x57, 0x5C, 0xDD, 0x20],
            [0xF2, 0x56, 0x06, 0x57, 0x5C, 0xDD, 0x20], [0xF2, 0x13, 0x06, 0x47, 0x5D, 0xDD, 0x20],
            [0xF6, 0x31, 0x06, 0x47, 0x5C, 0xDD, 0x20], [0xF6, 0xD0, 0x06, 0x47, 0x5C, 0xDD, 0x20],
            [0xF6, 0xB0, 0x06, 0x47, 0x5C, 0xDD, 0x20], [0xF7, 0xB0, 0x06, 0x47, 0x5C, 0xDD, 0x20],
            [0xF7, 0xD0, 0x06, 0x47, 0x5C, 0xDD, 0x20], [0xF7, 0x30, 0x06, 0x47, 0x5C, 0xDD, 0x20],
            [0xF5, 0x10, 0x06, 0x47, 0x5C, 0xDD, 0x20], [0xF5, 0x50, 0x17, 0x47, 0x5D, 0xDD, 0x20],
            [0xF5, 0xF1, 0x17, 0x47, 0x5D, 0xDD, 0x20], [0xF4, 0x92, 0x17, 0x47, 0x5C, 0xDD, 0x20],
            [0xF4, 0xF5, 0x17, 0x47, 0x4D, 0xDD, 0x20], [0xF4, 0x7E, 0x17, 0x47, 0x4D, 0xDD, 0x20],
        ]
    )

    /// Sample `index` of the tone; `index` counts from 0 to `KV4P.audioSampleRate`, so the phase never drifts.
    func sample(_ index: Int) -> Int16 {
        let phase = 2 * Double.pi * Double(toneHz) * Double(index) / Double(KV4P.audioSampleRate)
        let level = Double(amplitude)
        let tone = level * sin(phase)
        return Int16((isDistorted ? min(max(tone * Self.overdrive, -level), level) : tone).rounded())
    }
}

/// Faults injected by a scenario.
public struct Faults: Equatable, Sendable {
    /// The device never sends `HELLO`, like firmware without the KV4P protocol.
    public var omitsHello = false
    /// Bytes sent before `HELLO`, e.g. boot log output on USB.
    public var garbageBeforeHello: [UInt8] = []
    /// The device never sends `WINDOW_UPDATE`.
    public var dropsWindowUpdates = false
    /// The SA818 answers at boot but not afterwards, so the next radio command stalls the firmware.
    public var radioModuleStopsResponding = false
    /// The channel of a packet stays busy, so that it waits in the radio.
    public var holdsPackets = false
    /// Over Bluetooth, the firmware offers no BLE service, so that the connection fails as with a real radio.
    public var hasNoBluetoothService = false

    public init() {}
}
