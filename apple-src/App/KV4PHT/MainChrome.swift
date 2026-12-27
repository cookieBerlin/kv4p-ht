import KV4PAudio
import KV4PRadio
import SwiftUI

#if os(iOS)
    import CoreHaptics
#endif

extension View {
    /// With room for it, the title and the settings button around the memories and APRS (ADR-0040).
    /// - Parameter settingsPath: iPhone and iPad: the stack the settings open in.
    func mainChrome(
        _ model: RadioViewModel,
        title: String,
        settingsPath: Binding<[SettingsDestination]> = .constant([])
    ) -> some View {
        navigationTitle(title)
            #if os(iOS)
                .navigationBarTitleDisplayMode(.inline)
                .modifier(TitleBesideVerticalBars())
            #endif
            .modifier(SettingsEntry(model: model, path: settingsPath))
    }
}

/// With room for it, the memories with what belongs to them: the header above, PTT and the status below. The bars stand
/// above and below the list rather than over it, so that nothing scrolls out of sight behind them, as on a phone
/// (ADR-0062). Beside APRS or the map, the column has a fixed width, and they reach to the top beside it (ADR-0074).
struct MainColumn: View {
    /// Room for the frequency with its unit and the volume, and for the names of the memories.
    static let width: CGFloat = 400

    let model: RadioViewModel

    var body: some View {
        VStack(spacing: 0) {
            VStack(spacing: 0) {
                RadioHeader(model: model)
                Divider()
            }
            .background(Color.opaqueBar)
            MemoriesView(model: model).frame(maxHeight: .infinity)
            // Without a connection, the radio is chosen and connected where PTT stands (ADR-0075).
            BottomBar(model: model, showsPTT: true)
        }
    }
}

#if os(iOS)
    /// Where the system puts the toolbar at the side, as an open iPhone Duo does, the title alone would keep a row at
    /// the top; it goes, and the row with it (ADR-0071).
    private struct TitleBesideVerticalBars: ViewModifier {
        @Environment(\.verticalBarEdge) private var barEdge

        func body(content: Content) -> some View {
            if barEdge == nil {
                content
            } else {
                content.toolbar(removing: .title)
            }
        }
    }
#endif

/// The way to the settings. On iPhone and iPad, a reply from their packets page comes back from them, to write it.
private struct SettingsEntry: ViewModifier {
    let model: RadioViewModel
    @Binding var path: [SettingsDestination]

    func body(content: Content) -> some View {
        content
            .toolbar {
                #if os(macOS)
                    SettingsLink { Label("Settings", systemImage: "gearshape") }
                #else
                    Button("Settings", systemImage: "gearshape") { path = [.overview] }
                #endif
            }
            #if os(iOS)
                .onChange(of: model.aprsReplyCount) { path = [] }
                .onChange(of: model.chatRequestCount) { path = [] }
            #endif
    }
}

/// The frequency and the S-meter, as at the top of the Android app; the connection stands where PTT does (ADR-0075).
struct RadioHeader: View {
    @Bindable var model: RadioViewModel
    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
        @Environment(\.verticalSizeClass) private var heightClass
    #endif
    @Environment(\.dynamicTypeSize) private var textSize
    /// The level while the squelch mark is being dragged (ADR-0050).
    @State private var draggedSquelch: Int?
    /// The room for the level beside the bars, which grows with the text.
    @ScaledMetric(relativeTo: .footnote) private var levelWidth = 68

    private var squelchLevel: Binding<Double> {
        Binding {
            Double(model.squelch)
        } set: {
            model.changeSquelch(to: Int($0.rounded()))
        }
    }

    private var squelchRange: ClosedRange<Double> {
        Double(SquelchMark.levels.lowerBound)...Double(SquelchMark.levels.upperBound)
    }

    private var isCompact: Bool {
        #if os(iOS)
            sizeClass == .compact
        #else
            false
        #endif
    }

