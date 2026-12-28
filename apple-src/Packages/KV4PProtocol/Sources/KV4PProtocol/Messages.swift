/// Radio configuration shared by `HostDesiredState` and `DeviceState` (22 bytes).
///
/// Specification: `docs/apple/03-protocol-spec.md` §4.1.
public struct RadioState: Equatable, Sendable {
    public static let byteCount = 22

    /// Host: incremented for each new desired state. Device: the applied sequence.
    public var sequence: UInt32
    public var memoryId: Int32
    public var flags: StateFlags
    /// `0x00` = 12.5 kHz, `0x01` = 25 kHz.
    public var bandwidth: UInt8
    /// MHz.
    public var freqTx: Float
    /// MHz.
    public var freqRx: Float
    /// SA818 tone index, 0 = none.
    public var ctcssTx: UInt8
    /// 0…8.
    public var squelch: UInt8
    /// SA818 tone index, 0 = none.
    public var ctcssRx: UInt8

    public init(
        sequence: UInt32 = 0,
        memoryId: Int32 = 0,
        flags: StateFlags = [],
        bandwidth: UInt8 = 0,
        freqTx: Float = 0,
        freqRx: Float = 0,
        ctcssTx: UInt8 = 0,
        squelch: UInt8 = 0,
        ctcssRx: UInt8 = 0
    ) {
        self.sequence = sequence
        self.memoryId = memoryId
        self.flags = flags
        self.bandwidth = bandwidth
        self.freqTx = freqTx
        self.freqRx = freqRx
        self.ctcssTx = ctcssTx
        self.squelch = squelch
        self.ctcssRx = ctcssRx
    }

    public init(decoding bytes: [UInt8]) throws(ProtocolError) {
        try bytes.requireCount(Self.byteCount)
        var reader = ByteReader(bytes)
        self.init(reader: &reader)
    }

    init(reader: inout ByteReader) {
        sequence = reader.uint32()
        memoryId = Int32(bitPattern: reader.uint32())
        flags = StateFlags(rawValue: reader.uint16())
        bandwidth = reader.uint8()
        freqTx = reader.float()
        freqRx = reader.float()
        ctcssTx = reader.uint8()
        squelch = reader.uint8()
        ctcssRx = reader.uint8()
    }

    public func encoded() -> [UInt8] {
        var writer = ByteWriter()
        write(to: &writer)
        return writer.bytes
    }

    func write(to writer: inout ByteWriter) {
        writer.uint32(sequence)
        writer.uint32(UInt32(bitPattern: memoryId))
        writer.uint16(flags.rawValue)
        writer.uint8(bandwidth)
        writer.float(freqTx)
        writer.float(freqRx)
        writer.uint8(ctcssTx)
        writer.uint8(squelch)
        writer.uint8(ctcssRx)
    }
}

/// The state the host asks the device to apply (`HOST_DESIRED_STATE`).
public typealias HostDesiredState = RadioState

/// SA818 module status reported by the firmware.
public enum RadioModuleStatus: Equatable, Sendable {
    case found
    case notFound
    /// Any other byte, kept so the state re-encodes unchanged.
    case unknown(UInt8)

    init(byte: UInt8) {
        switch byte {
        case UInt8(ascii: "f"): self = .found
        case UInt8(ascii: "x"): self = .notFound
        default: self = .unknown(byte)
        }
    }

    var byte: UInt8 {
        switch self {
        case .found: UInt8(ascii: "f")
        case .notFound: UInt8(ascii: "x")
        case .unknown(let byte): byte
        }
    }
}

/// Firmware operating mode.
public enum DeviceMode: Equatable, Sendable {
    case tx
    case rx
    case stopped
    /// Any other byte, kept so the state re-encodes unchanged.
    case unknown(UInt8)

    init(byte: UInt8) {
        switch byte {
        case 0: self = .tx
        case 1: self = .rx
        case 2: self = .stopped
        default: self = .unknown(byte)
        }
    }

    var byte: UInt8 {
        switch self {
        case .tx: 0
        case .rx: 1
        case .stopped: 2
        case .unknown(let byte): byte
        }
    }
}

