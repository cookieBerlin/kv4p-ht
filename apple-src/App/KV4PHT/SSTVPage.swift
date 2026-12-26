import ImageIO
import KV4PPersistence
import KV4PRadio
import SwiftUI

/// SSTV (ADR-0063): sending an image, the image under way as it builds up, and below it the images received. The
/// receiver decodes while the page is on in the settings, whichever page is shown; without a radio, the microphone
/// listens on request (ADR-0082).
struct SSTVPage: View {
    let model: RadioViewModel
    @State private var shown: SSTVGalleryItem?
    @State private var edited: EditedDraft?
    @State private var editedSeries: SSTVTemplate?
    /// The answer to the image shown, to open once its sheet has closed.
    @State private var reply: EditedDraft?

    /// What the editor opens with: the image for once, or a template.
    private struct EditedDraft: Identifiable {
        let id = UUID()
        let draft: SSTVDraft
        let isForOnce: Bool
    }

    private var sstv: SSTVReception { model.sstv }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                SSTVSeriesStatus(model: model)
                if let outgoing = model.sstvOutgoing { goingOut(outgoing) }
                listening
                // Side by side, one below the other at the accessibility text sizes.
                AdaptiveStack(spacing: 12) { actions }
                if let progress = sstv.progress { underWay(progress) }
                if model.sstvTemplates.isAvailable {
                    SSTVTemplatesSection(model: model) { template in
                        if template.series != nil {
                            editedSeries = template
                        } else {
                            edited = SSTVDraft(template).map { EditedDraft(draft: $0, isForOnce: false) }
                        }
                    }
                }
                if sstv.progress == nil, sstv.items.isEmpty { waiting }
                if let problem = sstv.storageProblem {
                    Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
                }
                if !sstv.items.isEmpty {
                    Text("Received").font(.headline).accessibilityAddTraits(.isHeader)
                    gallery
                }
            }
            .padding()
        }
        .sheet(item: $edited) { edited in
            SSTVEditorView(model: model, draft: edited.draft, isForOnce: edited.isForOnce)
        }
        .sheet(item: $editedSeries) { SSTVSeriesView(model: model, template: $0) }
        .sheet(item: $shown, onDismiss: sendBackIfChosen) { item in
            SSTVImageDetail(item: item, replies: model.sstvReplyTemplates) {
                sstv.delete(item)
                shown = nil
            } sendBack: { template in
                if let template {
                    reply = model.sstvReply(to: item, with: template).map { EditedDraft(draft: $0, isForOnce: false) }
                } else if model.useForSSTV(item) {
                    reply = EditedDraft(draft: model.sstvDraft, isForOnce: true)
                }
                shown = nil
            }
        }
    }

    /// To send an image, to listen with the microphone and to make a template, as far as each is offered now.
    @ViewBuilder private var actions: some View {
        if model.sstvOutgoing == nil {
            Button("Send an Image…", systemImage: "paperplane") { sendForOnce() }
                .accessibilityIdentifier("sstv-send")
        }
        if model.canListenForSSTV, !model.sstvAcoustics.isListening {
            Button("Listen with Microphone", systemImage: "mic") {
                Task { await model.startListeningForSSTV() }
            }
            .disabled(model.isDenied(.microphone))
            .accessibilityIdentifier("sstv-listen")
        }
        if model.sstvTemplates.isAvailable {
            Menu("New Template", systemImage: "plus.rectangle.on.rectangle") {
                Button("Image…", systemImage: "photo") {
                    edited = EditedDraft(draft: SSTVDraft(), isForOnce: false)
                }
                Button("Series…", systemImage: "square.stack") {
                    editedSeries = SSTVTemplate(name: "", content: .series(.init()))
                }
            }
            #if os(macOS)
                .capsuleMenu()
            #endif
            .accessibilityIdentifier("sstv-new-template")
        }
    }

    /// Receiving with the microphone, offered without a connection.
    @ViewBuilder private var listening: some View {
        let acoustics = model.sstvAcoustics
        if acoustics.isListening {
            VStack(alignment: .leading, spacing: 6) {
                Label(
                    acoustics.playProgress == nil
                        ? "Listening with the microphone" : "Listening goes on once the image has been played",
                    systemImage: acoustics.playProgress == nil ? "mic.fill" : "mic.slash"
                )
                Button("Stop Listening", systemImage: "stop.fill") {
                    Task { await model.stopListeningForSSTV() }
                }
                .accessibilityIdentifier("sstv-stop-listening")
            }
        } else if model.canListenForSSTV, model.isDenied(.microphone) {
            PermissionNotice(permission: .microphone)
        }
        if let problem = acoustics.problem {
            Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
        }
    }

    /// The image going out, how far it got, and the button that ends it.
    private func goingOut(_ outgoing: SSTVOutgoing) -> some View {
        let isPlayed = outgoing.route == .speaker
        return VStack(alignment: .leading, spacing: 6) {
            if let image = outgoing.image.cgImage {
                Image(decorative: image, scale: 1)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(maxWidth: .infinity, maxHeight: 300)
                    .accessibilityLabel("SSTV image being sent")
            }
            if let left = model.sstvSecondsLeft {
                ProgressView(value: 1 - left / outgoing.seconds) {
                    Text(isPlayed ? "Playing \(outgoing.image.mode)" : "Sending \(outgoing.image.mode)")
                } currentValueLabel: {
                    Text("\(Int(left.rounded(.up))) s left").foregroundStyle(Color.strongSecondary)
                }
            } else {
                ProgressView { Text("Preparing \(outgoing.image.mode)") }
            }
            Button(stopTitle(isPlayed: isPlayed), systemImage: "stop.fill", role: .destructive) {
                Task { await model.stopSSTV() }
            }
            .buttonStyle(.borderedProminent)
            .accessibilityIdentifier("sstv-stop")
        }
    }

    private func stopTitle(isPlayed: Bool) -> String {
        if model.sstvSeries.run != nil { return "Stop Series" }
        return isPlayed ? "Stop Playing" : "Stop Sending"
    }

    private func underWay(_ progress: SSTVProgress) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            if let image = progress.image.cgImage {
                // Not higher than a third of a large window, so that the images received stay in sight.
                Image(decorative: image, scale: 1)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(maxWidth: .infinity, maxHeight: 300)
                    .accessibilityLabel("SSTV image being received")
            }
            ProgressView(value: Double(progress.lines), total: Double(progress.image.height)) {
                Text("Receiving \(progress.image.mode)")
            } currentValueLabel: {
                Text("\(progress.lines) of \(progress.image.height) lines").foregroundStyle(Color.strongSecondary)
            }
            Button("Discard", systemImage: "xmark.bin") { sstv.discardUnderWay() }
                .accessibilityIdentifier("sstv-discard")
        }
    }

    private var waiting: some View {
        ContentUnavailableView(
            "No SSTV images yet",
            systemImage: PageSymbol.sstv,
            description: Text(
                "While the radio is connected, images in the received audio are decoded, also on other pages. "
                    + "Without a radio, the microphone can listen. "
                    + "The ISS sends SSTV on 145.800 MHz from time to time."
            )
            .foregroundStyle(Color.strongSecondary)
        )
    }

    private var gallery: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
            ForEach(sstv.items) { item in
                Button {
                    shown = item
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        StoredImage(url: item.url).aspectRatio(5 / 4, contentMode: .fit)
                        Text(item.mode).font(.subheadline)
                        Text(item.date, format: .dateTime.day().month().hour().minute())
                            .font(.caption)
                            .foregroundStyle(Color.strongSecondary)
                    }
                    .contentShape(.rect)
                    // One element to read; on the button, it would lose the button's action on the Mac.
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(Self.description(of: item))
                }
                .buttonStyle(.plain)
                .contextMenu {
                    ShareLink("Share…", item: item.url)
                    Button("Delete", role: .destructive) { sstv.delete(item) }
                }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Received SSTV images")
    }

    private func sendBackIfChosen() {
        edited = reply
        reply = nil
    }

    private func sendForOnce() {
        edited = EditedDraft(draft: model.sstvDraft, isForOnce: true)
    }

    /// For VoiceOver: the mode, when and where.
    static func description(of item: SSTVGalleryItem) -> String {
        let date = item.date.formatted(date: .abbreviated, time: .shortened)
        let frequency = item.frequency.map { String(format: ", %.3f MHz", $0) } ?? ""
        return "SSTV image, \(item.mode), \(date)\(frequency)"
    }
}