    /// A phone on its side: the VFOs and the squelch stand beside the S-meter, to leave room below.
    private var isShort: Bool {
        #if os(iOS)
            heightClass == .compact
        #else
            false
        #endif
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            // Where the height is short, the title and the lights stand in the line of the frequency.
            if !isTitleInFrequencyRow {
                titleRow
            }
            frequency
            if isShort {
                HStack {
                    vfoButtons
                    meter
                    squelchMenu(withSymbol: true)
                }
            } else {
                meter
                // With large text on a narrow screen, the squelch goes without its symbol to stay on the line.
                ViewThatFits(in: .horizontal) {
                    controlRow(withSymbol: true)
                    controlRow(withSymbol: false)
                }
                .dynamicTypeSize(...DynamicTypeSize.accessibility1)
            }
            if !isCompact {
                VolumeSlider(model: model)
            }
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
        // Like an instrument, with the frequency in a size of its own: larger text would push the unit and the band
        // off the line and take the room of the lists below.
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    private var isTitleInFrequencyRow: Bool {
        isShort && !textSize.isAccessibilitySize
    }

    /// The VFO or the memory the radio is on, and the lights; with the accessibility text sizes one below the other.
    @ViewBuilder private var titleRow: some View {
        if textSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 4) {
                title
                ViewThatFits(in: .horizontal) {
                    HStack { lights }
                    VStack(alignment: .leading) { lights }
                }
                disconnect
            }
        } else {
            HStack(alignment: .firstTextBaseline) {
                title
                Spacer()
                lights
                disconnect
            }
        }
    }

    private var title: some View {
        Text(model.tuningTitle).font(.headline).lineLimit(1)
    }

    /// With room for it, the connection ends here or in the settings; without one, it is made where PTT stands
    /// (ADR-0075).
    @ViewBuilder private var disconnect: some View {
        if model.isReady, !isCompact {
            Button {
                Task { await model.disconnect() }
            } label: {
                Label("Disconnect", systemImage: "eject")
                    #if os(iOS)
                        // A finger needs 44 pt; the line keeps its height, so the frequency stays put.
                        .frame(minHeight: 44)
                        .contentShape(.rect)
                    #endif
            }
            .buttonStyle(.borderless)
            .font(.callout)
            #if os(iOS)
                .padding(.vertical, -12)
                // The system's blue is too faint for this small text on the grey of the header (ADR-0062).
                .tint(Color.strongAccent)
            #endif
            .help(ControlHelp.disconnect)
        }
    }

    private func controlRow(withSymbol: Bool) -> some View {
        HStack {
            vfoButtons
            Spacer(minLength: 8)
            squelchMenu(withSymbol: withSymbol)
        }
    }

    private var meter: some View {
        HStack {
            SMeterBars(
                value: model.sMeter,
                squelch: model.isReady ? model.squelch : nil,
                canDrag: model.canChangeSquelch,
                draggedSquelch: $draggedSquelch,
                onRelease: model.changeSquelch(to:)
            )
            // Here the finger does not cover the level. The width stays, so that the bars do not move under it.
            Text(draggedSquelch.map { "Squelch \($0)" } ?? model.sMeterText)
                .font(.footnote.monospacedDigit())
                .fontWeight(draggedSquelch == nil ? .regular : .semibold)
                .foregroundStyle(draggedSquelch == nil ? Color.strongSecondary : .primary)
                .lineLimit(1)
                .frame(width: levelWidth, alignment: .trailing)
        }
        // A slider of the squelch to VoiceOver, which the Mac needs to know what kind of element it is.
        .accessibilityRepresentation {
            Slider(value: squelchLevel, in: squelchRange, step: 1) { Text("S-meter") }
        }
        .accessibilityLabel("S-meter")
        .accessibilityValue(model.isReady ? "\(model.sMeterText), squelch \(model.squelch)" : model.sMeterText)
        .help(ControlHelp.meter)
    }

    /// Whether the radio receives or transmits, and whether APRS sends by itself: a symbol and a word each, never the
    /// colour alone.
    private var lights: some View {
        Group {
            light(
                model.radioIndicator.title,
                systemImage: radioSymbol,
                color: radioColor,
                label: "Receive and transmit",
                value: model.radioIndicator.spoken,
                id: "radio-indicator"
            )
            if let aprs = model.aprsIndicator {
                light(
                    aprs.title,
                    systemImage: symbol(for: aprs),
                    color: color(for: aprs),
                    label: "APRS",
                    value: model.aprsIndicatorText ?? aprs.spoken,
                    id: "aprs-indicator"
                )
            }
        }
    }

    private func light(
        _ title: String,
        systemImage: String,
        color: Color,
        label: String,
        value: String,
        id: String
    ) -> some View {
        HStack(spacing: 4) {
            // All symbols in the width of the widest at any text size, so that nothing moves as they change.
            Image(systemName: "dot.radiowaves.left.and.right").hidden()
                .overlay { Image(systemName: systemImage).foregroundStyle(color) }
            Text(title)
        }
        .font(.caption.weight(.semibold))
        .fixedSize()
        .help(value)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(value)
        // Only to read: not a control with a hit area of its own.
        .accessibilityAddTraits(.isStaticText)
        .accessibilityIdentifier(id)
    }

    private var radioSymbol: String {
        switch model.radioIndicator {
        case .noRadio, .idle: "circle"
        case .rx, .tx: "circle.fill"
        case .waiting: "hourglass"
        }
    }

    private var radioColor: Color {
        switch model.radioIndicator {
        case .noRadio, .idle: Color.strongSecondary
        case .rx: Color.strongGreen
        case .tx: Color.strongRed
        case .waiting: Color.strongOrange
        }
    }

    private func symbol(for indicator: APRSIndicator) -> String {
        switch indicator {
        case .off: "circle"
        case .on: "circle.fill"
        case .flash: "dot.radiowaves.left.and.right"
        }
    }

    private func color(for indicator: APRSIndicator) -> Color {
        switch indicator {
        case .off: Color.strongSecondary
        case .on: Color.strongGreen
        case .flash: Color.strongOrange
        }
    }

    private var vfoButtons: some View {
        HStack(spacing: 8) {
            ForEach(VFO.allCases, id: \.self) { vfoButton($0) }
        }
    }

    /// The system's button styles keep the contrast, filled for the VFO the radio is on.
    @ViewBuilder private func vfoButton(_ vfo: VFO) -> some View {
        let isSelected = model.shownVFO == vfo
        let button = Button {
            Task { await model.selectVFO(vfo) }
        } label: {
            // A check mark besides the fill, so that the choice does not show by colour alone.
            HStack(spacing: 2) {
                if isSelected {
                    Image(systemName: "checkmark").font(.caption.weight(.bold))
                }
                Text(vfo.label).font(.headline)
            }
            #if os(iOS)
                .frame(minWidth: 24, minHeight: 32)
            #endif
        }
        .controlSize(.large)
        .disabled(!model.canSelectVFO)
        .help(model.vfoText(vfo))
        .accessibilityLabel(vfo.name)
        .accessibilityValue(model.vfoText(vfo))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityIdentifier("vfo-\(vfo.rawValue)")
        if isSelected {
            button.buttonStyle(.borderedProminent)
        } else {
            button.buttonStyle(.bordered)
        }
    }

    /// The squelch with a control that is seen; the mark on the S-meter stays.
    private func squelchMenu(withSymbol: Bool) -> some View {
        Menu {
            Picker("Squelch", selection: Binding(get: { model.squelch }, set: { model.changeSquelch(to: $0) })) {
                ForEach(Array(SquelchMark.levels), id: \.self) { level in
                    Text("\(level)").tag(level)
                }
            }
        } label: {
            Group {
                if withSymbol {
                    Label(model.squelchButtonTitle, systemImage: "slider.horizontal.3")
                } else {
                    Text(model.squelchButtonTitle)
                }
            }
            #if os(iOS)
                .frame(minHeight: 32)
            #endif
        }
        .buttonStyle(.bordered)
        .controlSize(.large)
        .fixedSize()
        .disabled(!model.canChangeSquelch)
        .help(ControlHelp.squelch)
        .accessibilityIdentifier("squelch")
    }

    /// A phone and the column of an iPad are about as wide and also hold − and +; the Mac has the room for more.
    private var frequencySize: CGFloat {
        #if os(iOS)
            34
        #else
            40
        #endif
    }

    private var frequency: some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            FrequencyField(model: model, size: frequencySize)
                .dynamicTypeSize(...DynamicTypeSize.large)
            // An instrument, like the frequency in its size of its own: with a larger unit, the line no longer
            // fits a phone or the column of an iPad and is cut off at both ends.
            Text("MHz").foregroundStyle(Color.strongSecondary).fixedSize()
                .dynamicTypeSize(...DynamicTypeSize.large)
            if isTitleInFrequencyRow {
                title.padding(.leading, 8)
                Spacer()
                lights
                disconnect
            } else {
                Spacer()
            }
            FrequencyStepButtons(model: model)
                .dynamicTypeSize(...DynamicTypeSize.large)
        }
    }
}

