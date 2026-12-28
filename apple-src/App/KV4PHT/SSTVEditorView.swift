import KV4PRadio
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

/// An image to send, for once or as a template (ADR-0083): the photo from the library, on iPhone and iPad also from
/// the camera and on the Mac also from a file, its section, the texts on it and the mode. Without a radio, the image is
/// played as sound (ADR-0082). Sending closes the sheet; the SSTV page shows the progress and stops it.
struct SSTVEditorView: View {
    let model: RadioViewModel
    /// The image belongs to no template and is kept when the sheet closes.
    let isForOnce: Bool
    private let original: SSTVDraft
    @State private var draft: SSTVDraft
    @State private var selected: SSTVCaption.ID?
    @State private var photo: PhotosPickerItem?
    @State private var isChoosingFile = false
    @State private var isTakingPhoto = false
    @State private var cannotRead = false
    @State private var isConfirmingDiscard = false
    /// The photo being exported on the Mac, and why the last export failed.
    @State private var exported: SSTVPhotoFile?
    @State private var exportProblem: String?
    @Environment(\.dismiss) private var dismiss

    init(model: RadioViewModel, draft: SSTVDraft, isForOnce: Bool) {
        self.model = model
        self.isForOnce = isForOnce
        original = draft
        _draft = State(initialValue: draft)
    }

    private var hasChanges: Bool { !isForOnce && draft != original }
    private var keepsTemplates: Bool { model.sstvTemplates.isAvailable }

    private var saving: SSTVSaving? {
        guard keepsTemplates else { return nil }
        return SSTVSaving(isStored: draft.templateId != nil, hasChanges: draft != original, missing: missing) {
            save(asNew: $0)
        }
    }

