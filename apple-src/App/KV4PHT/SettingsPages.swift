import KV4PAPRS
import KV4PAudio
import KV4PProtocol
import KV4PRadio
import KV4PSimulator
import SwiftUI

/// The pages of the settings (ADR-0048), in the order the overview shows them.
enum SettingsPage: CaseIterable, Identifiable {
    case station, pages, radio, transmit, audio, aprs, sstv, memories, simulator, logging

    var id: Self { self }

    var title: String {
        switch self {
        case .station: "Station"
        case .pages: "Pages"
        case .radio: "Radio"
        case .transmit: "Transmit"
        case .audio: "Audio"
        case .aprs: "APRS"
        case .sstv: "SSTV"
        case .memories: "Memories"
        case .simulator: "Simulator"
        case .logging: "Logging"
        }
    }

    var systemImage: String {
        switch self {
        case .station: "person.crop.circle"
        case .pages: "rectangle.stack"
        case .radio: "antenna.radiowaves.left.and.right"
        case .transmit: "mic"
        case .audio: "speaker.wave.2"
        case .aprs: "location"
        case .sstv: PageSymbol.sstv
        case .memories: "list.bullet"
        case .simulator: "testtube.2"
        case .logging: "doc.text.magnifyingglass"
        }
    }
}

/// The parts of the app that can go, for a simpler app (ADR-0066).
struct PagesSettings: View {
    @Bindable var model: RadioViewModel

    var body: some View {
        Form {
            Section {
                Toggle("APRS", isOn: $model.isAPRSEnabled)
                    .explained(ControlHelp.aprsPages)
                    .accessibilityIdentifier("toggle-APRS")
                Toggle("Map", isOn: $model.isMapEnabled)
                    .explained(ControlHelp.mapPage)
                    .accessibilityIdentifier("toggle-Map")
                Toggle("SSTV", isOn: Bindable(model.sstv).isEnabled)
                    .explained(ControlHelp.sstvPage)
                    .accessibilityIdentifier("toggle-SSTV")
            }
        }
    }
}

/// Your callsign and whether the app may transmit (ADR-0047).
struct StationSettings: View {
    @Bindable var model: RadioViewModel
    /// The callsign as typed; the model keeps it normalised in the settings.
    @State private var callsign = ""

    var body: some View {
        Form {
            Section {
                LabeledContent("Your callsign") {
                    TextField("Your callsign", text: $callsign, prompt: Text("Enter callsign"))
                        .labelsHidden()
                        .multilineTextAlignment(.trailing)
                        #if os(iOS)
                            .textInputAutocapitalization(.characters)
                            .autocorrectionDisabled()
                        #endif
                        .onChange(of: callsign) { model.callsign = callsign }
                }
                if let warning = model.stationWarning {
                    Label(warning, systemImage: "exclamationmark.triangle")
                        .font(.footnote)
                        .foregroundStyle(Color.strongRed)
                }
                Toggle("Listen only", isOn: $model.isListenOnly)
                    .explained(ControlHelp.listenOnly)
            }
            Section {
                Toggle("iCloud sync", isOn: $model.isSettingsSyncEnabled)
                    .explained(ControlHelp.settingsSync)
                if let hint = model.settingsSyncHint {
                    Text(hint).font(.footnote).foregroundStyle(Color.strongSecondary)
                }
                if model.isSettingsSyncEnabled {
                    lastSync("Settings last synced", model.lastSettingsSync)
                    lastSync("Memories and SSTV templates last synced", model.lastMemorySync)
                }
            } header: {
                Text("iCloud").foregroundStyle(Color.strongSecondary)
            }
        }
        .onAppear { callsign = model.callsign }
        .onChange(of: model.callsign) { callsign = model.callsign }
    }

    private func lastSync(_ title: String, _ date: Date?) -> some View {
        LabeledContent(title) {
            if let date {
                Text(date, format: .dateTime.day().month().hour().minute())
            } else {
                Text("Not yet")
            }
        }
    }
}

/// A section that needs a radio; without one, it stays and says so.
private struct RadioSection<Rows: View>: View {
    let title: String
    let model: RadioViewModel
    @ViewBuilder let rows: Rows

    var body: some View {
        Section {
            if model.isReady {
                rows
            } else {
                Text("Not available while no radio is connected.").foregroundStyle(Color.strongSecondary)
            }
        } header: {
            Text(title).foregroundStyle(Color.strongSecondary)
        }
    }
}

/// What the radio itself does: its channel, its audio filters, the limits of transmitting and its firmware.
struct RadioSettings: View {
    @Bindable var model: RadioViewModel
    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
    #endif