/// The choice of radio; while connected, it stays as it is.
struct RadioPicker: View {
    @Bindable var model: RadioViewModel

    var body: some View {
        Picker("Radio", selection: $model.selectedConnection) {
            ForEach(model.connections) { Text($0.label).tag($0) }
        }
        .disabled(!model.canConnect || model.firmwareUpdate.isRunning)
    }
}

/// Connect, cancel while connecting, or disconnect while connected (ADR-0075).
struct ConnectButton: View {
    let model: RadioViewModel

    var body: some View {
        Button(model.connectionAction.title) { Task { await model.runConnectionAction() } }
            .disabled(model.connectionAction == .connect && !model.canStartConnection)
    }
}

/// Where PTT stands while no radio is connected: the status or the last error, the choice of radio and the way to
/// connect, or to cancel while connecting (ADR-0075).
struct ConnectionPanel: View {
    let model: RadioViewModel

    var body: some View {
        VStack(spacing: 8) {
            StatusLine(model: model)
            AdaptiveStack(spacing: 8) {
                // The picker keeps its name for VoiceOver; on iPhone and iPad it shows only the radio chosen.
                Text("Radio").foregroundStyle(Color.strongSecondary).accessibilityHidden(true)
                RadioPicker(model: model).labelsHidden()
                Spacer(minLength: 0)
            }
            action
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }

    @ViewBuilder private var action: some View {
        let button = Button {
            Task { await model.runConnectionAction() }
        } label: {
            Text(model.connectionAction.title).frame(maxWidth: .infinity, minHeight: 32)
        }
        .disabled(model.connectionAction == .connect && !model.canStartConnection)
        .controlSize(.large)
        // For the UI tests, beside the button of the settings with the same name.
        .accessibilityIdentifier("connection-action")
        if model.connectionAction == .connect {
            button.buttonStyle(.borderedProminent).keyboardShortcut(.defaultAction)
        } else {
            button.buttonStyle(.bordered)
        }
    }
}

/// The S-meter as a row of bars, as in the Android app. A line a little higher than the bars shows the squelch level, and
/// dragging on the bars moves it (ADR-0050).
private struct SMeterBars: View {
    private static let spacing: CGFloat = 2
    private static let markWidth: CGFloat = 2
    private static let markOverhang: CGFloat = 6
    private static let arrowWidth: CGFloat = 8
    private static let arrowHeight: CGFloat = 5
    /// A larger mark shows that it is held, also where nothing vibrates.
    private static let heldArrowScale: CGFloat = 1.3
    /// On a touch screen, a short hold tells the drag from a touch that only passes by.
    private static let holdSeconds = 0.3

