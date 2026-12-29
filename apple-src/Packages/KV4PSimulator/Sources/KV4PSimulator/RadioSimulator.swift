import KV4PAudio
import KV4PProtocol

/// A packet the device accepted for transmission.
public struct TransmittedPacket: Equatable, Sendable {
    /// AX.25 without FCS.
    public var packet: [UInt8]
    /// The channel of `HOST_TX_AX25`; `nil` for KISS DATA on the configured channel.
    public var channel: TXChannel?
}

/// In-process simulation of the device side of the protocol, deterministic and driven by explicit time
/// (ADR-0014 A). It reproduces firmware 19, or 17 by the scenario's version, for one session: `HELLO` on connect,
/// desired-state handling, status reports, `WINDOW_UPDATE` for every frame, the TX watchdog and runaway TX protection.
///
/// Every call takes the time since power-on and returns the bytes the device writes to the host. Times
/// must not decrease. Deadlines that pass between calls (status reports, watchdog) are processed in order.
///
/// RX audio follows `carrier`: without one the squelch is closed and the audio muted. In FreeDV 2400B mode the
/// carrier's voice frames replace the RX audio, and a signal without them keeps the squelch closed.
///
/// Not simulated yet: the FreeDV modem itself, the AX.25 TX scheduler (accepted
/// packets are recorded in `transmittedPackets`) and the time the SA818 takes to apply a configuration.
public struct RadioSimulator: Sendable {
    public let scenario: Scenario
    public private(set) var now = Duration.zero
    public private(set) var isConnected = false
    /// The firmware retries an SA818 command forever; it neither reads nor writes any more.
    public private(set) var isStalled = false
    public private(set) var transmittedPackets: [TransmittedPacket] = []
    public private(set) var kissParameters: [KISS.Parameter: UInt8] = [:]
    public private(set) var carrier: Carrier?
    /// `HOST_TX_AUDIO` blocks accepted while transmitting, and the latest one.
    /// `HOST_DESIRED_STATE` frames received, to see that the host sends one again.
    public private(set) var receivedDesiredStates = 0
    public private(set) var transmittedAudioBlocks = 0
    public private(set) var lastTransmittedAudio: [UInt8]?
    /// `HOST_TX_DIGITAL` frames accepted while transmitting in FreeDV mode, and the latest one.
    public private(set) var transmittedDigitalFrames = 0
    public private(set) var lastTransmittedDigital: [UInt8]?

    private var parser = HostFrameParser()
    private var desired: RadioState
    private var applied = RadioState()
    private var sessionFlags: StateFlags = []
    private var radioResponds: Bool
    private var radioConfigApplied = false
    private var filtersApplied = false
    private var lastError: UInt8 = 0
    private var mode = DeviceMode.stopped
    private var stateDirty = false
    private var packetReports: [UInt8] = []
    private var lastReport = Duration.zero
    private var txStart = Duration.zero
    private var lastTXAudio = Duration.zero
    private var isStreamingAudio = false
    private var lastRXAudio = Duration.zero
    private var rxEncoder = ImaAdpcm.Encoder()
    /// Position in the tone, 0 ..< `KV4P.audioSampleRate`.
    private var toneIndex = 0
    /// The next of the carrier's voice frames.
    private var voiceFrameIndex = 0
    private var noise = NoiseGenerator()
    /// The physical buttons that are down.
    private var buttons: StateFlags = []

    /// Boots the device at time zero.
    public init(scenario: Scenario = Scenario()) {
        self.scenario = scenario
        carrier = scenario.carrier
        desired = Self.bootState(scenario)
        applied.memoryId = desired.memoryId
        radioResponds = scenario.radioModuleStatus == .found
        if radioResponds || scenario.isFirmware19 {
            reconcile(sendReport: false)
        }
        radioResponds = radioResponds && !scenario.faults.radioModuleStopsResponding
    }