    /// A phone has it with the connection, on top of the settings.
    private var hasConnectAtStart: Bool {
        #if os(iOS)
            sizeClass != .compact
        #else
            true
        #endif
    }

    var body: some View {
        Form {
            if hasConnectAtStart {
                Section {
                    #if os(macOS)
                        // The main window connects where PTT stands; here the connection ends (ADR-0075).
                        ConnectButton(model: model)
                    #endif
                    ConnectAtStartToggle(model: model)
                } header: {
                    Text("Connection").foregroundStyle(Color.strongSecondary)
                }
            }
            RadioSection(title: "Channel", model: model) {
                Picker("Bandwidth", selection: $model.isWideBandwidth) {
                    Text("12.5 kHz").tag(false)
                    Text("25 kHz").tag(true)
                }
                .explained(ControlHelp.bandwidth)
                Stepper("Squelch \(model.squelch)", value: $model.squelch, in: SquelchMark.levels)
                    .disabled(!model.canChangeSquelch)
                    .explained(ControlHelp.squelch)
                if let warning = model.squelchWarning {
                    Label(warning, systemImage: "exclamationmark.triangle")
                        .font(.footnote)
                        .foregroundStyle(Color.strongRed)
                }
                Picker("TX tone (CTCSS)", selection: $model.txTone) {
                    ForEach(CTCSS.labels, id: \.self) { Text($0) }
                }
                .explained(ControlHelp.txTone)
                Picker("RX tone (CTCSS)", selection: $model.rxTone) {
                    ForEach(CTCSS.labels, id: \.self) { Text($0) }
                }
                .explained(ControlHelp.rxTone)
                Toggle("High power", isOn: $model.isHighPower)
                    .explained(ControlHelp.highPower)
                Picker("Voice mode", selection: $model.isFreeDV) {
                    Text("Analog").tag(false)
                    Text("FreeDV 2400B").tag(true)
                }
                .disabled(!model.supportsFreeDV)
                .explained(ControlHelp.voiceMode)
                if !model.supportsFreeDV {
                    Text("The firmware of this radio has no FreeDV 2400B modem.").foregroundStyle(Color.strongSecondary)
                }
            }
            RadioSection(title: "Audio filters", model: model) {
                Toggle("Pre-emphasis", isOn: $model.filters.preEmphasis)
                    .explained(ControlHelp.preEmphasis)
                Toggle("High-pass", isOn: $model.filters.highPass)
                    .explained(ControlHelp.highPass)
                Toggle("Low-pass", isOn: $model.filters.lowPass)
                    .explained(ControlHelp.lowPass)
            }
            Section {
                limitPicker("2 m from", $model.txLimits.min2m, TXLimits.min2mOptions)
                limitPicker("2 m to", $model.txLimits.max2m, TXLimits.max2mOptions)
                limitPicker("70 cm from", $model.txLimits.min70cm, TXLimits.min70cmOptions)
                limitPicker("70 cm to", $model.txLimits.max70cm, TXLimits.max70cmOptions)
                Text(ControlHelp.frequencyLimits).font(.footnote).foregroundStyle(Color.strongSecondary)
            } header: {
                Text("Frequency limits").foregroundStyle(Color.strongSecondary)
            }
            if model.firmwareText != nil || showsFirmwareUpdate {
                Section {
                    if let firmware = model.firmwareText {
                        Text(firmware).foregroundStyle(Color.strongSecondary)
                    }
                    if showsFirmwareUpdate {
                        FirmwareUpdateRow(model: model)
                    }
                } header: {
                    Text("Firmware").foregroundStyle(Color.strongSecondary)
                }
            }
        }
    }

    /// `SettingsActivity`'s TX frequency limits, in whole MHz.
    private func limitPicker(_ title: String, _ value: Binding<Float>, _ options: [Float]) -> some View {
        Picker(title, selection: value) {
            ForEach(options, id: \.self) { Text("\(Int($0)) MHz").tag($0) }
        }
    }

    private var showsFirmwareUpdate: Bool {
        model.canUpdateFirmware || model.firmwareUpdate != .idle || model.offersFirmwareSettings
    }
}

/// How the app transmits, and the tone that opens a repeater (ADR-0045); a memory can have its own tone.
struct TransmitSettings: View {
    @Bindable var model: RadioViewModel

