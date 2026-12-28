import KV4PAudio
import KV4PPersistence
import KV4PProtocol
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// A radio that has never been tuned: it reports no configuration.
actor UnconfiguredController: RadioControlling {
    nonisolated let snapshots: AsyncStream<RadioSnapshot>
    nonisolated let receivedFrames: AsyncStream<[UInt8]>
    private nonisolated let sent: AsyncStream<RadioSnapshot>.Continuation
    private(set) var tunes: [Float] = []
    private(set) var snapshot: RadioSnapshot

    init(_ moduleType: RFModuleType) {
        (snapshots, sent) = AsyncStream.makeStream()
        receivedFrames = AsyncStream { $0.finish() }
        let range = moduleType.frequencyRange
        let firmware = FirmwareVersion(
            version: 19,
            radioModuleStatus: .found,
            windowSize: 1024,
            moduleType: moduleType,
            minRadioFreq: range.lowerBound,
            maxRadioFreq: range.upperBound,
            features: []
        )
        snapshot = RadioSnapshot(
            status: .ready,
            firmware: firmware,
            desired: DesiredStateController().desired,
            isInSync: true
        )
    }

    func connect() async { sent.yield(snapshot) }
    func tune(rx: Float, tx: Float, memoryId: Int32) throws(RadioError) { tunes.append(rx) }
    func disconnect() async {}
    func update(_ changes: @Sendable (inout DesiredStateController) -> Void) {}
    func setMicGain(_ gain: MicGain) {}
    func setTXLimits(_ limits: TXLimits) {}
    func prepareMicrophone() {}
    func setFreeDV(_ on: Bool) {}
    func startTransmitting() async throws(RadioError) {}
    func stopTransmitting() {}
    func tune(to memory: ChannelMemory) throws(RadioError) {}
    func transmitAX25(_ frame: [UInt8], frequency: Float) throws(RadioError) {}
    func sendAccessTone(_ tone: AccessTone) async throws(RadioError) -> AccessToneResult { .finished }
    func startScan(_ memories: [ChannelMemory]) throws(RadioError) {}
    func stopScan() {}
}

/// The two VFOs, the up and down buttons and the name of what is tuned (ADR-0090).
@MainActor
@Suite("Radio view model: VFOs")
struct RadioViewModelVFOTests {
    func eventually(_ model: RadioViewModel, _ condition: (RadioViewModel) -> Bool) async -> Bool {
        await RadioViewModelTests.eventually(model, condition)
    }

    func model(_ store: MemorySettingsStore, repository: SwiftDataMemoryRepository? = nil) -> RadioViewModel {
        RadioViewModel(
            makeController: { _, rxAudio in
                let clock = ManualClock()
                let transport = SimulatorTransport(simulator: RadioSimulator(scenario: .ble), clock: clock)
                return RadioController(transport: transport, clock: clock, rxAudio: rxAudio)
            },
            serialDevices: { [] },
            memories: repository,
            settings: store
        )
    }

    func connect(_ model: RadioViewModel) async {
        await model.connect()
        #expect(await eventually(model) { $0.isReady && $0.snapshot.isInSync })
    }

    func tuned(_ model: RadioViewModel, _ frequency: Float) async -> Bool {
        await eventually(model) {
            $0.snapshot.isInSync && $0.snapshot.desired.freqRx == frequency && $0.snapshot.desired.memoryId < 0
        }
    }

    func enter(_ text: String, in model: RadioViewModel) async {
        model.frequencyText = text
        await model.applyFrequency()
    }

    static func memories() -> [ChannelMemory] {
        [
            ChannelMemory(name: "One", frequency: 145.5),
            ChannelMemory(name: "UHF", frequency: 439.1),
            ChannelMemory(name: "Two", frequency: 145.6, group: "Group"),
            ChannelMemory(name: "Three", frequency: 145.7, group: "Group"),
        ]
    }

    func withMemories(_ store: MemorySettingsStore = MemorySettingsStore()) async throws -> RadioViewModel {
        let model = model(store, repository: try SwiftDataMemoryRepository.inMemory())
        for memory in Self.memories() {
            await model.save(memory)
        }
        await connect(model)
        return model
    }

    func named(_ name: String, in model: RadioViewModel) throws -> ChannelMemory {
        try #require(model.memories.first { $0.name == name })
    }