/// The state the device reports (`DEVICE_STATE`, 26 bytes).
///
/// Specification: `docs/apple/03-protocol-spec.md` §4.2.
public struct DeviceState: Equatable, Sendable {
    public static let byteCount = RadioState.byteCount + 4

    /// Applied configuration; `radio.sequence` is the applied host sequence.
    public var radio: RadioState
    public var radioModuleStatus: RadioModuleStatus
    public var mode: DeviceMode
    /// 0 none, 1 radio config failed, 2 filters failed.
    public var lastError: UInt8
    /// Raw SA818 RSSI, see `SMeter`.
    public var latestRssi: UInt8

    public var hasRadioConfig: Bool { radio.flags.contains(.radioConfigValid) }

    public init(
        radio: RadioState,
        radioModuleStatus: RadioModuleStatus,
        mode: DeviceMode,
        lastError: UInt8 = 0,
        latestRssi: UInt8 = 0
    ) {
        self.radio = radio
        self.radioModuleStatus = radioModuleStatus
        self.mode = mode
        self.lastError = lastError
        self.latestRssi = latestRssi
    }

    public init(decoding bytes: [UInt8]) throws(ProtocolError) {
        try bytes.requireCount(Self.byteCount)
        var reader = ByteReader(bytes)
        radio = RadioState(reader: &reader)
        radioModuleStatus = RadioModuleStatus(byte: reader.uint8())
        mode = DeviceMode(byte: reader.uint8())
        lastError = reader.uint8()
        latestRssi = reader.uint8()
    }

    public func encoded() -> [UInt8] {
        var writer = ByteWriter()
        radio.write(to: &writer)
        writer.uint8(radioModuleStatus.byte)
        writer.uint8(mode.byte)
        writer.uint8(lastError)
        writer.uint8(latestRssi)
        return writer.bytes
    }
}

/// RF module fitted to the board.
public enum RFModuleType: UInt8, CaseIterable, Equatable, Sendable {
    case sa818VHF = 0
    case sa818UHF = 1

    /// What the module receives, in MHz, as the firmware gives it (`moduleMinRadioFreq`, `moduleMaxRadioFreq`).
    public var frequencyRange: ClosedRange<Float> { self == .sa818UHF ? 400...480 : 134...174 }

    /// The amateur band of the module.
    public var band: String { self == .sa818UHF ? "70 cm" : "2 m" }

    /// The module that receives `frequency`, if any.
    public static func receiving(_ frequency: Float) -> RFModuleType? {
        allCases.first { $0.frequencyRange.contains(frequency) }
    }
}

/// Optional hardware and firmware capabilities (`Version.features`).
public struct FirmwareFeatures: OptionSet, Hashable, Sendable {
    public let rawValue: UInt8

    public init(rawValue: UInt8) {
        self.rawValue = rawValue
    }

    public static let highLowPower = FirmwareFeatures(rawValue: 1 << 0)
    public static let physicalPTT = FirmwareFeatures(rawValue: 1 << 1)
    public static let esp32AFSK = FirmwareFeatures(rawValue: 1 << 2)
    public static let freeDV2400B = FirmwareFeatures(rawValue: 1 << 3)
    /// The firmware tells whether its board configuration is there.
    public static let nvsStatus = FirmwareFeatures(rawValue: 1 << 5)
    /// The board configuration (NVS) is missing.
    public static let nvsMissing = FirmwareFeatures(rawValue: 1 << 6)
}

/// Firmware version and capabilities (`Version`, 17 bytes).
///
/// Specification: `docs/apple/03-protocol-spec.md` §4.3.
public struct FirmwareVersion: Equatable, Sendable {
    public static let byteCount = 17

    public var version: UInt16
    public var radioModuleStatus: RadioModuleStatus
    /// Initial flow-control window of this session.
    public var windowSize: UInt32
    public var moduleType: RFModuleType
    /// MHz.
    public var minRadioFreq: Float
    /// MHz.
    public var maxRadioFreq: Float
    public var features: FirmwareFeatures

    public init(
        version: UInt16,
        radioModuleStatus: RadioModuleStatus,
        windowSize: UInt32,
        moduleType: RFModuleType,
        minRadioFreq: Float,
        maxRadioFreq: Float,
        features: FirmwareFeatures
    ) {
        self.version = version
        self.radioModuleStatus = radioModuleStatus
        self.windowSize = windowSize
        self.moduleType = moduleType
        self.minRadioFreq = minRadioFreq
        self.maxRadioFreq = maxRadioFreq
        self.features = features
    }