    var body: some View {
        Form {
            RadioSection(title: "Transmit", model: model) {
                Toggle("Sticky PTT", isOn: $model.isStickyPTT)
                    .explained(ControlHelp.stickyPTT)
                Picker("Mic gain boost", selection: $model.micGain) {
                    ForEach(MicGain.allCases, id: \.self) { Text($0.label) }
                }
                .explained(ControlHelp.micGain)
            }
            Section {
                Picker("Tone", selection: $model.accessToneHz) {
                    Text("Off").tag(0)
                    ForEach(AccessTone.frequencies, id: \.self) { Text("\($0) Hz").tag($0) }
                }
                .explained(ControlHelp.accessTone)
                if model.accessToneHz > 0 {
                    Picker("Length", selection: $model.accessToneLengthMs) {
                        ForEach(AccessTone.lengthsMs, id: \.self) { Text(AccessTone.lengthLabel($0)).tag($0) }
                    }
                    Picker("Wait before the tone", selection: $model.accessToneWaitMs) {
                        ForEach(AccessTone.waitsMs, id: \.self) { Text("\($0) ms").tag($0) }
                    }
                }
            } header: {
                Text("Repeater access tone").foregroundStyle(Color.strongSecondary)
            }
        }
    }
}

/// The volume on a phone, which has no room for it in the header, and what other apps do while the radio is busy
/// (ADR-0043, ADR-0044).
struct AudioSettings: View {
    @Bindable var model: RadioViewModel
    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
    #endif

    var body: some View {
        Form {
            Section {
                #if os(iOS)
                    if sizeClass == .compact {
                        VolumeSlider(model: model)
                    }
                #endif
                if model.canChooseOtherAudio {
                    otherAudio
                }
            }
        }
    }

    @ViewBuilder private var otherAudio: some View {
        Picker("Other audio", selection: $model.otherAudioMode) {
            ForEach(model.otherAudioModes, id: \.self) { Text($0.label) }
        }
        .explained(ControlHelp.otherAudio)
        if model.otherAudioMode.changesOtherAudio {
            Picker("Resume after", selection: $model.otherAudioResumeSeconds) {
                ForEach(RadioViewModel.otherAudioResumeOptions, id: \.self) { Text("\($0) s") }
            }
        }
        if let warning = model.otherAudioMode.warning {
            Label(warning, systemImage: "exclamationmark.triangle")
                .font(.footnote)
                .foregroundStyle(Color.strongOrange)
        }
        if let hint = model.otherAudioHint {
            Text(hint).font(.footnote).foregroundStyle(Color.strongSecondary)
        }
        if model.otherAudioMode == .muteAll {
            Text(ControlHelp.muteAll).font(.footnote).foregroundStyle(Color.strongSecondary)
        }
    }
}

/// The position beacon, the list and the APRS network.
struct APRSSettings: View {
    @Bindable var model: RadioViewModel
    @State private var isAskingToDeleteStored = false
    @State private var isConfirmingDeleteAll = false

    /// Turning off asks what becomes of what is stored.
    private var keepsPackets: Binding<Bool> {
        Binding {
            model.isKeepingPackets
        } set: { isOn in
            model.isKeepingPackets = isOn
            if !isOn, model.storedPacketCount > 0 {
                isAskingToDeleteStored = true
            }
        }
    }

    static func retentionLabel(_ days: Int) -> String {
        switch days {
        case 0: "No limit"
        case 1: "1 day"
        case 365: "1 year"
        default: "\(days) days"
        }
    }

