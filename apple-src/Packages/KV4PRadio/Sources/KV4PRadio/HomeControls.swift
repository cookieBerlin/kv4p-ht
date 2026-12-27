import KV4PPersistence

/// One of the two independent simplex frequencies (ADR-0085).
public enum VFO: String, Codable, CaseIterable, Sendable {
    case a, b

    public var label: String { self == .a ? "A" : "B" }
    public var name: String { "VFO " + label }
}

/// The memory before or after another one, as the up and down buttons step through a list.
public enum MemoryStep {
    /// The neighbour of the memory `id` in `memories`, around the ends; from outside the list, the first one going up
    /// and the last one going down.
    public static func neighbour(in memories: [ChannelMemory], of id: Int32, by direction: Int) -> ChannelMemory? {
        guard !memories.isEmpty else { return nil }
        guard let current = memories.firstIndex(where: { $0.id == id }) else {
            return direction > 0 ? memories.first : memories.last
        }
        let count = memories.count
        return memories[((current + direction) % count + count) % count]
    }
}

/// What the radio does, in the RX/TX indicator: text and shape say it as well as the colour.
public enum RadioIndicator: Equatable, Sendable {
    case noRadio, idle, rx, tx
    /// PTT is held, but a packet goes out first.
    case waiting

    public var title: String {
        switch self {
        case .noRadio, .idle: "RX/TX"
        case .rx: "RX"
        case .tx: "TX"
        case .waiting: "WAIT"
        }
    }

    public var spoken: String {
        switch self {
        case .noRadio: "No radio"
        case .idle: "Squelched, no signal"
        case .rx: "Receiving"
        case .tx: "Transmitting"
        case .waiting: "Sending a packet first, wait before you speak"
        }
    }
}

/// The APRS indicator: whether the station beacons or digipeats, and a flash for each packet meanwhile.
public enum APRSIndicator: Equatable, Sendable {
    case off, on, flash

    public var title: String { self == .off ? "APRS off" : "APRS" }

    public var spoken: String {
        switch self {
        case .off: "APRS beacon and digipeater off"
        case .on: "APRS beacon or digipeater on"
        case .flash: "APRS packet received or sent"
        }
    }
}

/// Where the position beacon goes, as the user chose it.
public enum BeaconChoice: Hashable, Codable, Sendable {
    /// No choice: 144.800 MHz with a VHF radio, none with a UHF radio.
    case standard
    /// The channel the radio is tuned to.
    case tuned
    /// A frequency in MHz.
    case fixed(Float)
}

/// What a physical button of the radio does (`PhysicalButtonSetting`): PTT and Open squelch last while it is held,
/// Beacon sends one at each press.
public enum ButtonAction: String, Codable, CaseIterable, Sendable {
    case ptt, openSquelch, beacon

    public var title: String {
        switch self {
        case .ptt: "PTT"
        case .openSquelch: "Open squelch"
        case .beacon: "Beacon"
        }
    }
}
