import KV4PPersistence
import KV4PRadio
import SwiftUI
import UniformTypeIdentifiers

/// The SSTV templates on their page (ADR-0083): a tap opens one to send or change it.
struct SSTVTemplatesSection: View {
    let model: RadioViewModel
    let open: (SSTVTemplate) -> Void
    @State private var deleted: SSTVTemplate?
    /// The photo being exported on the Mac, and why the last export failed.
    @State private var exported: SSTVPhotoFile?
    @State private var exportProblem: String?

    private var library: SSTVTemplateLibrary { model.sstvTemplates }
    @Environment(\.dynamicTypeSize) private var textSize

    /// As many as fit, one at the accessibility text sizes, whose names need the room.
    private var columns: [GridItem] {
        textSize.isAccessibilitySize
            ? [GridItem(.flexible())] : [GridItem(.adaptive(minimum: 150), spacing: 12)]
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !library.items.isEmpty {
                Text("Templates").font(.headline).accessibilityAddTraits(.isHeader)
                LazyVGrid(columns: columns, spacing: 12) {
                    ForEach(library.items) { template in
                        Button {
                            open(template)
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                SSTVTemplateThumbnail(model: model, template: template)
                                    .aspectRatio(5 / 4, contentMode: .fit)
                                // The label below says both; without this, they stay elements of their own as well.
                                Group {
                                    Text(template.name).font(.subheadline)
                                    Text(template.detail).font(.caption).foregroundStyle(Color.strongSecondary)
                                }
                                .accessibilityHidden(true)
                            }
                            .contentShape(.rect)
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel("Template \(template.name), \(template.detail)")
                        }
                        .buttonStyle(.plain)
                        .contextMenu { menu(for: template) }
                    }
                }
            }
            if let problem = library.problem ?? exportProblem {
                Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
            }
        }
        .photoExporter(exported: $exported) { exportProblem = $0 }
        .alert("Delete “\(deleted?.name ?? "")”?", isPresented: isDeleting, presenting: deleted) { template in
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive) { Task { await library.delete(template) } }
        } message: { _ in
            Text("It is also deleted on your other devices with iCloud sync.")
        }
    }

    private var isDeleting: Binding<Bool> {
        Binding {
            deleted != nil
        } set: {
            if !$0 { deleted = nil }
        }
    }

    @ViewBuilder private func menu(for template: SSTVTemplate) -> some View {
        Button("Edit", systemImage: "pencil") { open(template) }
        Button("Duplicate", systemImage: "plus.square.on.square") { Task { await library.duplicate(template) } }
        if let photo = SSTVPhotoFile(template) {
            SSTVPhotoExportButton(photo: photo, exported: $exported) { exportProblem = nil }
        }
        if let index = library.items.firstIndex(of: template) {
            if index > 0 {
                Button("Move Forward", systemImage: "arrow.left") {
                    Task { await library.move([index], to: index - 1) }
                }
            }
            if index < library.items.count - 1 {
                Button("Move Back", systemImage: "arrow.right") {
                    Task { await library.move([index], to: index + 2) }
                }
            }
        }
        Button("Delete…", systemImage: "trash", role: .destructive) { deleted = template }
    }
}

/// The photo of an image template as the app keeps it (ADR-0083, ADR-0084): a JPEG, at most `SSTVPicture.largestSide`
/// pixels on its longest side, without the texts. For one whose file is lost.
struct SSTVPhotoFile: Transferable {
    let data: Data
    let name: String

    /// `nil` for a series.
    init?(_ template: SSTVTemplate) {
        guard let picture = template.picture else { return nil }
        data = picture.image
        name = "\(template.name).jpg"
    }

    /// `nil` before a photo is chosen.
    init?(_ draft: SSTVDraft) {
        guard let image = draft.image else { return nil }
        data = image
        let name = draft.name.trimmingCharacters(in: .whitespacesAndNewlines)
        self.name = "\(name.isEmpty ? "SSTV Photo" : name).jpg"
    }

    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(exportedContentType: .jpeg) { $0.data }
            .suggestedFileName { $0.name }
    }
}

/// The menu item that gives the photo back: a save dialog on the Mac (see `photoExporter`), the share sheet on
/// iPhone and iPad.
struct SSTVPhotoExportButton: View {
    let photo: SSTVPhotoFile
    @Binding var exported: SSTVPhotoFile?
    /// Before the save dialog opens.
    var willExport: () -> Void = {}