    /// The state the device would report now.
    public var deviceState: DeviceState {
        var radio = applied
        if !scenario.isFirmware19 {
            radio.sequence = desired.sequence
        }
        radio.flags = desired.flags.union(sessionFlags).union(buttons)
        if !isSignalOpen, !isSquelchOverridden {
            radio.flags.insert(.squelched)
        }
        if mode == .tx {
            radio.flags.insert(.txActive)
        }
        let rssi = radio.flags.contains(.rssiEnabled) ? carrier?.rssi ?? 0 : 0
        return DeviceState(
            radio: radio,
            radioModuleStatus: scenario.radioModuleStatus,
            mode: mode,
            lastError: lastError,
            latestRssi: rssi
        )
    }

    /// The transport connected (BLE: notify subscription); the device sends `HELLO`.
    public mutating func connect(at time: Duration) -> [UInt8] {
        step(to: time) { simulator in
            simulator.parser = HostFrameParser()
            simulator.isConnected = true
            let faults = simulator.scenario.faults
            return faults.omitsHello
                ? [] : faults.garbageBeforeHello + DeviceFrameEncoder.hello(simulator.hello) + simulator.crashDump
        }
    }

    /// The transport disconnected; the session flags are cleared, a requested PTT stays until the watchdog fires.
    public mutating func disconnect(at time: Duration) -> [UInt8] {
        step(to: time) { simulator in
            simulator.parser = HostFrameParser()
            simulator.isConnected = false
            let hadSessionFlags = !simulator.sessionFlags.isEmpty
            simulator.sessionFlags = []
            if hadSessionFlags {
                simulator.reconcile()
            }
            return []
        }
    }

    /// Bytes written by the host.
    public mutating func receive(_ bytes: some Sequence<UInt8>, at time: Duration) -> [UInt8] {
        step(to: time) { simulator in
            var output: [UInt8] = []
            for frame in simulator.parser.process(bytes) {
                simulator.handle(frame.content)
                guard !simulator.isStalled else { break }
                if !simulator.scenario.faults.dropsWindowUpdates {
                    output += DeviceFrameEncoder.windowUpdate(WindowUpdate(size: UInt32(frame.encodedLength)))
                }
                output += simulator.loop()
            }
            return output
        }
    }

    /// Lets time pass without input.
    public mutating func advance(to time: Duration) -> [UInt8] {
        step(to: time) { _ in [] }
    }

    /// An AX.25 packet (without FCS) received on air.
    public mutating func hear(_ packet: [UInt8], at time: Duration) -> [UInt8] {
        inject(DeviceFrameEncoder.ax25(packet), at: time)
    }

    /// A signal starts (or, with `nil`, ends) on the receive frequency.
    public mutating func setCarrier(_ carrier: Carrier?, at time: Duration) -> [UInt8] {
        step(to: time) { simulator in
            if simulator.carrier != carrier {
                simulator.carrier = carrier
                simulator.stateDirty = true
            }
            return []
        }
    }

    /// The physical buttons of the radio go down or up; firmware before 19 reports the first only.
    public mutating func setPhysicalButtons(first: Bool, second: Bool, at time: Duration) -> [UInt8] {
        step(to: time) { simulator in
            var down: StateFlags = first ? .physicalPTTDown : []
            if second, simulator.scenario.isFirmware19 {
                down.insert(.physicalPTT2Down)
            }
            if simulator.buttons != down {
                simulator.buttons = down
                simulator.stateDirty = true
            }
            return []
        }
    }

    /// Raw bytes written to a connected host, e.g. malformed frames.
    public mutating func inject(_ bytes: [UInt8], at time: Duration) -> [UInt8] {
        step(to: time) { simulator in simulator.isConnected ? bytes : [] }
    }

    // MARK: - Firmware main loop

    /// Processes the deadlines up to `time`, then `action`, then one main loop pass.
    private mutating func step(to time: Duration, _ action: (inout Self) -> [UInt8]) -> [UInt8] {
        precondition(time >= now)  // simulator time must not decrease
        guard !isStalled else { return [] }
        var output: [UInt8] = []
        while let deadline = nextDeadline(), deadline <= time {
            now = max(now, deadline)
            output += loop()
        }
        now = time
        output += action(&self)
        return isStalled ? output : output + loop()
    }