    @Test("without a choice, VFO A is active and both stand on the module's default")
    func defaults() {
        let model = model(MemorySettingsStore())
        #expect(model.activeVFO == .a)
        #expect(model.shownVFO == .a)
        #expect(model.tuningTitle == "VFO A")
        #expect(model.vfoFrequency(.a) == 144)
        #expect(model.vfoFrequency(.b) == 144)
        #expect(model.vfoText(.b) == "144.0000 MHz")
        #expect(!model.canSelectVFO)
        #expect(!model.canStepUpDown)
    }

    @Test("tuning changes the active VFO only, choosing the other tunes to it, and both stay")
    func twoVFOs() async {
        let store = MemorySettingsStore()
        let model = model(store)
        await connect(model)
        await enter("145.55", in: model)
        #expect(await tuned(model, 145.55))
        #expect(model.vfoFrequency(.a) == 145.55)
        #expect(model.vfoFrequency(.b) == 144)
        await model.selectVFO(.b)
        #expect(model.tuningTitle == "VFO B")
        #expect(await tuned(model, 144))
        #expect(model.frequencyText == "144.0000")
        await model.stepFrequency(digit: 100_000, by: 1)
        #expect(await tuned(model, 144.1))
        #expect(model.vfoFrequency(.a) == 145.55)
        #expect(model.vfoFrequency(.b) == 144.1)
        await model.selectVFO(.a)
        #expect(await tuned(model, 145.55))
        #expect(model.frequencyText == "145.5500")
        let saved = store.settings
        #expect(saved.vfoA == 145.55)
        #expect(saved.vfoB == 144.1)
        #expect(saved.activeVFO == .a)
    }

    @Test("the stored VFOs and the active one come back at the start")
    func stored() {
        var settings = AppSettings()
        settings.vfoA = 145.55
        settings.vfoB = 146.52
        settings.activeVFO = .b
        let model = model(MemorySettingsStore(settings))
        #expect(model.activeVFO == .b)
        #expect(model.vfoFrequency(.a) == 145.55)
        #expect(model.vfoFrequency(.b) == 146.52)
    }

    @Test("a VFO outside the module's range stands on its default")
    func outOfRange() async {
        var settings = AppSettings()
        settings.vfoB = 439.1
        let model = model(MemorySettingsStore(settings))
        await connect(model)
        await model.selectVFO(.b)
        #expect(await tuned(model, 144))
    }

    @Test("a memory leaves both VFOs, is shown by its name, and a VFO leaves the memory")
    func memory() async throws {
        let model = try await withMemories()
        await enter("145.55", in: model)
        #expect(await tuned(model, 145.55))
        await model.tune(to: try named("One", in: model))
        #expect(await eventually(model) { $0.tuningTitle == "One" })
        #expect(model.shownVFO == nil)
        #expect(model.vfoFrequency(.a) == 145.55)
        await model.selectVFO(.a)
        #expect(await tuned(model, 145.55))
        #expect(model.tuningTitle == "VFO A")
        #expect(model.shownVFO == .a)
    }

    @Test("a memory without a name in the list is shown as Memory")
    func deletedMemory() async throws {
        let model = try await withMemories()
        let memory = try named("One", in: model)
        await model.tune(to: memory)
        await model.delete(memory)
        #expect(model.tuningTitle == "Memory")
    }

    @Test("up and down step the VFO by one channel and stop at the limits")
    func stepVFO() async {
        let model = model(MemorySettingsStore())
        await connect(model)
        #expect(model.canStepUpDown)
        #expect(model.upLabel == "Frequency up")
        #expect(model.downLabel == "Frequency down")
        await model.stepUpDown(1)
        #expect(await tuned(model, 144.025))
        await model.stepUpDown(-1)
        #expect(await tuned(model, 144))
        await enter("134", in: model)
        #expect(await tuned(model, 134))
        await model.stepUpDown(-1)
        #expect(model.frequencyText == "134.0000")
    }

    @Test("in memory mode up and down go through the receivable memories of the group and wrap around")
    func stepMemories() async throws {
        let model = try await withMemories()
        await model.tune(to: try named("One", in: model))
        #expect(model.upLabel == "Next memory")
        #expect(model.downLabel == "Previous memory")
        await model.stepUpDown(1)
        #expect(model.activeMemoryName == "Two")
        await model.stepUpDown(1)
        await model.stepUpDown(1)
        #expect(model.activeMemoryName == "One")
        await model.stepUpDown(-1)
        #expect(model.activeMemoryName == "Three")
        model.selectedGroup = "Group"
        await model.stepUpDown(1)
        #expect(model.activeMemoryName == "Two")
    }