    public init(decoding bytes: [UInt8]) throws(ProtocolError) {
        try bytes.requireCount(Self.byteCount)
        var reader = ByteReader(bytes)
        version = reader.uint16()
        radioModuleStatus = RadioModuleStatus(byte: reader.uint8())
        windowSize = reader.uint32()
        let moduleByte = reader.uint8()
        guard let moduleType = RFModuleType(rawValue: moduleByte) else { throw .unknownRFModuleType(moduleByte) }
        self.moduleType = moduleType
        minRadioFreq = reader.float()
        maxRadioFreq = reader.float()
        features = FirmwareFeatures(rawValue: reader.uint8())
    }

    public func encoded() -> [UInt8] {
        var writer = ByteWriter()
        writer.uint16(version)
        writer.uint8(radioModuleStatus.byte)
        writer.uint32(windowSize)
        writer.uint8(moduleType.rawValue)
        writer.float(minRadioFreq)
        writer.float(maxRadioFreq)
        writer.uint8(features.rawValue)
        return writer.bytes
    }
}

/// First message of a session (`HELLO`): 43 fixed bytes, then from firmware 19 on the length of the device name and
/// the name in UTF-8.
public struct Hello: Equatable, Sendable {
    /// Of the fixed part, which is all that firmware 17 sends.
    public static let byteCount = FirmwareVersion.byteCount + DeviceState.byteCount
    public static let maxNameLength = KV4P.deviceNameMaxLength
    /// The first firmware that always sends the name.
    public static let firstNamedVersion: UInt16 = 19

    public var version: FirmwareVersion
    public var deviceState: DeviceState
    /// The device's own name, e.g. `kv4p-vhf-1A2B3C`; `nil` with firmware 17.
    public var name: String?

    public init(version: FirmwareVersion, deviceState: DeviceState, name: String? = nil) {
        self.version = version
        self.deviceState = deviceState
        self.name = name
    }

    public init(decoding bytes: [UInt8]) throws(ProtocolError) {
        guard bytes.count >= Self.byteCount else {
            throw .invalidLength(expected: Self.byteCount, actual: bytes.count)
        }
        version = try FirmwareVersion(decoding: Array(bytes.prefix(FirmwareVersion.byteCount)))
        deviceState = try DeviceState(
            decoding: Array(bytes[FirmwareVersion.byteCount..<Self.byteCount])
        )
        let rest = bytes.dropFirst(Self.byteCount)
        if rest.isEmpty, version.version < Self.firstNamedVersion { return }
        let announced = rest.isEmpty ? 0 : Int(rest[rest.startIndex])
        let length = min(max(announced, 1), Self.maxNameLength)
        // Only a later firmware may append more; refusing it would advise an update to an older one.
        let mayGrow = version.version > Self.firstNamedVersion
        let fits = mayGrow ? rest.count >= 1 + length : rest.count == 1 + length
        guard fits, announced == length else {
            throw .invalidLength(expected: Self.byteCount + 1 + length, actual: bytes.count)
        }
        name = String(decoding: rest.dropFirst().prefix(length), as: UTF8.self)
    }

    public func encoded() -> [UInt8] {
        let fixed = version.encoded() + deviceState.encoded()
        guard let name else { return fixed }
        let utf8 = name.utf8.prefix(Self.maxNameLength)
        return fixed + [UInt8(utf8.count)] + utf8
    }
}

/// Flow-control credit sent by the device (`WINDOW_UPDATE`, 4 bytes).
public struct WindowUpdate: Equatable, Sendable {
    public static let byteCount = 4

    /// Encoded bytes the device consumed.
    public var size: UInt32

    public init(size: UInt32) {
        self.size = size
    }

    public init(decoding bytes: [UInt8]) throws(ProtocolError) {
        try bytes.requireCount(Self.byteCount)
        var reader = ByteReader(bytes)
        size = reader.uint32()
    }

    public func encoded() -> [UInt8] {
        var writer = ByteWriter()
        writer.uint32(size)
        return writer.bytes
    }
}