    private func nextDeadline() -> Duration? {
        var deadlines: [Duration] = []
        if sessionFlags.contains(.enableStatusReports) {
            deadlines.append(lastReport + Firmware.statusReportInterval)
        }
        if streamsAudio {
            deadlines.append(lastRXAudio + rxPeriod)
        }
        if mode == .tx {
            deadlines.append(lastTXAudio + txAudioTimeout)
            deadlines.append(txStart + Firmware.runawayTX + .milliseconds(1))
        }
        return deadlines.min()
    }

    /// The part of the firmware `loop()` after the protocol parser: `txAudioLoop()`, `rxAudioLoop()`, then
    /// `deviceStateLoop()`.
    private mutating func loop() -> [UInt8] {
        txAudioLoop()
        return rxAudioLoop() + deviceStateLoop()
    }

    /// `sendAudio()` streams only to sessions with `RX_AUDIO_OPEN`, and not while transmitting.
    private var streamsAudio: Bool { isConnected && sessionFlags.contains(.rxAudioOpen) && mode != .tx }

    private var txAudioTimeout: Duration {
        Firmware.txAudioTimeout(
            blocks: scenario.isFirmware19 ? Firmware.txAudioTimeoutBlocks19 : Firmware.txAudioTimeoutBlocks17
        )
    }

    /// `HOST_STATE_SQ_OPEN_OVERRIDE`, which only firmware 19 knows.
    private var isSquelchOverridden: Bool { sessionFlags.contains(.squelchOpenOverride) }

    /// One block per `audioBlockPeriod`, counted from the moment streaming starts.
    private mutating func rxAudioLoop() -> [UInt8] {
        guard streamsAudio else {
            isStreamingAudio = false
            return []
        }
        if !isStreamingAudio {
            isStreamingAudio = true
            lastRXAudio = now
        }
        var output: [UInt8] = []
        while now - lastRXAudio >= rxPeriod {
            lastRXAudio += rxPeriod
            output += isFreeDV ? nextVoiceFrame() : DeviceFrameEncoder.rxAudio(rxEncoder.encodeBlock(nextRXSamples()))
        }
        return output
    }

    private var isFreeDV: Bool { desired.flags.contains(.freeDV2400B) }

    /// The squelch: a carrier opens it from the set level on, taken as the same as the S-meter value; in FreeDV mode
    /// only one with voice frames (`freeDvSquelch.open()`).
    private var isSignalOpen: Bool {
        guard let carrier, SMeter.value(rssi: carrier.rssi) >= Int(applied.squelch) else { return false }
        return !isFreeDV || !carrier.voiceFrames.isEmpty
    }

    /// An `RX_AUDIO` block, or in FreeDV mode one decoded frame.
    private var rxPeriod: Duration { isFreeDV ? Firmware.freeDVFramePeriod : Firmware.audioBlockPeriod }

    /// `sendDigitalFrame()`: only frames the modem decoded; nothing while squelched.
    private mutating func nextVoiceFrame() -> [UInt8] {
        guard isSignalOpen || isSquelchOverridden, let frames = carrier?.voiceFrames, !frames.isEmpty else {
            return []
        }
        defer { voiceFrameIndex = (voiceFrameIndex + 1) % frames.count }
        return DeviceFrameEncoder.rxDigital(frames[voiceFrameIndex % frames.count])
    }

    /// The tone of the carrier with its noise; silence while squelched (`mute.setActive(squelched)`).
    private mutating func nextRXSamples() -> [Int16] {
        (0..<KV4P.audioBlockSamples).map { _ in
            defer { toneIndex = (toneIndex + 1) % KV4P.audioSampleRate }
            guard isSignalOpen || isSquelchOverridden, let carrier else { return 0 }
            let noisy = Int(carrier.sample(toneIndex)) + noise.next(level: carrier.noiseAmplitude)
            return Int16(clamping: noisy)
        }
    }

    private mutating func txAudioLoop() {
        guard mode == .tx else { return }
        if desired.flags.contains(.pttRequested), now - lastTXAudio >= txAudioTimeout {
            releaseHostPTT()
        } else if now - txStart > Firmware.runawayTX {
            releaseHostPTT()
        }
    }