    var body: some View {
        // The button sends where it says, or not at all if the connection changes as it is pressed.
        let route = model.sstvRoute
        NavigationStack {
            Form {
                // A template starts with its name; an image for once with the photo, its name only to keep it.
                if keepsTemplates, !isForOnce { nameSection }
                photoSection
                textSection(route: route)
                receivedSection
                modeSection(route: route)
                if keepsTemplates, isForOnce { nameSection }
            }
            .formStyle(.grouped)
            .navigationTitle(isForOnce ? "Send SSTV Image" : "SSTV Template")
            #if os(iOS)
                .navigationBarTitleDisplayMode(.inline)
            #endif
            .sstvSheetButtons(saving: saving) {
                Button("Cancel") {
                    if hasChanges { isConfirmingDiscard = true } else { close() }
                }
                .confirmationDialog("Discard the changes?", isPresented: $isConfirmingDiscard) {
                    Button("Discard Changes", role: .destructive) { close() }
                }
            } send: {
                Button(route == .speaker ? "Play" : "Send") {
                    let draft = draft
                    Task { await model.sendSSTV(draft, over: route) }
                    close()
                }
                .disabled(!model.canSendSSTV || draft.source == nil)
            }
        }
        .interactiveDismissDisabled(hasChanges)
        #if os(macOS)
            // The form scrolls; a taller sheet would hang over the Dock of a small screen, out of reach of its buttons.
            .frame(minWidth: 480, minHeight: 600)
        #endif
        .task(id: photo) {
            guard let photo, let data = try? await photo.loadTransferable(type: Data.self) else { return }
            read(data)
        }
        .task(id: draft.layout.placeholders.contains(.locator)) {
            if draft.layout.placeholders.contains(.locator) { await model.locateForSSTV() }
        }
        .onDisappear {
            // Also when the sheet is swiped away.
            if isForOnce, draft.templateId == nil { model.sstvDraft = draft }
        }
        .photoExporter(exported: $exported) { exportProblem = $0 }
        .fileImporter(isPresented: $isChoosingFile, allowedContentTypes: [.image]) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            read(try? Data(contentsOf: url))
        }
        #if os(iOS)
            .fullScreenCover(isPresented: $isTakingPhoto) {
                CameraPicker { read($0) }.ignoresSafeArea()
            }
        #endif
    }

    // MARK: The photo

    private var photoSection: some View {
        Section {
            if let source = draft.source {
                SSTVCanvas(
                    model: model,
                    source: source,
                    received: draft.received,
                    mode: draft.mode,
                    layout: $draft.layout,
                    selected: $selected
                )
                // The photo as the template keeps it, without the texts: for one whose file is lost (ADR-0084).
                .contextMenu {
                    if let photo = SSTVPhotoFile(draft) {
                        SSTVPhotoExportButton(photo: photo, exported: $exported) { exportProblem = nil }
                    }
                }
                LabeledContent("Zoom") {
                    Slider(value: $draft.layout.zoom, in: SSTVLayout.zooms) { Text("Zoom") }.labelsHidden()
                }
            } else {
                ContentUnavailableView(
                    "No image chosen",
                    systemImage: "photo",
                    description: Text("Choose a photo to send as an SSTV image.")
                        .foregroundStyle(Color.strongSecondary)
                )
            }
            #if os(iOS)
                photoPicker
                if UIImagePickerController.isSourceTypeAvailable(.camera) {
                    Button("Take Photo…", systemImage: "camera") { isTakingPhoto = true }
                }
            #else
                HStack {
                    photoPicker
                    Button("Choose File…", systemImage: "folder") { isChoosingFile = true }
                }
            #endif
            if cannotRead {
                Label("This file is not an image that can be read.", systemImage: "exclamationmark.triangle")
                    .foregroundStyle(Color.strongSecondary)
            }
            if let exportProblem {
                Label(exportProblem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
            }
        } header: {
            Text("Image").foregroundStyle(Color.strongSecondary)
        } footer: {
            if draft.source != nil {
                #if os(macOS)
                    Text("Drag a text, a frame or the image to move it. Right-click the image to export its photo.")
                        .foregroundStyle(Color.strongSecondary)
                #else
                    Text("Drag a text, a frame or the image to move it. Touch and hold the image to share its photo.")
                        .foregroundStyle(Color.strongSecondary)
                #endif
            }
        }
    }

    private var photoPicker: some View {
        PhotosPicker(selection: $photo, matching: .images) {
            Label("Choose from Photos…", systemImage: "photo.on.rectangle")
        }
    }

    private func read(_ data: Data?) {
        let image = data.flatMap { SSTVPicture.image(from: $0) }
        cannotRead = image == nil
        if let image { draft.use(image) }
    }

    // MARK: The texts

    /// Each text is a group of its own, with its settings below it.
    @ViewBuilder private func textSection(route: SSTVRoute) -> some View {
        let captions = draft.layout.captions
        if captions.isEmpty {
            Section {
                Text("No texts on the image.").foregroundStyle(Color.strongSecondary)
            } header: {
                textsHeader
            } footer: {
                textsFooter
            }
        }
        ForEach($draft.layout.captions) { $caption in
            Section {
                SSTVCaptionRow(caption: $caption, selected: $selected) {
                    draft.layout.captions.removeAll { $0.id == caption.id }
                }
            } header: {
                if caption.id == captions.first?.id { textsHeader }
            } footer: {
                if caption.id == captions.last?.id { textsFooter }
            }
        }
    }

    private var textsHeader: some View {
        HStack {
            Text("Texts").foregroundStyle(Color.strongSecondary)
            Spacer()
            Button("Add Text", systemImage: "plus.circle.fill") { selected = draft.layout.addCaption() }
                .labelStyle(.iconOnly)
                .font(.title3)
                .buttonStyle(.borderless)
                .disabled(!draft.layout.canAddCaption)
                .help(
                    draft.layout.canAddCaption
                        ? "Add a text" : "An image holds up to \(SSTVLayout.captionLimit) texts."
                )
                .accessibilityIdentifier("sstv-add-text")
        }
    }

    private var textsFooter: some View {
        VStack(alignment: .leading, spacing: 4) {
            let missing = model.missingPlaceholders(in: draft.layout)
            if !missing.isEmpty {
                Text("Not known now and left out when sent: \(missing.map(\.label).formatted()).")
            }
            if !draft.layout.canAddCaption {
                Text("An image holds up to \(SSTVLayout.captionLimit) texts.")
            }
            if model.lacksCallsign(draft.layout) {
                Text("Your callsign is not among the texts: send it with every image, unless the photo shows it.")
            }
        }
        .foregroundStyle(Color.strongSecondary)
    }

    // MARK: The received image

    private var receivedSection: some View {
        Section {
            Toggle("Show a received image", isOn: showsReceived)
                .accessibilityIdentifier("sstv-shows-received")
            if draft.layout.received != nil {
                LabeledContent("Size") {
                    Slider(value: receivedWidth, in: SSTVReceivedFrame.widths) { Text("Size") }.labelsHidden()
                }
            }
        } header: {
            Text("Reply").foregroundStyle(Color.strongSecondary)
        } footer: {
            if draft.layout.received != nil, draft.received == nil {
                Text(
                    "Choose this template at Send Back… of a received image to fill the frame. Otherwise it is left out."
                )
                .foregroundStyle(Color.strongSecondary)
            }
        }
    }

    private var showsReceived: Binding<Bool> {
        Binding {
            draft.layout.received != nil
        } set: {
            draft.layout.received = $0 ? SSTVReceivedFrame() : nil
        }
    }

    private var receivedWidth: Binding<Double> {
        Binding {
            draft.layout.received?.width ?? 0
        } set: {
            draft.layout.received?.width = $0
        }
    }

    // MARK: The mode and the template

    private func modeSection(route: SSTVRoute) -> some View {
        Section {
            Picker("Mode", selection: $draft.mode) {
                ForEach(SSTVEncoder.Mode.allCases, id: \.self) { Text($0.label) }
            }
        } footer: {
            if route == .speaker {
                Text(
                    "No radio is connected, so the image is played as sound, for a device nearby to receive. "
                        + "Turn the volume up."
                )
                .foregroundStyle(Color.strongSecondary)
            } else if let blocked = model.sstvSendBlockedText {
                Text(blocked).foregroundStyle(Color.strongSecondary)
            }
        }
    }

    /// The buttons to keep it are at the bottom (`SSTVSaveToolbar`).
    private var nameSection: some View {
        Section {
            TextField("Name", text: $draft.name, prompt: Text("Such as CQ or Report"))
                .accessibilityIdentifier("sstv-template-name")
            if let problem = model.sstvTemplates.problem {
                Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
            }
        } header: {
            Text("Template").foregroundStyle(Color.strongSecondary)
        } footer: {
            Text(missing ?? "A template is kept to be sent later. Sending does not change it.")
                .foregroundStyle(Color.strongSecondary)
        }
    }

    /// What is still needed to keep the image as a template, if anything.
    private var missing: String? {
        if draft.source == nil {
            "Choose an image to keep it as a template."
        } else if draft.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            "Give the template a name to keep it."
        } else {
            nil
        }
    }

    /// The sheet stays open if the template could not be kept, so that nothing is lost.
    private func save(asNew isNew: Bool = false) {
        var saved = draft
        if isNew { saved.templateId = nil }
        guard let template = saved.template else { return }
        Task {
            guard await model.sstvTemplates.save(template) else { return }
            // It is a template now; the next image for once starts anew.
            if isForOnce { draft = SSTVDraft() }
            close()
        }
    }

    private func close() { dismiss() }
}