    var body: some View {
        Form {
            Section {
                NavigationLink {
                    APRSPacketsPage(model: model)
                } label: {
                    LabeledContent("Packets") {
                        Text("\(model.storedPacketCount) stored").foregroundStyle(Color.strongSecondary)
                    }
                }
            }
            Section {
                Toggle("Position beacon", isOn: $model.isBeaconEnabled)
                    .disabled(!model.canBeacon || !model.canSendOnAir)
                    .explained(ControlHelp.beacon)
                Picker("Every", selection: $model.beaconIntervalMinutes) {
                    ForEach(AppSettings.beaconIntervalOptions, id: \.self) { Text("\($0) min") }
                }
                .explained(ControlHelp.beaconInterval)
                if model.supportsBackgroundBeacon {
                    Toggle("Beacon in the background", isOn: $model.isBackgroundBeaconEnabled)
                        .explained(ControlHelp.backgroundBeacon)
                }
                if model.isDenied(.location) {
                    PermissionNotice(permission: .location)
                }
                Picker("Symbol", selection: $model.beaconSymbol) {
                    ForEach(APRSSymbol.allCases, id: \.self) { $0.menuLabel }
                }
                .explained(ControlHelp.symbol)
                Picker("Position accuracy", selection: $model.beaconAccuracy) {
                    ForEach(BeaconAccuracy.allCases, id: \.self) { Text($0.label) }
                }
                .explained(ControlHelp.accuracy)
                Picker("Beacon on", selection: $model.beaconFrequency) {
                    Text("Current frequency").tag(Float?.none)
                    ForEach(AppSettings.beaconFrequencyOptions, id: \.self) { frequency in
                        Text(model.shown(frequency) + " MHz").tag(Float?.some(frequency))
                    }
                }
                .explained(ControlHelp.beaconFrequency)
            } header: {
                Text("Position beacon").foregroundStyle(Color.strongSecondary)
            }
            Section {
                Picker("Units", selection: $model.units) {
                    ForEach(APRSUnits.allCases, id: \.self) { Text($0.label) }
                }
                .explained(ControlHelp.units)
            } header: {
                Text("List").foregroundStyle(Color.strongSecondary)
            }
            Section {
                if !model.canStorePackets {
                    Label(
                        "The packet store could not be opened, so no packets are kept.",
                        systemImage: "exclamationmark.triangle"
                    )
                    .foregroundStyle(Color.strongSecondary)
                }
                Toggle("Keep packets", isOn: keepsPackets)
                    .explained(ControlHelp.keepPackets)
                if model.isKeepingPackets {
                    Toggle("Keep internet packets", isOn: $model.keepsInternetPackets)
                        .explained(ControlHelp.keepInternetPackets)
                    Picker("Keep for", selection: $model.packetRetentionDays) {
                        ForEach(AppSettings.packetRetentionOptions, id: \.self) { days in
                            Text(Self.retentionLabel(days)).tag(days)
                        }
                    }
                    Picker("Keep messages for", selection: $model.messageRetentionDays) {
                        ForEach(AppSettings.messageRetentionOptions, id: \.self) { days in
                            Text(Self.retentionLabel(days)).tag(days)
                        }
                    }
                    .explained(ControlHelp.keepMessages)
                }
                Toggle("Notify about messages to me", isOn: $model.notifiesAboutMessages)
                    .explained(ControlHelp.notifyMessages)
                if model.notifiesAboutMessages, model.isDenied(.notifications) {
                    PermissionNotice(permission: .notifications)
                }
                LabeledContent("Stored packets") {
                    Text(model.storedPacketCount, format: .number).foregroundStyle(Color.strongSecondary)
                }
                Button("Delete all packets…", role: .destructive) { isConfirmingDeleteAll = true }
                    .strongDestructive()
                    .disabled(model.storedPacketCount == 0 && model.aprsEvents.isEmpty)
            } header: {
                Text("History").foregroundStyle(Color.strongSecondary)
            }
            Section {
                Toggle("Digipeat", isOn: $model.isDigipeatingEnabled)
                    .disabled(!model.canSendOnAir)
                    .explained(ControlHelp.digipeat)
                Toggle("iGate (report RF packets online)", isOn: $model.isIGateEnabled)
                    .disabled(!model.canUseInternetWithCallsign)
                    .explained(ControlHelp.iGate)
                Toggle("Show nearby APRS-IS packets", isOn: $model.isInternetFeedEnabled)
                    .disabled(!model.canUseInternetWithCallsign)
                    .explained(ControlHelp.internetFeed)
                if model.isIGateEnabled || model.isInternetFeedEnabled {
                    Label(
                        model.isInternetConnected ? "APRS-IS connected" : "Connecting to APRS-IS…",
                        systemImage: model.isInternetConnected ? "network" : "network.slash"
                    )
                    .foregroundStyle(Color.strongSecondary)
                }
            } header: {
                Text("Network").foregroundStyle(Color.strongSecondary)
            }
        }
        .alert("Delete the stored packets?", isPresented: $isAskingToDeleteStored) {
            Button("Keep", role: .cancel) {}
            Button("Delete", role: .destructive) { model.deleteAllAPRSEvents() }
        } message: {
            Text("No new packets are stored from now on.")
        }
        .alert("Delete all packets?", isPresented: $isConfirmingDeleteAll) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive) { model.deleteAllAPRSEvents() }
        } message: {
            Text("This removes all packets of the list, also those stored.")
        }
    }
}

/// The simulated radio: its properties take effect at the next connection; the rest acts on the running one.
struct SimulatorSettings: View {
    @Bindable var model: RadioViewModel
    /// The mode of the next simulated SSTV image.
    @State private var sstvMode = SSTVEncoder.Mode.robot36