    let value: Int
    let squelch: Int?
    let canDrag: Bool
    @Binding var draggedSquelch: Int?
    let onRelease: (Int) -> Void
    /// Ends by itself when the drag ends, also when it is cancelled.
    @GestureState private var dragLevel: Int?
    /// The released level, until the model has it, so that the mark does not jump back in between.
    @State private var releasedLevel: Int?
    @State private var barsWidth: CGFloat = 0
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        HStack(spacing: Self.spacing) {
            ForEach(0..<RadioViewModel.sMeterBarCount, id: \.self) { bar in
                RoundedRectangle(cornerRadius: 1)
                    .fill(bar < value ? color(of: SMeterZone(bar: bar)) : Color.secondary.opacity(0.25))
                    .frame(height: 16)
            }
        }
        .overlay {
            GeometryReader { geometry in
                if let squelch {
                    let level = dragLevel ?? releasedLevel ?? squelch
                    VStack(spacing: 0) {
                        arrow(pointingDown: true)
                        Rectangle().fill(Color.primary).frame(width: Self.markWidth, height: geometry.size.height)
                        arrow(pointingDown: false)
                    }
                    .offset(x: markOffset(level, width: geometry.size.width), y: -Self.arrowHeight)
                }
            }
        }
        .onGeometryChange(for: CGFloat.self, of: \.size.width) { barsWidth = $0 }
        .padding(.vertical, Self.markOverhang)
        .contentShape(.rect)
        .gesture(
            markGesture
                .updating($dragLevel) { level, state, _ in state = level }
                .onEnded { level in
                    guard let level else { return }
                    releasedLevel = level == squelch ? nil : level
                    onRelease(level)
                },
            isEnabled: canDrag
        )
        .onChange(of: dragLevel) { draggedSquelch = dragLevel }
        .onChange(of: squelch) { releasedLevel = nil }
        .onChange(of: canDrag) { releasedLevel = nil }
        .sensoryFeedback(trigger: dragLevel) { old, new in
            guard new != nil else { return nil }
            return old == nil ? .impact : .selection
        }
    }