    private mutating func deviceStateLoop() -> [UInt8] {
        guard sessionFlags.contains(.enableStatusReports) else { return [] }
        var output = packetReports
        packetReports = []
        if stateDirty {
            output += DeviceFrameEncoder.deviceState(deviceState)
            stateDirty = false
        }
        if now - lastReport >= Firmware.statusReportInterval {
            lastReport = now
            if output.isEmpty {
                output = DeviceFrameEncoder.deviceState(deviceState)
            }
        }
        return output
    }

    // MARK: - Commands

    private mutating func handle(_ frame: HostFrame?) {
        switch frame {
        case .ax25(let packet):
            if desired.flags.contains(.txAllowed) {
                transmittedPackets.append(TransmittedPacket(packet: packet, channel: nil))
            }
        case .kissParameter(let parameter, let value):
            kissParameters[parameter] = value
        case .command(.desiredState, let payload):
            receivedDesiredStates += 1
            if let state = try? RadioState(decoding: payload) {
                apply(state)
            }
        case .command(.txAudio, let payload):
            // Firmware 19 takes whole blocks only, several in one frame.
            let isWhole = !scenario.isFirmware19 || payload.count.isMultiple(of: KV4P.audioBlockBytes)
            if mode == .tx, !desired.flags.contains(.freeDV2400B), !payload.isEmpty, isWhole {
                lastTXAudio = now
                transmittedAudioBlocks += scenario.isFirmware19 ? payload.count / KV4P.audioBlockBytes : 1
                lastTransmittedAudio = payload
            }
        case .command(.txAX25, let payload):
            transmit(payload)
        case .command(.txDigital, let payload):
            // `processTxDigital`: one Codec2 frame, which also feeds the TX watchdog.
            if mode == .tx, isFreeDV, payload.count == 7 {
                lastTXAudio = now
                transmittedDigitalFrames += 1
                lastTransmittedDigital = payload
            }
        case nil:
            break
        }
    }

    /// `COMMAND_HOST_DESIRED_STATE`: session flags always apply, the global state only with a newer sequence.
    private mutating func apply(_ incoming: RadioState) {
        let oldSessionFlags = sessionFlags
        sessionFlags = incoming.flags.intersection(.sessionScope)
        if !scenario.isFirmware19 {
            sessionFlags.remove(.squelchOpenOverride)
        }
        // Firmware 19 takes every state newer than the applied one, so that a failed one can be sent again.
        let globalStateChanged = incoming.sequence > (scenario.isFirmware19 ? applied.sequence : desired.sequence)
        if globalStateChanged {
            desired = incoming
            desired.flags.formIntersection(.globalScope)
        }
        if globalStateChanged || sessionFlags != oldSessionFlags {
            reconcile()
        }
    }

    /// `COMMAND_HOST_TX_AX25`: the header selects the channel; unlike KISS DATA it does not need `TX_ALLOWED`.
    private mutating func transmit(_ payload: [UInt8]) {
        let packet = Array(payload.dropFirst(TXChannel.byteCount))
        guard !packet.isEmpty, packet.count <= KV4P.ax25MaxDataLength,
            let channel = try? TXChannel(decoding: Array(payload.prefix(TXChannel.byteCount))),
            scenario.frequencyRange.contains(channel.freqTx)
        else { return }
        transmittedPackets.append(TransmittedPacket(packet: packet, channel: channel))
        // The free channel: the packet goes out at once, between a report with `TX_ACTIVE` and one without.
        if sessionFlags.contains(.enableStatusReports), mode != .tx, !scenario.faults.holdsPackets {
            var onAir = deviceState
            onAir.radio.flags.insert(.txActive)
            onAir.mode = .tx
            packetReports += DeviceFrameEncoder.deviceState(onAir) + DeviceFrameEncoder.deviceState(deviceState)
        }
    }

    // MARK: - Radio