    var body: some View {
        Form {
            Section {
                Picker("Band", selection: $model.simulatorSettings.band) {
                    ForEach(SimulatedBand.allCases, id: \.self) { Text($0.label) }
                }
                Picker("Firmware", selection: $model.simulatorSettings.firmware) {
                    ForEach(SimulatedFirmware.allCases, id: \.self) { Text($0.label) }
                }
                Toggle("Power switch", isOn: $model.simulatorSettings.hasPowerSwitch)
                Toggle("SA818 module found", isOn: $model.simulatorSettings.hasRadioModule)
                Toggle("Radio answers", isOn: $model.simulatorSettings.answers)
            } header: {
                Text("Simulated radio").foregroundStyle(Color.strongSecondary)
            } footer: {
                Text(
                    model.canConnect
                        ? "These take effect at the next connection." : "Disconnect to change these settings."
                )
                .foregroundStyle(Color.strongSecondary)
            }
            .disabled(!model.canConnect)
            // The actions stay visible without a connection, so that one can see that they exist.
            Section {
                Picker("Received signal", selection: $model.simulatedSignal) {
                    Text("None").tag(SimulatedSignal?.none)
                    ForEach(SimulatedSignal.allCases, id: \.self) { Text($0.label).tag(SimulatedSignal?.some($0)) }
                }
                .disabled(model.isSignalRampRunning)
                Button(model.isSignalRampRunning ? "Stop signal ramp" : "Ramp signal up and down") {
                    model.toggleSignalRamp()
                }
                Button("Lose connection") { model.loseSimulatedConnection() }
                Picker("Answer to messages", selection: $model.simulatedMessageAnswer) {
                    ForEach(SimulatedMessageAnswer.allCases, id: \.self) { Text($0.label) }
                }
                .explained(ControlHelp.simulatedAnswer)
                if model.simulatedMessageAnswer == .acknowledgeAndReply {
                    Picker("Reply after", selection: $model.simulatedReplyDelaySeconds) {
                        ForEach(AppSettings.simulatedReplyDelayOptions, id: \.self) { seconds in
                            Text(seconds < 60 ? "\(seconds) s" : "\(seconds / 60) min").tag(seconds)
                        }
                    }
                    .explained(ControlHelp.simulatedReplyDelay)
                }
                ForEach(SimulatedPacket.allCases, id: \.self) { packet in
                    Button("Receive APRS \(packet.label.lowercased())") { model.simulatePacket(packet) }
                }
                // A picker and a button: a menu in a form on the Mac shows a pop-up without a name.
                Picker("SSTV mode", selection: $sstvMode) {
                    ForEach(SSTVEncoder.Mode.allCases, id: \.self) { Text($0.label) }
                }
                Button("Receive SSTV image") { model.simulateSSTV(sstvMode) }
                    .explained(ControlHelp.simulatedSSTV)
                Button("Stop SSTV image") { model.stopSimulatedSSTV() }
                    .explained(ControlHelp.stopSimulatedSSTV)
            } header: {
                Text("Simulator actions").foregroundStyle(Color.strongSecondary)
            } footer: {
                if !model.canSimulateSignal {
                    Text("Available while the simulated radio is connected.").foregroundStyle(Color.strongSecondary)
                }
            }
            .disabled(!model.canSimulateSignal)
        }
    }
}

/// The received SSTV images (ADR-0063).
struct SSTVSettings: View {
    let model: RadioViewModel
    @State private var isConfirmingDeleteAll = false

    var body: some View {
        @Bindable var sstv = model.sstv
        Form {
            Section {
                Toggle("Notify about images", isOn: $sstv.notifies)
                    .explained(ControlHelp.notifySSTV)
                if sstv.notifies, model.isDenied(.notifications) {
                    PermissionNotice(permission: .notifications)
                }
            }
            Section {
                if !sstv.canStore {
                    Label(
                        "The image store could not be opened, so no images are kept.",
                        systemImage: "exclamationmark.triangle"
                    )
                    .foregroundStyle(Color.strongSecondary)
                }
                Picker("Keep images for", selection: $sstv.retentionDays) {
                    ForEach(SSTVReception.retentionOptions, id: \.self) { days in
                        Text(APRSSettings.retentionLabel(days)).tag(days)
                    }
                }
                .explained(ControlHelp.keepSSTV)
                LabeledContent("Stored images") {
                    Text(sstv.items.count, format: .number).foregroundStyle(Color.strongSecondary)
                }
                Button("Delete all images…", role: .destructive) { isConfirmingDeleteAll = true }
                    .strongDestructive()
                    .disabled(sstv.items.isEmpty)
            } header: {
                Text("Images").foregroundStyle(Color.strongSecondary)
            }
        }
        .alert("Delete all images?", isPresented: $isConfirmingDeleteAll) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive) { sstv.deleteAll() }
        } message: {
            Text("This removes all received SSTV images from this device.")
        }
    }
}