    /// The level the drag stands on, or nil while it has not begun.
    private var markGesture: some Gesture<Int?> {
        #if os(iOS)
            LongPressGesture(minimumDuration: Self.holdSeconds)
                .sequenced(before: DragGesture(minimumDistance: 0))
                .map { stage -> Int? in
                    guard case .second(true, let drag) = stage else { return nil }
                    return drag.map { level(at: $0.location.x) } ?? squelch
                }
        #else
            DragGesture(minimumDistance: 0).map { drag -> Int? in level(at: drag.location.x) }
        #endif
    }

    private func level(at position: CGFloat) -> Int {
        SquelchMark.level(at: position, width: barsWidth, spacing: Self.spacing)
    }

    /// An arrow above or below the line, with its tip on the line; it grows away from there.
    private func arrow(pointingDown: Bool) -> some View {
        SquelchArrow()
            .fill(Color.primary)
            .frame(width: Self.arrowWidth, height: Self.arrowHeight)
            .rotationEffect(pointingDown ? .zero : .degrees(180))
            .scaleEffect(dragLevel == nil ? 1 : Self.heldArrowScale, anchor: pointingDown ? .bottom : .top)
            .animation(.easeOut(duration: 0.1), value: dragLevel == nil)
    }

    /// Plain yellow is hard to read on a light background.
    private func color(of zone: SMeterZone) -> Color {
        switch zone {
        case .weak: colorScheme == .dark ? .yellow : Color(red: 0.78, green: 0.62, blue: 0)
        case .normal: .green
        case .strong: .orange
        case .overload: .red
        }
    }

    private func markOffset(_ squelch: Int, width: CGFloat) -> CGFloat {
        SquelchMark.position(of: squelch, width: width, spacing: Self.spacing) - Self.arrowWidth / 2
    }
}

/// A filled triangle with its tip at the bottom.
private struct SquelchArrow: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.midX, y: rect.maxY))
            path.closeSubpath()
        }
    }
}

/// What stays at the bottom: the status, PTT and every message. The Mac shows the status as a bar of the window.
struct BottomBar: View {
    let model: RadioViewModel
    /// Where PTT stands, and without a connection the connection in its place; elsewhere the status of the
    /// connection, while there is none (ADR-0075).
    let showsPTT: Bool

    var body: some View {
        VStack(spacing: 0) {
            Divider()
            if !model.isReady {
                if showsPTT {
                    ConnectionPanel(model: model)
                } else {
                    StatusLine(model: model).frame(minHeight: 44).padding(.vertical, 8)
                }
            }
            firmware
            if model.isBluetoothBlocked {
                PermissionNotice(permission: .bluetooth).padding(.horizontal).padding(.vertical, 8)
            }
            if showsPTT, model.isReady {
                if model.isDenied(.microphone) {
                    PermissionNotice(permission: .microphone).padding(.horizontal).padding(.vertical, 8)
                } else {
                    PTTBar(model: model)
                }
            }
            NoticeBanner(model: model)
            #if os(macOS)
                // Without a connection, the status stands above the choice of radio.
                if model.isReady {
                    statusBar
                }
            #endif
        }
        .background(Color.opaqueBar)
    }