    /// `reconcileDesiredState()`. With firmware 17 every SA818 command stalls the device if the module does not
    /// respond; 19 reports the failure instead and only transmits once the configuration is applied.
    private mutating func reconcile(sendReport: Bool = true) {
        let filters = desired.flags.intersection(.filters)
        if !filtersApplied || filters != applied.flags.intersection(.filters) {
            // Firmware 19 filters by itself.
            guard radioResponds || scenario.isFirmware19 else { return stall() }
            applied.flags = applied.flags.subtracting(.filters).union(filters)
            filtersApplied = true
        }
        lastError = 0
        if desired.flags.contains(.radioConfigValid), radioConfigChanged {
            if radioResponds {
                let (flags, sequence) = (applied.flags, applied.sequence)
                applied = desired
                applied.flags = flags.union(.radioConfigValid)
                applied.sequence = sequence
                radioConfigApplied = true
            } else {
                guard scenario.isFirmware19 else { return stall() }
                lastError = 1
            }
        }
        let isReady = !scenario.isFirmware19 || !(desired.flags.contains(.radioConfigValid) && radioConfigChanged)
        if isReady {
            applied.sequence = desired.sequence
        }
        let keys = desired.flags.isSuperset(of: [.pttRequested, .txAllowed]) && isReady
        setMode(keys ? .tx : idleMode)
        if sendReport {
            stateDirty = true
        }
    }

    private var radioConfigChanged: Bool {
        var config = applied
        config.sequence = desired.sequence
        config.flags = desired.flags
        return !radioConfigApplied || config != desired
    }

    private mutating func stall() {
        isStalled = true
    }

    private var idleMode: DeviceMode { sessionFlags.contains(.rxAudioOpen) ? .rx : .stopped }

    private mutating func setMode(_ newMode: DeviceMode) {
        guard newMode != mode else { return }
        mode = newMode
        stateDirty = true
        if newMode == .tx {
            txStart = now
            lastTXAudio = now
        }
    }

    /// `releaseHostPtt()`: the device clears PTT itself and bumps the sequence so the host resyncs.
    private mutating func releaseHostPTT() {
        desired.flags.remove(.pttRequested)
        desired.sequence &+= 1
        setMode(idleMode)
    }

    private var hello: Hello {
        let range = scenario.frequencyRange
        let version = FirmwareVersion(
            version: scenario.firmwareVersion,
            radioModuleStatus: scenario.radioModuleStatus,
            windowSize: scenario.windowSize,
            moduleType: scenario.moduleType,
            minRadioFreq: range.lowerBound,
            maxRadioFreq: range.upperBound,
            features: scenario.reportedFeatures
        )
        return Hello(version: version, deviceState: deviceState, name: scenario.deviceName)
    }

    /// `ResetDiagnostics::dump`, sent after `HELLO`.
    private var crashDump: [UInt8] {
        guard scenario.isFirmware19, let report = scenario.crashReport else { return [] }
        return DeviceFrameEncoder.crashDump(report)
    }

    /// `loadPersistedRadioState()`.
    private static func bootState(_ scenario: Scenario) -> RadioState {
        let frequency = scenario.defaultFrequency
        var state =
            scenario.storedState
            ?? RadioState(
                memoryId: -1,
                flags: [.highPower, .rssiEnabled],
                bandwidth: 1,
                freqTx: frequency,
                freqRx: frequency,
                squelch: scenario.startSquelch
            )
        state.sequence = 0
        state.flags = state.flags.intersection(Firmware.persistedFlags).union(.radioConfigValid)
        let range = scenario.frequencyRange
        if !range.contains(state.freqTx) || !range.contains(state.freqRx) {
            state.freqTx = min(max(state.freqTx, range.lowerBound), range.upperBound)
            state.freqRx = min(max(state.freqRx, range.lowerBound), range.upperBound)
            state.memoryId = -1
        }
        return state
    }
}

/// Repeatable noise with less of the highest frequencies, closer to the hiss of a weak FM signal than plain white
/// noise: a SplitMix64 generator through a one-pole low-pass filter.
private struct NoiseGenerator: Sendable {
    private var state: UInt64 = 0x4B56_3450
    private var filtered = 0.0

    mutating func next(level: Int16) -> Int {
        state &+= 0x9E37_79B9_7F4A_7C15
        var mixed = state
        mixed = (mixed ^ (mixed >> 30)) &* 0xBF58_476D_1CE4_E5B9
        mixed = (mixed ^ (mixed >> 27)) &* 0x94D0_49BB_1331_11EB
        mixed ^= mixed >> 31
        let white = Double(mixed >> 11) / Double(1 << 53) * 2 - 1
        filtered = filtered * 0.5 + white * 0.5
        return Int((filtered * Double(level)).rounded())
    }
}
