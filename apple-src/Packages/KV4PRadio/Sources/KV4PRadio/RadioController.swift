import KV4PAudio
import KV4PDigital
import KV4PPersistence
import KV4PProtocol
import KV4PTransport

public enum RadioStatus: Equatable, Sendable {
    case disconnected
    case connecting
    /// Connected; the device sends `HELLO` next.
    case waitingForHello
    /// `HELLO` accepted; the radio can be controlled.
    case ready
    case failed(RadioFailure)
}

public enum RadioFailure: Error, Equatable, Sendable {
    case transport(TransportError)
    case helloTimeout
    /// `HELLO` could not be decoded; the firmware needs an update.
    case invalidHello
    /// Older than the firmware the app works with (`KV4P.minimumFirmwareVersion`).
    case firmwareTooOld(UInt16)
    /// Firmware 17 as released: its voice is Opus, so this app would transmit without sound (ADR-0084).
    case firmwareForAndroid
    /// The SA818 did not answer at boot; any radio configuration would stall the firmware.
    case radioModuleNotFound
}

public enum RadioError: Error, Equatable, Sendable {
    case notReady
    case frequencyOutOfRange(Float)
    /// The TX frequency is outside the TX limits (`TXLimits`).
    case transmitNotAllowed
    /// No microphone, or access to it was denied.
    case microphoneUnavailable
    /// The radio is transmitting or scanning.
    case busy
    /// Not an AX.25 frame the radio can send.
    case invalidPacket
}

/// How sending the tone that opens a repeater ended.
public enum AccessToneResult: Sendable {
    case finished
    /// The transmission ended before the tone did.
    case stopped
    /// The radio did not report that it transmits, so no tone went out.
    case radioNotTransmitting
}

/// Everything the UI shows about the radio.
public struct RadioSnapshot: Equatable, Sendable {
    public var status: RadioStatus
    public var firmware: FirmwareVersion?
    /// The radio's own name, which firmware 19 sends.
    public var deviceName: String?
    /// The latest state reported by the device.
    public var deviceState: DeviceState?
    public var desired: HostDesiredState
    /// The device applied the last desired state.
    public var isInSync: Bool
    /// Scanning the memories (`startScan`).
    public var isScanning = false
    /// The tone that opens a repeater goes out (`sendAccessTone`).
    public var isSendingAccessTone = false
    /// How often a PTT was ended because the radio did not start to transmit.
    public var unansweredPTTs = 0
    /// A packet on another channel than the tuned one waits for a free channel or goes out. The radio cannot take PTT
    /// until it has gone.
    public var isPacketWaiting = false
    /// The radio could not apply the desired state (`lastError`). Its applied sequence merely lagging behind is not
    /// that. It stays so while the same state is sent again.
    public var isRejected = false
    /// Counts the snapshots of one controller, so a reader can drop stale ones.
    public var revision = 0

    /// The radio works, but the firmware the app flashes is newer.
    public var recommendsFirmwareUpdate: Bool {
        firmware.map { $0.version < KV4P.packagedFirmwareVersion } == true
    }

    /// The radio says that its board configuration (NVS) is missing.
    public var isBoardConfigurationMissing: Bool {
        firmware?.features.isSuperset(of: [.nvsStatus, .nvsMissing]) == true
    }

    /// S-meter bars, see `SMeter`.
    public var sMeter: Int { SMeter.value(rssi: deviceState?.latestRssi ?? 0) }

    /// PTT is requested; the device reports `TX_ACTIVE` once it transmits.
    public var isTransmitting: Bool { desired.flags.contains(.pttRequested) }

    /// The firmware has the FreeDV 2400B modem.
    public var supportsFreeDV: Bool { firmware?.features.contains(.freeDV2400B) == true }

    /// FreeDV 2400B digital voice instead of analog FM voice (`setFreeDV`).
    public var isFreeDV: Bool { desired.flags.contains(.freeDV2400B) }
}