    #if os(macOS)
        @ViewBuilder private var statusBar: some View {
            Divider()
            Text(model.statusText)
                .font(.caption)
                // The strong grey, as plain secondary on the bar stays below 4.5:1.
                .foregroundStyle(model.isStatusFailure ? Color.strongRed : Color.strongSecondary)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal)
                .padding(.vertical, 4)
        }
    #endif

    @ViewBuilder private var firmware: some View {
        if model.firmwareRecommendation != nil || model.boardConfigurationWarning != nil {
            FirmwareAdvice(model: model).padding(.horizontal).padding(.vertical, 8)
        }
        if model.needsFirmwareUpdateElsewhere {
            FirmwareElsewhereNotice().padding(.horizontal).padding(.vertical, 8)
        } else if model.offersFirmwareSettings {
            #if os(macOS)
                FirmwareSettingsNotice(model: model).padding(.horizontal).padding(.vertical, 8)
            #endif
        }
    }
}

#if os(macOS)
    /// The radio needs another firmware; the update itself is in the settings.
    struct FirmwareSettingsNotice: View {
        let model: RadioViewModel
        @Environment(\.openSettings) private var openSettings

        var body: some View {
            HStack(alignment: .firstTextBaseline) {
                Text("The radio needs a firmware update.").foregroundStyle(Color.strongOrange)
                Spacer()
                Button("Open Settings") {
                    model.requestFirmwareSettings()
                    openSettings()
                }
            }
        }
    }
#endif

/// The state of the connection; red with the reason when it has failed.
struct StatusLine: View {
    let model: RadioViewModel

    var body: some View {
        Text(model.statusText)
            .font(.footnote)
            .multilineTextAlignment(.center)
            .foregroundStyle(model.isStatusFailure ? Color.strongRed : Color.strongSecondary)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal)
    }
}

/// Why a function is not available, with the way to the system settings.
struct PermissionNotice: View {
    let permission: Permission
    @Environment(\.openURL) private var openURL

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(permission.deniedMessage)
                .font(.footnote)
                .foregroundStyle(Color.strongSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer()
            if let settings {
                Button("Open Settings") { openURL(settings) }
                    .font(.footnote)
                    .buttonStyle(.borderless)
            }
        }
    }

    private var settings: URL? {
        #if os(iOS)
            URL(
                string: permission == .notifications
                    ? UIApplication.openNotificationSettingsURLString : UIApplication.openSettingsURLString
            )
        #else
            let security = "com.apple.preference.security?"
            let pane =
                switch permission {
                case .bluetooth: security + "Privacy_Bluetooth"
                case .microphone: security + "Privacy_Microphone"
                case .location: security + "Privacy_LocationServices"
                case .notifications: "com.apple.Notifications-Settings.extension"
                }
            return URL(string: "x-apple.systempreferences:\(pane)")
        #endif
    }
}

/// A message the user should see, such as a missing callsign, until it is dismissed.
struct NoticeBanner: View {
    let model: RadioViewModel

    var body: some View {
        if let notice = model.notice {
            HStack(alignment: .firstTextBaseline) {
                Text(notice)
                    .foregroundStyle(model.isNoticeSuccess ? Color.strongGreen : Color.strongRed)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer()
                Button("Dismiss", systemImage: "xmark.circle.fill") { model.dismissNotice() }
                    .labelStyle(.iconOnly)
                    .buttonStyle(.borderless)
            }
            .padding(.horizontal)
            .padding(.vertical, 8)
            .background(Color.opaqueBar)
        }
    }
}

struct VolumeSlider: View {
    @Bindable var model: RadioViewModel

    var body: some View {
        Slider(value: $model.volume, in: 0...1) {
            Text("Volume")
        } minimumValueLabel: {
            Image(systemName: "speaker.fill")
        } maximumValueLabel: {
            Image(systemName: "speaker.wave.3.fill")
        }
    }
}

/// PTT stays in reach below the memories and APRS.
struct PTTBar: View {
    let model: RadioViewModel