/// The image as it goes out. A text or the photo follows a drag, and a pinch zooms the photo.
private struct SSTVCanvas: View {
    let model: RadioViewModel
    let source: CGImage
    let received: CGImage?
    let mode: SSTVEncoder.Mode
    @Binding var layout: SSTVLayout
    @Binding var selected: SSTVCaption.ID?
    /// What is dragged, as it was at the start.
    @State private var dragged: Dragged?
    @State private var zoomAtStart: Double?

    private enum Dragged {
        case caption(SSTVCaption, frame: CGRect)
        case received(SSTVReceivedFrame, frame: CGRect)
        case photo(SSTVLayout)
    }

    var body: some View {
        let filled = model.filled(layout, forEditor: true)
        GeometryReader { geometry in
            let size = geometry.size
            ZStack(alignment: .topLeading) {
                if let image = mode.preview(of: source, layout: filled, received: received) {
                    Image(decorative: image, scale: 1).resizable()
                }
                if received == nil, let place = layout.received {
                    let frame = mode.frame(of: place)
                    Rectangle()
                        .fill(.gray.opacity(0.6))
                        .overlay {
                            Image(systemName: "arrowshape.turn.up.left").font(.title2).foregroundStyle(.white)
                        }
                        .frame(width: frame.width * size.width, height: frame.height * size.height)
                        .offset(x: frame.minX * size.width, y: frame.minY * size.height)
                }
                if let caption = filled.captions.first(where: { $0.id == selected }), !caption.text.isEmpty {
                    let frame = mode.frame(of: caption)
                    Rectangle()
                        .strokeBorder(Color.accentColor, style: StrokeStyle(lineWidth: 2, dash: [6, 4]))
                        .frame(width: frame.width * size.width + 8, height: frame.height * size.height + 4)
                        .offset(x: frame.minX * size.width - 4, y: frame.minY * size.height - 2)
                }
            }
            .contentShape(.rect)
            .gesture(SpatialTapGesture().onEnded { selected = caption(at: $0.location, in: size)?.id })
            .highPriorityGesture(
                DragGesture(minimumDistance: 4)
                    .onChanged { drag($0, in: size) }
                    .onEnded { _ in dragged = nil }
            )
            .simultaneousGesture(
                MagnifyGesture()
                    .onChanged { value in
                        let start = zoomAtStart ?? layout.zoom
                        zoomAtStart = start
                        let zoom = start * value.magnification
                        layout.zoom = min(max(zoom, SSTVLayout.zooms.lowerBound), SSTVLayout.zooms.upperBound)
                    }
                    .onEnded { _ in zoomAtStart = nil }
            )
        }
        .aspectRatio(Double(mode.width) / Double(mode.height), contentMode: .fit)
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isImage)
        .accessibilityLabel("The image to send")
        .accessibilityValue(filled.captions.map(\.text).filter { !$0.isEmpty }.formatted())
        .accessibilityIdentifier("sstv-canvas")
    }

    /// The text at a point, the one on top first, with some room around it for a finger.
    private func caption(at point: CGPoint, in size: CGSize) -> SSTVCaption? {
        let place = CGPoint(x: point.x / size.width, y: point.y / size.height)
        return model.filled(layout, forEditor: true).captions.last { caption in
            !caption.text.isEmpty
                && mode.frame(of: caption).insetBy(dx: -10 / size.width, dy: -10 / size.height).contains(place)
        }
    }

    private func drag(_ value: DragGesture.Value, in size: CGSize) {
        let offset = CGSize(
            width: value.translation.width / size.width,
            height: value.translation.height / size.height
        )
        if dragged == nil {
            let start = CGPoint(x: value.startLocation.x / size.width, y: value.startLocation.y / size.height)
            if let hit = caption(at: value.startLocation, in: size) {
                selected = hit.id
                dragged = .caption(hit, frame: mode.frame(of: hit))
            } else if let place = layout.received, mode.frame(of: place, showing: received).contains(start) {
                dragged = .received(place, frame: mode.frame(of: place, showing: received))
            } else {
                dragged = .photo(layout)
            }
        }
        switch dragged {
        case .caption(let caption, let frame):
            guard let index = layout.captions.firstIndex(where: { $0.id == caption.id }) else { return }
            let moved = mode.moved(caption, from: frame, by: offset)
            layout.captions[index].x = moved.x
            layout.captions[index].y = moved.y
        case .received(let place, let frame): layout.received = mode.moved(place, from: frame, by: offset)
        case .photo(let start):
            var start = start
            start.zoom = layout.zoom  // a pinch moves the fingers too
            let moved = mode.panned(start, of: source, by: offset)
            layout.centreX = moved.centreX
            layout.centreY = moved.centreY
        case nil: break
        }
    }
}