/// One received image, large, with what is known of it, to share or delete.
private struct SSTVImageDetail: View {
    let item: SSTVGalleryItem
    let replies: [SSTVTemplate]
    let delete: () -> Void
    /// With a template, or as it is.
    let sendBack: (SSTVTemplate?) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var isConfirmingDelete = false

    /// At the top on the Mac. At the bottom on iPhone and iPad, where the title needs the room at the top.
    #if os(macOS)
        private static let actionPlacement = ToolbarItemPlacement.primaryAction
        private static let deletePlacement = ToolbarItemPlacement.destructiveAction
    #else
        private static let actionPlacement = ToolbarItemPlacement.bottomBar
        private static let deletePlacement = ToolbarItemPlacement.bottomBar
    #endif

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    StoredImage(url: item.url)
                        .aspectRatio(contentMode: .fit)
                        .accessibilityLabel(SSTVPage.description(of: item))
                    LabeledContent("Mode", value: item.mode)
                    LabeledContent("Received") {
                        Text(item.date, format: .dateTime.day().month().year().hour().minute().second())
                    }
                    if let frequency = item.frequency {
                        LabeledContent("Frequency", value: String(format: "%.3f MHz", frequency))
                    }
                }
                .padding()
            }
            .navigationTitle("SSTV image")
            #if os(iOS)
                .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    #if os(macOS)
                        Button("Done") { dismiss() }
                    #else
                        // The system's ✕, which keeps its size as the bar does.
                        Button(role: .close) { dismiss() }
                    #endif
                }
                ToolbarItem(placement: Self.actionPlacement) {
                    ShareLink(item: item.url)
                }
                ToolbarItem(placement: Self.actionPlacement) {
                    if replies.isEmpty {
                        Button("Send Back…", systemImage: "arrowshape.turn.up.left") { sendBack(nil) }
                    } else {
                        Menu("Send Back…", systemImage: "arrowshape.turn.up.left") {
                            Button("This Image") { sendBack(nil) }
                            Section("In a Template") {
                                ForEach(replies) { template in
                                    Button(template.name) { sendBack(template) }
                                }
                            }
                        }
                    }
                }
                ToolbarItem(placement: Self.deletePlacement) {
                    Button("Delete", systemImage: "trash", role: .destructive) { isConfirmingDelete = true }
                }
            }
            .alert("Delete this image?", isPresented: $isConfirmingDelete) {
                Button("Cancel", role: .cancel) {}
                Button("Delete", role: .destructive, action: delete)
            }
        }
        #if os(macOS)
            .frame(minWidth: 480, minHeight: 480)
        #endif
    }
}

/// A PNG of the gallery, read off the main thread.
private struct StoredImage: View {
    let url: URL
    @State private var image: CGImage?

    var body: some View {
        ZStack {
            if let image {
                Image(decorative: image, scale: 1).resizable().aspectRatio(contentMode: .fit)
            } else {
                Rectangle().fill(.quaternary)
            }
        }
        .task(id: url) {
            let url = url
            image = await Task.detached(priority: .utility) {
                CGImageSourceCreateWithURL(url as CFURL, nil).flatMap { CGImageSourceCreateImageAtIndex($0, 0, nil) }
            }.value
        }
    }
}