    var body: some View {
        VStack(spacing: 6) {
            if let blocked = model.transmitBlockedText {
                Text(blocked).font(.footnote).foregroundStyle(Color.strongSecondary).multilineTextAlignment(.center)
            }
            if model.canSendOnAir {
                HStack(spacing: 8) {
                    PTTButton(model: model).disabled(!model.canPress(.ptt))
                    if model.canSendAccessTone {
                        AccessToneButton(model: model).disabled(!model.canPress(.accessTone))
                    }
                }
            }
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }
}

/// Press and hold to transmit; with sticky PTT, each press toggles.
private struct PTTButton: View {
    let model: RadioViewModel
    @Environment(\.isEnabled) private var isEnabled
    @State private var isPressed = false
    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
    #endif

    /// A phone shows the microphone alone, which says enough and keeps its size with large text.
    private var isSymbolOnly: Bool {
        #if os(iOS)
            sizeClass == .compact
        #else
            false
        #endif
    }

    private var label: some View {
        Label(model.isOnAir ? "On air" : "Push to talk", systemImage: model.isTransmitting ? "mic.fill" : "mic")
    }

    var body: some View {
        Group {
            if isSymbolOnly {
                label.labelStyle(.iconOnly).font(.largeTitle)
            } else {
                label.font(.headline)
            }
        }
        // No large view of the content: it shows on a long press, which is how PTT is held.
        .dynamicTypeSize(...(isSymbolOnly ? .accessibility1 : .accessibility5))
        .frame(maxWidth: .infinity, minHeight: 64)
        .foregroundStyle(model.isTransmitting ? Color.white : isEnabled ? Color.primary : Color.secondary)
        .background(
            model.isTransmitting ? Color.red : Color.secondary.opacity(isEnabled ? 0.2 : 0.08),
            in: .rect(cornerRadius: 8)
        )
        .holdable(onDown: pressed, onUp: released)
        .sensoryFeedback(.impact(weight: .light), trigger: isPressed) { _, pressed in pressed }
        .sensoryFeedback(.impact, trigger: model.isTransmitting)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { Task { await model.isTransmitting ? model.releasePTT() : model.pressPTT() } }
        #if os(macOS)
            .help(ControlHelp.ptt)
        #endif
    }

    private func pressed() {
        guard isEnabled, !isPressed else { return }
        isPressed = true
        Task { await model.pressPTT() }
    }

    private func released() {
        guard isPressed else { return }
        isPressed = false
        Task { await model.releasePTT() }
    }
}

/// Press and hold to send the tone that opens a repeater (ADR-0045). It ends by itself, also if still held.
private struct AccessToneButton: View {
    let model: RadioViewModel
    @Environment(\.isEnabled) private var isEnabled
    @State private var isPressed = false

    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
    #endif

    /// A phone shows the tone burst with its frequency below, as PTT shows only its symbol there.
    private var isSymbolOnly: Bool {
        #if os(iOS)
            sizeClass == .compact
        #else
            false
        #endif
    }

    @ViewBuilder private var label: some View {
        if isSymbolOnly {
            VStack(spacing: 2) {
                Image("tone.burst").font(.title)
                    .imageScale(.large)
                if let tone = model.accessTone {
                    Text("\(tone.frequency) Hz").font(.caption)
                }
            }
            .dynamicTypeSize(...DynamicTypeSize.accessibility1)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Tone")
            .accessibilityValue(model.accessTone.map { "\($0.frequency) Hz" } ?? "")
        } else {
            Label(title, systemImage: "waveform")
                .labelStyle(.titleAndIcon)
                .font(.headline)
                .multilineTextAlignment(.center)
        }
    }

    var body: some View {
        label
            .frame(minWidth: 96, minHeight: 64)
            .foregroundStyle(model.isSendingAccessTone ? Color.white : isEnabled ? Color.primary : Color.secondary)
            .background(
                model.isSendingAccessTone ? Color.red : Color.secondary.opacity(isEnabled ? 0.2 : 0.08),
                in: .rect(cornerRadius: 8)
            )
            .holdable(onDown: pressed, onUp: released)
            #if os(iOS)
                .task(id: isPressed && model.isSendingAccessTone) { await vibrateWhileSending() }
            #endif
            .accessibilityAddTraits(.isButton)
            .accessibilityHint(ControlHelp.accessTone)
            .help(ControlHelp.accessTone)
            .accessibilityAction {
                Task { await model.isSendingAccessTone ? model.releaseAccessTone() : model.pressAccessTone() }
            }
    }