/// One text; the chosen one shows how it looks and where it stands.
private struct SSTVCaptionRow: View {
    @Binding var caption: SSTVCaption
    @Binding var selected: SSTVCaption.ID?
    let delete: () -> Void

    var body: some View {
        HStack {
            Button("Delete Text", systemImage: "minus.circle.fill", role: .destructive, action: delete)
                .labelStyle(.iconOnly)
                .foregroundStyle(.red)
                .font(.title3)
                .buttonStyle(.borderless)
                .accessibilityIdentifier("sstv-delete-text")
            TextField("Text", text: text, prompt: Text("Such as CQ or a report"))
                .labelsHidden()
                .accessibilityIdentifier("sstv-text")
            Menu("Insert", systemImage: "curlybraces") {
                ForEach(SSTVPlaceholder.allCases, id: \.self) { placeholder in
                    Button(placeholder.label) { insert(placeholder) }
                }
            }
            .labelStyle(.iconOnly)
            .fixedSize()
            // As a disclosure arrow: to the right while the settings are hidden, down while they are shown.
            Button {
                withAnimation { selected = isSelected ? nil : caption.id }
            } label: {
                Image(systemName: "chevron.right")
                    .fontWeight(.semibold)
                    .rotationEffect(.degrees(isSelected ? 90 : 0))
                    .frame(width: 24, height: 24)
                    .contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(isSelected ? Color.accentColor : Color.strongSecondary)
            .help(isSelected ? "Hide the size, colour, outline and place" : "Show the size, colour, outline and place")
            .accessibilityLabel("Text Settings")
            .accessibilityValue(isSelected ? "Shown" : "Hidden")
        }
        if isSelected {
            LabeledContent("Size") {
                Slider(value: $caption.size, in: SSTVCaption.sizes) { Text("Size") }.labelsHidden()
            }
            ColorPicker("Colour", selection: colour, supportsOpacity: false)
            Toggle("Outline", isOn: $caption.isOutlined)
            Picker("Place", selection: place) {
                Text("Where Dragged").tag(SSTVPlace?.none)
                ForEach(SSTVPlace.allCases, id: \.self) { Text($0.label).tag(Optional($0)) }
            }
        }
    }

    private var isSelected: Bool { selected == caption.id }

    /// One of the nine places, or none for a text dragged elsewhere.
    private var place: Binding<SSTVPlace?> {
        Binding {
            SSTVPlace.allCases.first { $0.x == caption.x && $0.y == caption.y }
        } set: {
            guard let place = $0 else { return }
            caption.x = place.x
            caption.y = place.y
        }
    }

    private var text: Binding<String> {
        Binding {
            caption.text
        } set: {
            caption.text = SSTVCaption.line($0)
        }
    }

    private func insert(_ placeholder: SSTVPlaceholder) {
        let gap = caption.text.isEmpty || caption.text.hasSuffix(" ") ? "" : " "
        caption.text = SSTVCaption.line(caption.text + gap + placeholder.token)
    }

    private var colour: Binding<Color> {
        Binding {
            let channel = { (shift: UInt32) in Double(caption.colour >> shift & 0xff) / 255 }
            return Color(.sRGB, red: channel(16), green: channel(8), blue: channel(0))
        } set: { colour in
            let resolved = colour.resolve(in: EnvironmentValues())
            let channel = { (value: Float) in UInt32((min(max(value, 0), 1) * 255).rounded()) }
            caption.colour = channel(resolved.red) << 16 | channel(resolved.green) << 8 | channel(resolved.blue)
        }
    }
}

/// The places a text can be put without dragging it.
private enum SSTVPlace: CaseIterable {
    case topLeft, top, topRight, left, middle, right, bottomLeft, bottom, bottomRight