    @Test("from a memory outside the group, up goes to the first and down to the last")
    func stepIntoGroup() async throws {
        let model = try await withMemories()
        await model.tune(to: try named("One", in: model))
        model.selectedGroup = "Group"
        await model.stepUpDown(-1)
        #expect(model.activeMemoryName == "Three")
        await model.tune(to: try named("One", in: model))
        await model.stepUpDown(1)
        #expect(model.activeMemoryName == "Two")
    }

    @Test("neighbours of a list")
    func neighbour() {
        let memories = [
            ChannelMemory(id: 1, name: "a", frequency: 145), ChannelMemory(id: 2, name: "b", frequency: 146),
        ]
        #expect(MemoryStep.neighbour(in: [], of: 1, by: 1) == nil)
        #expect(MemoryStep.neighbour(in: memories, of: 2, by: 1)?.id == 1)
        #expect(MemoryStep.neighbour(in: memories, of: 9, by: 1)?.id == 1)
        #expect(MemoryStep.neighbour(in: memories, of: 9, by: -1)?.id == 2)
    }

    @Test("the VFOs and the steps wait while transmitting and scanning; choosing a VFO ends a scan")
    func blocked() async throws {
        let model = try await withMemories()
        model.callsign = "N0CALL"
        await model.toggleScan()
        #expect(model.isScanning)
        #expect(!model.canStepUpDown)
        await model.stepUpDown(1)
        #expect(model.isScanning)
        #expect(model.canSelectVFO)
        await model.selectVFO(.b)
        #expect(!model.isScanning)
        #expect(await tuned(model, 144))
    }

    @Test("a radio that was never tuned starts on the active VFO")
    func seed() async {
        for (module, expected) in [(RFModuleType.sa818VHF, Float(144)), (.sa818UHF, 435)] {
            let controller = UnconfiguredController(module)
            let model = RadioViewModel(makeController: { _, _ in controller }, serialDevices: { [] })
            await model.connect()
            #expect(await KV4PTestSupport.eventually { await controller.tunes == [expected] })
        }
    }

    @Test("connecting a radio of the other band or the simulator leaves the stored VFO")
    func connectingKeeps() async {
        var settings = AppSettings()
        settings.vfoA = 145.55
        let store = MemorySettingsStore(settings)
        let controller = UnconfiguredController(.sa818UHF)
        let model = RadioViewModel(makeController: { _, _ in controller }, serialDevices: { [] }, settings: store)
        await model.connect()
        #expect(await eventually(model) { $0.isReady })
        #expect(await KV4PTestSupport.eventually { await controller.tunes == [435] })
        #expect(store.settings.vfoA == 145.55)
        let simulator = self.model(store)
        await connect(simulator)
        #expect(await tuned(simulator, 145.55) || store.settings.vfoA == 145.55)
        #expect(store.settings.vfoA == 145.55)
    }

    @Test("the squelch cannot change while the radio transmits, also not for the app")
    func squelchOnAir() async {
        let controller = ScriptedController()
        let model = RadioViewModel(makeController: { _, _ in controller }, serialDevices: { [] })
        await model.connect()
        #expect(await eventually(model) { $0.canChangeSquelch })
        var onAir = ScriptedController.ready(2)
        var radio = onAir.desired
        radio.flags.insert(.txActive)
        onAir.deviceState = DeviceState(radio: radio, radioModuleStatus: .found, mode: .tx)
        controller.sent.yield(onAir)
        #expect(await eventually(model) { $0.isOnAir })
        #expect(!model.canChangeSquelch)
    }

    @Test("a radio on another frequency than the stored VFO shows neither VFO")
    func otherFrequency() async {
        var settings = AppSettings()
        settings.vfoA = 145.55
        let store = MemorySettingsStore(settings)
        let model = self.model(store)
        await connect(model)
        #expect(await eventually(model) { $0.snapshot.desired.flags.contains(.radioConfigValid) })
        #expect(model.shownVFO == nil)
        #expect(model.tuningTitle == "Simplex")
        await model.selectVFO(.a)
        #expect(model.shownVFO == .a)
    }
}