    /// Which tone goes out, as a memory can have its own.
    private var title: String {
        model.accessTone.map { "Tone\n\($0.frequency) Hz" } ?? "Tone"
    }

    private func pressed() {
        guard isEnabled, !isPressed else { return }
        isPressed = true
        Task { await model.pressAccessTone() }
    }

    private func released() {
        guard isPressed else { return }
        isPressed = false
        Task { await model.releaseAccessTone() }
    }

    #if os(iOS)
        /// Only here the iPhone vibrates all the time: the finger has to stay, unlike with PTT. One continuous pattern
        /// rather than an impact every few milliseconds, which asks the system for less.
        private func vibrateWhileSending() async {
            guard isPressed, model.isSendingAccessTone, let vibration = ContinuousVibration() else { return }
            vibration.start()
            // Ends when the task is cancelled, as the tone ends or the button is let go.
            try? await Task.sleep(for: .seconds(3600))
            vibration.stop()
        }
    #endif
}

#if os(iOS)
    /// A vibration that lasts until it is stopped; longer than any access tone. `nil` where the device cannot vibrate.
    @MainActor
    private final class ContinuousVibration {
        private let engine: CHHapticEngine
        private let player: any CHHapticPatternPlayer

        init?() {
            guard CHHapticEngine.capabilitiesForHardware().supportsHaptics,
                let engine = try? CHHapticEngine(),
                let pattern = try? CHHapticPattern(
                    events: [
                        CHHapticEvent(
                            eventType: .hapticContinuous,
                            parameters: [
                                CHHapticEventParameter(parameterID: .hapticIntensity, value: 0.8),
                                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.6),
                            ],
                            relativeTime: 0,
                            duration: 30
                        )
                    ],
                    parameters: []
                ),
                let player = try? engine.makePlayer(with: pattern)
            else { return nil }
            // Haptics only: otherwise the engine also takes part in the app's audio session, which carries the radio.
            engine.playsHapticsOnly = true
            // The engine stops itself when idle; stopping it after the pattern made Core Haptics report an error.
            engine.isAutoShutdownEnabled = true
            self.engine = engine
            self.player = player
        }

        func start() {
            try? engine.start()
            try? player.start(atTime: CHHapticTimeImmediate)
        }

        func stop() {
            try? player.stop(atTime: CHHapticTimeImmediate)
        }
    }
#endif

extension View {
    /// Reports when a press starts and when it ends. A press also ends when the view goes while it is held: the layout
    /// can change under the finger, as when a foldable iPhone is folded, and the touch then never reports its end, so
    /// the radio would stay on air. `onUp` has to ignore an end without a start.
    fileprivate func holdable(onDown: @escaping () -> Void, onUp: @escaping () -> Void) -> some View {
        onDisappear(perform: onUp)
            .contentShape(.rect)
            #if os(iOS)
                // SwiftUI reports a held touch late, only UIKit reports it when the finger lands.
                .overlay {
                    TouchArea(onDown: onDown, onUp: onUp)
                }
            #else
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { _ in onDown() }
                        .onEnded { _ in onUp() }
                )
            #endif
    }
}

#if os(iOS)
    /// Reports a touch when the finger lands and when it ends, also if the finger has moved off the area.
    private struct TouchArea: UIViewRepresentable {
        let onDown: () -> Void
        let onUp: () -> Void

        func makeCoordinator() -> Coordinator {
            Coordinator()
        }

        func makeUIView(context: Context) -> UIControl {
            let control = UIControl()
            control.addTarget(context.coordinator, action: #selector(Coordinator.down), for: .touchDown)
            control.addTarget(
                context.coordinator,
                action: #selector(Coordinator.up),
                for: [.touchUpInside, .touchUpOutside, .touchCancel]
            )
            return control
        }

        func updateUIView(_ control: UIControl, context: Context) {
            context.coordinator.onDown = onDown
            context.coordinator.onUp = onUp
        }

        @MainActor
        final class Coordinator: NSObject {
            var onDown: () -> Void = {}
            var onUp: () -> Void = {}

            @objc func down() {
                onDown()
            }

            @objc func up() {
                onUp()
            }
        }
    }
#endif