    var body: some View {
        #if os(macOS)
            Button("Export Photo…", systemImage: "square.and.arrow.up") {
                willExport()
                exported = photo
            }
        #else
            ShareLink(
                "Share Photo…",
                item: photo,
                preview: SharePreview(photo.name, image: Image(systemName: "photo"))
            )
        #endif
    }
}

extension View {
    /// The save dialog for a photo of `SSTVPhotoExportButton` on the Mac; `failed` gets what went wrong.
    func photoExporter(exported: Binding<SSTVPhotoFile?>, failed: @escaping (String) -> Void) -> some View {
        fileExporter(
            isPresented: Binding {
                exported.wrappedValue != nil
            } set: {
                if !$0 { exported.wrappedValue = nil }
            },
            item: exported.wrappedValue,
            contentTypes: [.jpeg],
            defaultFilename: exported.wrappedValue?.name
        ) { result in
            if case .failure(let error) = result {
                failed("The photo could not be exported: \(error.localizedDescription)")
            }
            exported.wrappedValue = nil
        }
    }
}

extension SSTVTemplate {
    /// What it sends, below its name.
    var detail: String {
        switch content {
        case .picture(let picture): picture.mode.name
        case .series(let series): series.steps.count == 1 ? "Series, 1 image" : "Series, \(series.steps.count) images"
        }
    }
}

/// A template as it would go out now; a series shows the images in it, each template once, up to four.
struct SSTVTemplateThumbnail: View {
    let model: RadioViewModel
    let template: SSTVTemplate

    private static let shown = 4

    /// The templates of a series, in order, each once.
    private var pictures: [SSTVTemplate] {
        guard let series = template.series else { return [] }
        var seen = Set<String>()
        return model.sstvImages(of: series).filter { seen.insert($0.id).inserted }
    }

    var body: some View {
        if let picture = template.picture {
            SSTVPictureThumbnail(model: model, picture: picture)
        } else {
            let pictures = pictures
            ZStack {
                Rectangle().fill(.quaternary)
                if pictures.count == 1, let picture = pictures[0].picture {
                    SSTVPictureThumbnail(model: model, picture: picture)
                } else if !pictures.isEmpty {
                    grid(pictures)
                }
                Image(systemName: "square.stack.fill")
                    .padding(6)
                    .background(.regularMaterial, in: .circle)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    .padding(4)
            }
        }
    }

    /// Two in a row, at most two rows; the last place says how many more there are.
    private func grid(_ pictures: [SSTVTemplate]) -> some View {
        let more = pictures.count - Self.shown
        let cells = Array(pictures.prefix(Self.shown).enumerated())
        let rows = stride(from: 0, to: cells.count, by: 2).map { Array(cells[$0..<min($0 + 2, cells.count)]) }
        return VStack(spacing: 2) {
            ForEach(rows.indices, id: \.self) { row in
                HStack(spacing: 2) {
                    ForEach(rows[row], id: \.offset) { index, template in
                        ZStack {
                            if let picture = template.picture {
                                SSTVPictureThumbnail(model: model, picture: picture, isFilled: false)
                            }
                            if more > 0, index == Self.shown - 1 {
                                Rectangle().fill(.black.opacity(0.55))
                                Text("+\(more + 1)").font(.headline).foregroundStyle(.white)
                            }
                        }
                    }
                }
            }
        }
        .padding(4)
    }
}

/// One image template as it would go out now, drawn off the main thread.
struct SSTVPictureThumbnail: View {
    let model: RadioViewModel
    let picture: SSTVTemplate.Picture
    /// Grey where the image leaves room, and before it is drawn.
    var isFilled = true
    @State private var image: CGImage?

    private struct Content: Hashable {
        let picture: SSTVTemplate.Picture
        let callsign: String
    }

    var body: some View {
        ZStack {
            if isFilled { Rectangle().fill(.quaternary) }
            if let image {
                Image(decorative: image, scale: 1).resizable().aspectRatio(contentMode: .fit)
            }
        }
        .task(id: Content(picture: picture, callsign: model.callsign)) {
            let picture = picture
            let layout = model.filled(picture.layout, forEditor: true)
            image = await Task.detached(priority: .utility) {
                SSTVPicture.image(from: picture.image).flatMap { picture.mode.preview(of: $0, layout: layout) }
            }.value
        }
    }
}