    var label: String {
        switch self {
        case .topLeft: "Top Left"
        case .top: "Top"
        case .topRight: "Top Right"
        case .left: "Left"
        case .middle: "Middle"
        case .right: "Right"
        case .bottomLeft: "Bottom Left"
        case .bottom: "Bottom"
        case .bottomRight: "Bottom Right"
        }
    }

    var x: Double {
        switch self {
        case .topLeft, .left, .bottomLeft: 0
        case .top, .middle, .bottom: 0.5
        case .topRight, .right, .bottomRight: 1
        }
    }

    var y: Double {
        switch self {
        case .topLeft, .top, .topRight: 0
        case .left, .middle, .right: 0.5
        case .bottomLeft, .bottom, .bottomRight: 1
        }
    }
}

extension SSTVPlaceholder {
    var label: String {
        switch self {
        case .call: "My Callsign"
        case .date: "Date"
        case .time: "Time"
        case .freq: "Frequency"
        case .locator: "Locator"
        }
    }
}

extension SSTVEncoder.Mode {
    /// The name and how long it takes, such as "Martin 1, 114 s".
    var label: String { "\(name), \(Self.seconds[self, default: 0]) s" }

    private static let seconds = Dictionary(
        uniqueKeysWithValues: allCases.map { ($0, Int(SSTVEncoder(mode: $0).seconds.rounded())) }
    )
}

#if os(iOS)
    /// The system's camera; hands over the photo as JPEG, which keeps how it is to be turned.
    private struct CameraPicker: UIViewControllerRepresentable {
        let taken: (Data?) -> Void
        @Environment(\.dismiss) private var dismiss

        func makeUIViewController(context: Context) -> UIImagePickerController {
            let picker = UIImagePickerController()
            picker.sourceType = .camera
            picker.delegate = context.coordinator
            return picker
        }

        func updateUIViewController(_ picker: UIImagePickerController, context: Context) {}

        func makeCoordinator() -> Coordinator { Coordinator(self) }

        final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
            let parent: CameraPicker

            init(_ parent: CameraPicker) { self.parent = parent }

            func imagePickerController(
                _ picker: UIImagePickerController,
                didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
            ) {
                let image = info[.originalImage] as? UIImage
                parent.taken(image?.jpegData(compressionQuality: 0.9))
                parent.dismiss()
            }

            func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
                parent.dismiss()
            }
        }
    }
#endif