/// Connects to the radio, runs the handshake and keeps the device in the desired state (as the Android
/// `RadioAudioService` does): HELLO validation, flow control, desired-state sync, RX audio to `rxAudio`, and PTT with
/// the `microphone` as TX audio. In FreeDV 2400B mode the voice travels as Codec2 frames (`digitalVoice`).
public actor RadioController<C: Clock> where C.Duration == Duration {
    /// Older firmware is refused.
    public static var minimumFirmwareVersion: UInt16 { KV4P.minimumFirmwareVersion }
    /// `FRAME_WINDOW_WAIT_MS`: how long TX voice waits for room in the window before it is dropped.
    public static var voiceWindowWait: Duration { .milliseconds(100) }
    public static var defaultHelloTimeout: Duration { .seconds(10) }
    /// `RUNAWAY_TX_TIMEOUT_SEC`: the app ends PTT after this time, before the firmware's own limit.
    public static var runawayTXTimeout: Duration { .seconds(180) }
    /// `SCAN_SQUELCHED_ADVANCE_DELAY_MS`: how long the squelch stays closed before the scan moves on.
    public static var scanAdvanceDelay: Duration { .milliseconds(250) }
    /// `DEFAULT_SCAN_SQUELCH`: used while scanning when the squelch is open (0).
    public static var defaultScanSquelch: UInt8 { 7 }
    /// How long the radio has to report that it transmits, before the access tone gives up.
    public static var accessToneOnAirTimeout: Duration { .seconds(2) }
    /// How long the radio has to report that it transmits, before PTT ends.
    public static var pttOnAirTimeout: Duration { .seconds(2) }
    /// The same while a packet waits (`isPacketWaiting`). On a free channel the firmware needs a few seconds for it:
    /// retuning, its random channel access, the TX delay and the packet itself. On a busy channel it waits without a
    /// limit.
    public static var packetOnAirTimeout: Duration { .seconds(10) }
    /// After this time a packet that was never seen to go out no longer counts, e.g. one the radio dropped.
    public static var packetLifetime: Duration { .seconds(120) }
    /// A short wait for room in the window is normal; one this long is worth a line in the log.
    public static var stallLogDelay: Duration { .seconds(2) }

    public nonisolated let snapshots: AsyncStream<RadioSnapshot>
    /// AX.25 frames (without FCS) the radio decoded on air, e.g. APRS; the newest are kept if nobody reads.
    public nonisolated let receivedFrames: AsyncStream<[UInt8]>
    private let receivedFramesContinuation: AsyncStream<[UInt8]>.Continuation
    public private(set) var snapshot: RadioSnapshot
    private let snapshotContinuation: AsyncStream<RadioSnapshot>.Continuation
    private let transport: any RadioTransport
    private let clock: C
    private let helloTimeout: Duration
    private let rxAudio: (any RXAudioSink)?
    private let microphone: (any AudioInput)?
    private var txEncoder = TXAudioEncoder()
    private var txLimits = TXLimits()
    private let makeDigitalVoice: @Sendable () -> FreeDVVoice?
    /// Created when FreeDV is first needed, as Android creates its Codec2 instance.
    private var digitalVoice: FreeDVVoice?
    /// Numbers transmissions, so late microphone samples and timers of an earlier one are ignored.
    private var transmission = 0
    private var isCapturing = false
    /// PTT is requested for the current transmission (after the microphone started).
    private var isKeyed = false
    private var isSendingAccessTone = false
    private var capture: Task<Void, Never>?
    private var runawayTimer: Task<Void, Never>?
    private var onAirTimer: Task<Void, Never>?
    private var unansweredPTTs = 0
    private var isPacketWaiting = false
    private var isPacketOnAir = false
    /// The desired state that asked for the current PTT.
    private var pttSequence: UInt32 = 0
    private var packetTimer: Task<Void, Never>?
    /// The sequence number of the desired state the radio rejected last.
    private var rejectedSequence: UInt32?
    /// Numbers sessions, so that work suspended in an ended one does not go on.
    private var session = 0
    /// The memories being scanned; `nil` while not scanning.
    private var scanList: [ChannelMemory]?
    private var scanBaseSquelch: UInt8 = 0
    /// The memory tuned last, -1 for a plain frequency.
    private var activeMemoryId: Int32 = -1
    private var scanTimer: Task<Void, Never>?
    private var scanTimerMemory: Int32 = -1
    /// Numbers scan timers, so a cancelled one cannot advance.
    private var scanTimerGeneration = 0
    private let window = FlowControlWindow()
    private let frames: AsyncStream<Outgoing>
    private let outbox: AsyncStream<Outgoing>.Continuation
    private var deviceName: String?
    /// Blocks of TX audio per frame in this session.
    private var audioBlocksPerFrame = 1
    /// Encoded TX audio that waits for a full frame.
    private var pendingAudio: [UInt8] = []
    private var didLogDroppedVoice = false
    private var parser = KISSParser()
    private var desiredState = DesiredStateController()
    private var tasks: [Task<Void, Never>] = []
    private var helloTimer: Task<Void, Never>?
    /// Numbers connection attempts, so a timer of an earlier attempt cannot fail a later one.
    private var attempt = 0
    private let diagnostics: DiagnosticLog?
    /// Frames that could not be read in this session.
    private var unreadableFrames = 0
    private var didLogSendFailure = false
    /// Logs when the radio leaves no room for longer than `stallLogDelay`.
    private var stallTimer: Task<Void, Never>?
    private var isStalled = false
    /// For the summary each minute, with detailed logging.
    private var traffic = Traffic()
    private var lastTrafficLog: C.Instant?

    private struct Outgoing {
        var bytes: [UInt8]
        /// TX voice is dropped if the window has no room by then; `nil` for everything that must arrive.
        var deadline: C.Instant?
    }

    private struct Traffic {
        var framesIn = 0
        var bytesIn = 0
        var framesOut = 0
        var bytesOut = 0
    }

    public init(
        transport: any RadioTransport,
        clock: C,
        helloTimeout: Duration = defaultHelloTimeout,
        rxAudio: (any RXAudioSink)? = nil,
        microphone: (any AudioInput)? = nil,
        digitalVoice: @escaping @Sendable () -> FreeDVVoice? = { FreeDVVoice() },
        diagnostics: DiagnosticLog? = nil
    ) {
        self.diagnostics = diagnostics
        self.transport = transport
        self.clock = clock
        self.helloTimeout = helloTimeout
        self.rxAudio = rxAudio
        self.microphone = microphone
        makeDigitalVoice = digitalVoice
        snapshot = RadioSnapshot(status: .disconnected, desired: DesiredStateController().desired, isInSync: false)
        (snapshots, snapshotContinuation) = AsyncStream.makeStream()
        (receivedFrames, receivedFramesContinuation) = AsyncStream.makeStream(bufferingPolicy: .bufferingNewest(256))
        (frames, outbox) = AsyncStream.makeStream()
    }

    deinit {
        tasks.forEach { $0.cancel() }
        helloTimer?.cancel()
        capture?.cancel()
        runawayTimer?.cancel()
        onAirTimer?.cancel()
        scanTimer?.cancel()
        outbox.finish()
        snapshotContinuation.finish()
        receivedFramesContinuation.finish()
    }

    // MARK: Session

    public func connect() async {
        session += 1
        forgetRadio()
        unreadableFrames = 0
        didLogSendFailure = false
        didLogDroppedVoice = false
        deviceName = nil
        microphone?.prepare()
        startTasks()
        parser = KISSParser()
        desiredState.attach()
        publish(.connecting)
        do {
            try await transport.connect()
        } catch {
            fail(.transport(error))
            return
        }
        guard snapshot.status == .connecting else { return }  // HELLO arrived during connect
        publish(.waitingForHello)
        attempt += 1
        let clock = clock
        let timeout = helloTimeout
        let current = attempt
        helloTimer = Task { [weak self] in
            guard (try? await clock.sleep(for: timeout)) != nil else { return }  // cancelled
            await self?.helloTimedOut(attempt: current)
        }
    }

    /// The session switched, which ends what `prepare()` did for a quick PTT.
    public func prepareMicrophone() {
        microphone?.prepare()
    }

    public func disconnect() async {
        session += 1
        forgetRadio()
        helloTimer?.cancel()
        await transport.disconnect()
        rxAudio?.reset()
        endTransmission()
        endScan()
        desiredState.setPTT(false)
        desiredState.detach()
        deviceName = nil
        publish(.disconnected)
    }

    /// The sender and both transport streams are consumed for the lifetime of the controller.
    private func startTasks() {
        guard tasks.isEmpty else { return }
        let frames = frames
        let incoming = transport.incoming
        let states = transport.states
        tasks = [
            Task { [weak self] in
                for await frame in frames {
                    await self?.send(frame)
                }
            },
            Task { [weak self] in
                for await chunk in incoming {
                    await self?.receive(chunk)
                }
            },
            Task { [weak self] in
                for await state in states {
                    await self?.transportChanged(state)
                }
            },
        ]
    }

    // MARK: Control

    /// Tunes RX and TX; both must be within the range of the radio module.
    public func tune(rx: Float, tx: Float, memoryId: Int32 = -1) throws(RadioError) {
        guard snapshot.status == .ready, let firmware = desiredState.firmware else { throw .notReady }
        let range = firmware.minRadioFreq...firmware.maxRadioFreq
        for frequency in [rx, tx] where !range.contains(frequency) {
            throw .frequencyOutOfRange(frequency)
        }
        stopScan()
        activeMemoryId = memoryId
        let band = txLimits.band(for: firmware.moduleType)
        retryingIfRejected {
            $0.update { state in
                state.setRxFrequency(rx)
                state.setTxFrequency(tx)
                state.setMemoryId(memoryId)
                state.setTXAllowed(band.allows(tx, bandwidth: state.desired.bandwidth))
            }
        }
    }

    /// `RadioAudioService.tuneToMemory`: RX and TX (with the offset) are made safe instead of refused. Ends a scan.
    public func tune(to memory: ChannelMemory) throws(RadioError) {
        guard snapshot.status == .ready, let firmware = desiredState.firmware else { throw .notReady }
        stopScan()
        let changes = tuning(to: memory, firmware: firmware)
        retryingIfRejected { $0.update(changes) }
    }

    /// Tuning to what the radio rejected changes nothing, so it is sent again.
    private func retryingIfRejected(_ tune: (isolated RadioController) -> Void) {
        let wasRejected = snapshot.isRejected
        let before = desiredState.desired
        tune(self)
        guard wasRejected, desiredState.desired == before else { return }
        desiredState.resend()
        flush()
    }

    /// The changes of `tuneToMemory`; `squelch` replaces the squelch while scanning.
    private func tuning(
        to memory: ChannelMemory,
        firmware: FirmwareVersion,
        squelch: UInt8? = nil
    ) -> @Sendable (inout DesiredStateController) -> Void {
        activeMemoryId = memory.id
        let range = firmware.minRadioFreq...firmware.maxRadioFreq
        let rx = HamFrequency.safe(memory.frequency, in: range)
        let tx = memory.txFrequency(in: range)
        let txTone = CTCSS.index(of: memory.txTone)
        let rxTone = CTCSS.index(of: memory.rxTone)
        let band = txLimits.band(for: firmware.moduleType)
        return { state in
            if let squelch {
                state.setSquelch(squelch)
            }
            state.setMemoryId(memory.id)
            state.setTxFrequency(tx)
            state.setRxFrequency(rx)
            state.setTxTone(txTone)
            state.setRxTone(rxTone)
            state.setTXAllowed(band.allows(tx, bandwidth: state.desired.bandwidth))
        }
    }

    // MARK: Scan

    /// `RadioAudioService.setScanning(true)`: tunes through `memories` (skipping marked ones and those outside the
    /// module range), moving on when the squelch stays closed for `scanAdvanceDelay`.
    public func startScan(_ memories: [ChannelMemory]) throws(RadioError) {
        guard snapshot.status == .ready else { throw .notReady }
        if scanList == nil {
            scanBaseSquelch = desiredState.desired.squelch
        }
        scanList = memories
        nextScan()
        publish(snapshot.status)
    }

    /// `RadioAudioService.setScanning(false)`: the squelch from before the scan returns.
    public func stopScan() {
        guard scanList != nil else { return }
        endScan()
        let squelch = scanBaseSquelch
        update { $0.setSquelch(squelch) }
    }

    private func endScan() {
        scanList = nil
        cancelScanTimer()
    }

    private func nextScan() {
        cancelScanTimer()
        guard let memories = scanList, !memories.isEmpty, let firmware = desiredState.firmware else { return }
        let range = firmware.minRadioFreq...firmware.maxRadioFreq
        let current = memories.firstIndex { $0.id == activeMemoryId } ?? -1
        let candidates = (1...memories.count).map { memories[(current + $0) % memories.count] }
        guard let next = candidates.first(where: { !$0.skipDuringScan && range.contains($0.frequency) }) else { return }
        let squelch = scanBaseSquelch > 0 ? scanBaseSquelch : Self.defaultScanSquelch
        update(tuning(to: next, firmware: firmware, squelch: squelch))
    }

    /// `checkScanDueToSquelch` on every device state.
    private func checkScan() {
        guard scanList != nil, let radio = desiredState.deviceState?.radio,
            radio.memoryId == activeMemoryId, radio.flags.contains(.squelched)
        else { return cancelScanTimer() }
        if scanTimer != nil, scanTimerMemory == activeMemoryId {
            return  // already waiting for this memory
        }
        cancelScanTimer()
        scanTimerMemory = activeMemoryId
        let generation = scanTimerGeneration
        let clock = clock
        scanTimer = Task { [weak self] in
            guard (try? await clock.sleep(for: Self.scanAdvanceDelay)) != nil else { return }  // cancelled
            await self?.scanTimerFired(generation: generation)
        }
    }

    /// The squelch stayed closed on the same memory: move on.
    private func scanTimerFired(generation: Int) {
        guard generation == scanTimerGeneration else { return }
        scanTimer = nil
        guard let radio = desiredState.deviceState?.radio,
            radio.memoryId == activeMemoryId, radio.flags.contains(.squelched)
        else { return }
        nextScan()
    }

    private func cancelScanTimer() {
        scanTimerGeneration += 1
        scanTimer?.cancel()
        scanTimer = nil
        scanTimerMemory = -1
    }

    /// `updateTxLimitsForBand`: the band of the module follows `limits`; the TX frequency is checked again.
    public func setTXLimits(_ limits: TXLimits) {
        txLimits = limits
        guard let firmware = desiredState.firmware else { return }
        let band = limits.band(for: firmware.moduleType)
        update { $0.setTXAllowed(band.allows($0.desired.freqTx, bandwidth: $0.desired.bandwidth)) }
    }

    public func setMicGain(_ gain: MicGain) {
        txEncoder.gain = gain
        digitalVoice?.gain = gain
    }

    // MARK: FreeDV

    /// `setFreeDv2400bEnabled`: FreeDV 2400B digital voice, if the firmware supports it and Codec2 is available.
    public func setFreeDV(_ on: Bool) {
        let enabled = on && voice() != nil
        digitalVoice?.reset()
        update { $0.setFreeDV(enabled) }
    }

    /// The FreeDV voice, created on first use.
    private func voice() -> FreeDVVoice? {
        if digitalVoice == nil {
            digitalVoice = makeDigitalVoice()
            digitalVoice?.gain = txEncoder.gain
        }
        return digitalVoice
    }

    /// `handleRxDigital`: decoded while receiving; played unless transmitting.
    private func receiveDigital(_ frame: [UInt8]) {
        guard snapshot.isFreeDV, let samples = voice()?.decode(frame), !isCapturing else { return }
        rxAudio?.receive(samples: samples)
    }

    // MARK: Packets

    /// `txAX25PacketOnFrequency`: sends one AX.25 frame (without FCS) on `frequency` with the current bandwidth and
    /// TX tone; the radio returns to its RX configuration afterwards. Only while receiving, as on Android.
    public func transmitAX25(_ frame: [UInt8], frequency: Float) throws(RadioError) {
        do throws(RadioError) {
            try queueAX25(frame, frequency: frequency)
        } catch {
            diagnostics?.log(.error, .aprs, "Sending a packet failed: \(error)")
            throw error
        }
    }

    private func queueAX25(_ frame: [UInt8], frequency: Float) throws(RadioError) {
        guard snapshot.status == .ready, let firmware = desiredState.firmware else { throw .notReady }
        guard !isCapturing, scanList == nil else { throw .busy }
        let desired = desiredState.desired
        guard txLimits.band(for: firmware.moduleType).allows(frequency, bandwidth: desired.bandwidth) else {
            throw .transmitNotAllowed
        }
        do {
            let encoded = try FrameEncoder.ax25(
                frame,
                onFrequency: frequency,
                bandwidth: desired.bandwidth,
                ctcssTx: desired.ctcssTx
            )
            outbox.yield(Outgoing(bytes: encoded))
        } catch {
            throw .invalidPacket
        }
        // On the tuned channel the radio keys at once (`ax25OverrideMatchesActiveChannel`).
        let isOnTunedChannel = [desired.freqTx, desired.freqRx].allSatisfy { abs($0 - frequency) < 0.0001 }
        if !isOnTunedChannel {
            awaitPacket()
        }
    }

    /// What only counts for the radio of one session.
    private func forgetRadio() {
        rejectedSequence = nil
        isPacketWaiting = false
        isPacketOnAir = false
        packetTimer?.cancel()
    }

    private func awaitPacket() {
        isPacketWaiting = true
        isPacketOnAir = false
        packetTimer?.cancel()
        let clock = clock
        packetTimer = Task { [weak self] in
            guard (try? await clock.sleep(for: Self.packetLifetime)) != nil else { return }  // cancelled
            await self?.endPacket()
        }
        publish(snapshot.status)
    }

    private func endPacket() {
        isPacketWaiting = false
        isPacketOnAir = false
        packetTimer?.cancel()
        publish(snapshot.status)
    }

    /// The radio transmits for the PTT asked for: it reports TX with that state applied. While a packet goes out first,
    /// it has not applied it.
    private var isPTTOnAir: Bool {
        guard isCapturing, let state = desiredState.deviceState, state.radio.flags.contains(.txActive) else {
            return false
        }
        return state.radio.sequence >= pttSequence
    }

    /// The radio reports TX for the packet as for PTT: unless it is the PTT's, the first transmission after the packet
    /// was queued is the packet's.
    private func follow(transmitting: Bool) {
        if isPTTOnAir {
            onAirTimer?.cancel()
        } else if isPacketWaiting {
            if transmitting {
                isPacketOnAir = true
            } else if isPacketOnAir {
                endPacket()
            }
        } else if transmitting {
            onAirTimer?.cancel()
        }
    }

    // MARK: Transmit

    /// `RadioAudioService.startPtt`: keys the radio and sends the microphone as TX audio until `stopTransmitting()`,
    /// the device releases PTT (TX watchdog) or `runawayTXTimeout` passes.
    public func startTransmitting() async throws(RadioError) {
        guard snapshot.status == .ready else { throw .notReady }
        guard !isCapturing else { return }
        guard desiredState.desired.flags.contains(.txAllowed) else { throw .transmitNotAllowed }
        guard let microphone else { throw .microphoneUnavailable }
        stopScan()
        transmission += 1
        let current = transmission
        isCapturing = true
        pttSequence = .max  // until PTT is asked of the radio
        let samples: AsyncStream<[Int16]>
        do {
            samples = try await microphone.start()
        } catch {
            isCapturing = false
            diagnostics?.log(.error, .transmit, "Microphone: \(DiagnosticLog.describe(error))")
            throw .microphoneUnavailable
        }
        guard current == transmission else { return microphone.stop() }  // ended while the microphone started
        txEncoder.reset()
        pendingAudio = []
        digitalVoice?.reset()
        rxAudio?.reset()
        isKeyed = true
        update { $0.setPTT(true) }
        pttSequence = desiredState.desired.sequence
        capture = Task { [weak self] in
            for await chunk in samples {
                await self?.send(chunk, transmission: current)
            }
        }
        let clock = clock
        let onAirTimeout = isPacketWaiting ? Self.packetOnAirTimeout : Self.pttOnAirTimeout
        onAirTimer = Task { [weak self] in
            guard (try? await clock.sleep(for: onAirTimeout)) != nil else { return }  // cancelled
            await self?.onAirTimedOut(transmission: current)
        }
        runawayTimer = Task { [weak self] in
            guard (try? await clock.sleep(for: Self.runawayTXTimeout)) != nil else { return }  // cancelled
            await self?.runawayTimedOut(transmission: current)
        }
    }

    /// Sends `tone` instead of the microphone (ADR-0045): the transmitter starts; once the radio reports that it
    /// transmits, the wait passes in silence; then the tone goes out and the transmitter stops. It returns when that is
    /// over, and `stopTransmitting()` ends it early.
    public func sendAccessTone(_ tone: AccessTone) async throws(RadioError) -> AccessToneResult {
        guard snapshot.status == .ready else { throw .notReady }
        guard !isCapturing, !snapshot.isFreeDV else { throw .busy }
        guard desiredState.desired.flags.contains(.txAllowed) else { throw .transmitNotAllowed }
        stopScan()
        transmission += 1
        let current = transmission
        isCapturing = true
        pttSequence = .max  // until PTT is asked of the radio
        isKeyed = true
        isSendingAccessTone = true
        let gain = txEncoder.gain
        txEncoder.gain = .none
        txEncoder.reset()
        pendingAudio = []
        rxAudio?.reset()
        defer {
            txEncoder.gain = gain
            isSendingAccessTone = false
            publish(snapshot.status)
        }
        update { $0.setPTT(true) }
        pttSequence = desiredState.desired.sequence

        let blockSize = KV4P.audioBlockSamples
        let silence = [Int16](repeating: 0, count: blockSize)
        let period = Duration.seconds(Double(blockSize) / Double(KV4P.audioSampleRate))
        var deadline = clock.now
        var waited = Duration.zero
        let onAirTimeout = isPacketWaiting ? Self.packetOnAirTimeout : Self.accessToneOnAirTimeout
        while !isPTTOnAir,
            isPacketWaiting || desiredState.deviceState?.radio.flags.contains(.txActive) != true
        {
            guard waited < onAirTimeout else {
                stopTransmitting()
                return .radioNotTransmitting
            }
            guard await sendPaced(silence, transmission: current, deadline: &deadline, period: period) else {
                return .stopped
            }
            waited += period
        }
        for _ in stride(from: 0, to: tone.waitSamples, by: blockSize) {
            guard await sendPaced(silence, transmission: current, deadline: &deadline, period: period) else {
                return .stopped
            }
        }
        let samples = tone.samples()
        for start in stride(from: 0, to: samples.count, by: blockSize) {
            let part = Array(samples[start..<min(start + blockSize, samples.count)])
            let block = part + [Int16](repeating: 0, count: blockSize - part.count)
            rxAudio?.receive(tone: AccessTone.forDevice(block))
            guard await sendPaced(block, transmission: current, deadline: &deadline, period: period) else {
                return .stopped
            }
        }
        stopTransmitting()
        return .finished
    }

    /// Sends one block and waits until the next is due; `false` if the transmission has ended meanwhile.
    private func sendPaced(
        _ block: [Int16],
        transmission sending: Int,
        deadline: inout C.Instant,
        period: Duration
    ) async -> Bool {
        send(block, transmission: sending)
        deadline = deadline.advanced(by: period)
        try? await clock.sleep(until: deadline, tolerance: nil)
        return sending == transmission
    }

    /// `RadioAudioService.endPtt`.
    public func stopTransmitting() {
        guard isCapturing else { return }
        endTransmission()
        update { $0.setPTT(false) }
    }

    private func send(_ chunk: [Int16], transmission sending: Int) {
        guard sending == transmission, isCapturing else { return }
        // The access tone is paced block by block and must arrive whole.
        let deadline = isSendingAccessTone ? nil : clock.now.advanced(by: Self.voiceWindowWait)
        if snapshot.isFreeDV, let voice = voice() {
            voice.encode(chunk).forEach {
                outbox.yield(Outgoing(bytes: FrameEncoder.txDigital($0), deadline: deadline))
            }
        } else {
            let blocksPerFrame = isSendingAccessTone ? 1 : audioBlocksPerFrame
            for block in txEncoder.encode(chunk) {
                pendingAudio += block
                guard pendingAudio.count >= blocksPerFrame * KV4P.audioBlockBytes else { continue }
                outbox.yield(Outgoing(bytes: FrameEncoder.txAudio(pendingAudio), deadline: deadline))
                pendingAudio = []
            }
        }
    }

    private func onAirTimedOut(transmission timedOut: Int) {
        guard timedOut == transmission, desiredState.deviceState?.radio.flags.contains(.txActive) != true else {
            return
        }
        diagnostics?.log(.error, .transmit, "The radio did not start transmitting, so PTT was ended")
        unansweredPTTs += 1
        stopTransmitting()
    }

    private func runawayTimedOut(transmission timedOut: Int) {
        guard timedOut == transmission else { return }
        diagnostics?.log(.error, .transmit, "The transmission reached its time limit and was ended")
        stopTransmitting()
    }

    /// Stops the microphone and timer; the RX audio fades in again, as on Android.
    private func endTransmission() {
        guard isCapturing else { return }
        transmission += 1
        isCapturing = false
        isKeyed = false
        pendingAudio = []
        capture?.cancel()
        runawayTimer?.cancel()
        onAirTimer?.cancel()
        microphone?.stop()
        rxAudio?.reset()
    }

    /// Applies several changes as one desired state, e.g. `update { $0.setSquelch(4) }`.
    public func update(_ changes: @Sendable (inout DesiredStateController) -> Void) {
        desiredState.beginUpdate()
        changes(&desiredState)
        desiredState.endUpdate()
        flush()
    }

    // MARK: Device → host

    private func receive(_ chunk: [UInt8]) async {
        traffic.bytesIn += chunk.count
        logTraffic()
        for frame in parser.process(chunk) {
            traffic.framesIn += 1
            switch frame {
            case .command(.hello, let payload):
                await handleHello(payload)
            case .command(.deviceState, let payload):
                if let state = try? DeviceState(decoding: payload) {
                    desiredState.update(state)
                    // Only a report says so: the error of one before stays in `deviceState` until the next.
                    if state.lastError != 0, !desiredState.isAppliedStateInSync {
                        rejectedSequence = desiredState.desired.sequence
                    }
                    follow(transmitting: state.radio.flags.contains(.txActive))
                    applyTXRule()
                    flush()
                    checkScan()
                } else {
                    noteUnreadableFrame("device state")
                }
            case .ax25(let frame) where snapshot.status == .ready:
                receivedFramesContinuation.yield(frame)
            case .command(.rxAudio, let payload) where snapshot.status == .ready:
                rxAudio?.receive(block: payload)
            case .command(.rxDigital, let payload) where snapshot.status == .ready:
                receiveDigital(payload)
            case .command(.debugCrashDump, let payload):
                // It reaches problem reports with the log.
                let report = String(decoding: payload, as: UTF8.self)
                diagnostics?.log(.error, .firmware, "The radio reports a crash:\n\(report)")
            case .command(.windowUpdate, let payload):
                if let update = try? WindowUpdate(decoding: payload) {
                    await window.enlarge(by: Int(update.size))
                } else {
                    noteUnreadableFrame("window update")
                }
            default:
                break  // debug output is not shown
            }
        }
    }

    /// The first of a session, and then now and then, as a poor connection can bring many.
    private func noteUnreadableFrame(_ kind: String) {
        unreadableFrames += 1
        if unreadableFrames == 1 || unreadableFrames.isMultiple(of: 100) {
            diagnostics?.log(.error, .connection, "Unreadable \(kind), \(unreadableFrames) in this session")
        }
    }

    private func logTraffic() {
        let now = clock.now
        guard let last = lastTrafficLog else {
            lastTrafficLog = now
            return
        }
        guard last.duration(to: now) >= .seconds(60) else { return }
        lastTrafficLog = now
        diagnostics?.log(
            .detail,
            .connection,
            "Traffic in the last minute: in \(traffic.framesIn) frames, \(traffic.bytesIn) bytes; "
                + "out \(traffic.framesOut) frames, \(traffic.bytesOut) bytes"
        )
        traffic = Traffic()
    }

    /// The nightly build reports the same version as the released firmware 17; only it has the FreeDV modem.
    private static func isForAndroid(_ version: FirmwareVersion) -> Bool {
        version.version == KV4P.minimumFirmwareVersion && !version.features.contains(.freeDV2400B)
    }

    /// `RadioAudioService.validateHello`.
    private func handleHello(_ payload: [UInt8]) async {
        helloTimer?.cancel()
        guard let hello = try? Hello(decoding: payload) else { return fail(.invalidHello) }
        let version = hello.version
        guard version.version >= Self.minimumFirmwareVersion else { return fail(.firmwareTooOld(version.version)) }
        guard !Self.isForAndroid(version) else { return fail(.firmwareForAndroid) }
        // Before anything changes, as the session can end while the transport answers.
        let current = session
        let framesPerPacket = await transport.txAudioFramesPerPacket
        guard current == session else { return }
        desiredState.seed(version)
        guard version.radioModuleStatus != .notFound else { return fail(.radioModuleNotFound) }
        deviceName = hello.name
        // Firmware before 19 is not known to take several blocks in one frame.
        audioBlocksPerFrame = version.version >= Hello.firstNamedVersion ? framesPerPacket : 1
        desiredState.seed(hello.deviceState)
        desiredState.markReady()
        desiredState.openAudio()
        publish(.ready)
        // The window of this session applies before the first desired state is queued.
        await window.set(Int(version.windowSize))
        flush()
    }

    /// `updateTxAllowed` on every in-sync state: the TX frequency decides whether PTT is allowed.
    private func applyTXRule() {
        let desired = desiredState.desired
        guard desiredState.isAppliedStateInSync, desired.freqTx > 0, let firmware = desiredState.firmware else {
            return
        }
        let allowed = txLimits.band(for: firmware.moduleType).allows(desired.freqTx, bandwidth: desired.bandwidth)
        desiredState.setTXAllowed(allowed)
    }

    private func helloTimedOut(attempt timedOut: Int) {
        guard timedOut == attempt, snapshot.status == .waitingForHello else { return }
        fail(.helloTimeout)
    }

    private func transportChanged(_ state: TransportState) {
        if case .failed(let error) = state, snapshot.status != .disconnected {
            fail(.transport(error))
        }
    }

    // MARK: Host → device

    /// Queues the pending desired states; the sender writes them in order within the flow-control window.
    private func flush() {
        if isKeyed, !desiredState.desired.flags.contains(.pttRequested) {
            diagnostics?.log(.info, .transmit, "The radio released PTT")
            endTransmission()  // the device released PTT
        }
        for state in desiredState.takeOutgoing() {
            outbox.yield(Outgoing(bytes: FrameEncoder.desiredState(state)))
        }
        publish(snapshot.status)
    }

    /// Frames are sent one at a time, in order.
    private func send(_ outgoing: Outgoing) async {
        // Failures mean the transport is gone; the next HELLO resyncs the state.
        let frame = outgoing.bytes
        await watchForStall(frame.count)
        let isReserved = await reserve(frame.count, until: outgoing.deadline)
        endStallWatch()
        guard isReserved else { return noteDroppedVoice() }
        traffic.framesOut += 1
        traffic.bytesOut += frame.count
        do {
            try await transport.send(frame)
        } catch {
            if !didLogSendFailure {
                didLogSendFailure = true
                diagnostics?.log(.error, .connection, "Sending failed: \(error)")
            }
        }
    }

    /// Waits for room in the window; `false` if `deadline` passed first.
    private func reserve(_ size: Int, until deadline: C.Instant?) async -> Bool {
        let window = window
        // A timer only if the frame has to wait at all.
        let isFree = await window.waiting == 0 ? await window.available >= size : false
        guard let deadline, !isFree else {
            try? await window.reserve(size)
            return true
        }
        guard clock.now < deadline else { return false }
        let reservation = Task { try await window.reserve(size) }
        let clock = clock
        let timer = Task {
            try await clock.sleep(until: deadline, tolerance: nil)
            reservation.cancel()
        }
        defer { timer.cancel() }
        return (try? await reservation.value) != nil
    }

    private func noteDroppedVoice() {
        guard !didLogDroppedVoice else { return }
        didLogDroppedVoice = true
        diagnostics?.log(.error, .transmit, "TX audio was dropped, as the radio left no room for it")
    }

    /// Only when the radio leaves no room, so that sending normally costs nothing.
    private func watchForStall(_ size: Int) async {
        guard await window.available < size else { return }
        let clock = clock
        stallTimer = Task { [weak self] in
            guard (try? await clock.sleep(for: Self.stallLogDelay)) != nil else { return }
            await self?.noteStall()
        }
    }

    private func noteStall() {
        isStalled = true
        diagnostics?.log(.error, .connection, "The radio has left no room to send for a while")
    }

    private func endStallWatch() {
        stallTimer?.cancel()
        stallTimer = nil
        if isStalled {
            isStalled = false
            diagnostics?.log(.info, .connection, "The radio has room to send again")
        }
    }

    private func fail(_ failure: RadioFailure) {
        session += 1
        forgetRadio()
        helloTimer?.cancel()
        rxAudio?.reset()
        endTransmission()
        endScan()
        desiredState.setPTT(false)
        desiredState.detach()
        deviceName = nil
        publish(.failed(failure))
    }

    private func publish(_ status: RadioStatus) {
        var next = RadioSnapshot(
            status: status,
            firmware: desiredState.firmware,
            deviceName: deviceName,
            deviceState: desiredState.deviceState,
            desired: desiredState.desired,
            isInSync: desiredState.isAppliedStateInSync,
            isScanning: scanList != nil,
            isSendingAccessTone: isSendingAccessTone,
            revision: snapshot.revision
        )
        next.unansweredPTTs = unansweredPTTs
        next.isPacketWaiting = isPacketWaiting && !isPTTOnAir
        next.isRejected = status == .ready && !next.isInSync && rejectedSequence == next.desired.sequence
        guard next != snapshot else { return }
        if next.isRejected, !snapshot.isRejected {
            diagnostics?.log(.error, .connection, "The radio rejected the settings")
        }
        snapshot = next
        snapshot.revision += 1
        snapshotContinuation.yield(snapshot)
    }
}

extension RadioController where C == ContinuousClock {
    public init(
        transport: any RadioTransport,
        helloTimeout: Duration = defaultHelloTimeout,
        rxAudio: (any RXAudioSink)? = nil,
        microphone: (any AudioInput)? = nil,
        digitalVoice: @escaping @Sendable () -> FreeDVVoice? = { FreeDVVoice() },
        diagnostics: DiagnosticLog? = nil
    ) {
        self.init(
            transport: transport,
            clock: ContinuousClock(),
            helloTimeout: helloTimeout,
            rxAudio: rxAudio,
            microphone: microphone,
            digitalVoice: digitalVoice,
            diagnostics: diagnostics
        )
    }
}
