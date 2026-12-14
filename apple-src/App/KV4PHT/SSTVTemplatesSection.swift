import KV4PPersistence
import KV4PRadio
import SwiftUI

/// The SSTV templates on their page (ADR-0083): a tap opens one to send or change it.
struct SSTVTemplatesSection: View {
    let model: RadioViewModel
    let open: (SSTVTemplate) -> Void
    @State private var deleted: SSTVTemplate?

    private var library: SSTVTemplateLibrary { model.sstvTemplates }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !library.items.isEmpty {
                Text("Templates").font(.headline).accessibilityAddTraits(.isHeader)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
                    ForEach(library.items) { template in
                        Button {
                            open(template)
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                SSTVTemplateThumbnail(model: model, template: template)
                                    .aspectRatio(5 / 4, contentMode: .fit)
                                Text(template.name).font(.subheadline).lineLimit(1)
                                Text(template.detail).font(.caption).foregroundStyle(Color.strongSecondary)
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
            if let problem = library.problem {
                Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
            }
        }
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
        Button("Duplicate", systemImage: "plus.square.on.square") { Task { await library.duplicate(template) } }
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

extension SSTVTemplate {
    /// What it sends, below its name.
    var detail: String {
        switch content {
        case .picture(let picture): picture.mode.name
        case .series(let series): series.steps.count == 1 ? "Series, 1 image" : "Series, \(series.steps.count) images"
        }
    }
}

/// A template as it would go out now, drawn off the main thread.
struct SSTVTemplateThumbnail: View {
    let model: RadioViewModel
    let template: SSTVTemplate
    @State private var image: CGImage?

    /// A series shows its first image.
    private var picture: SSTVTemplate.Picture? {
        template.picture ?? template.series.flatMap { model.sstvImages(of: $0).first?.picture }
    }

    private struct Content: Hashable {
        let picture: SSTVTemplate.Picture?
        let callsign: String
    }

    var body: some View {
        ZStack {
            Rectangle().fill(.quaternary)
            if let image {
                Image(decorative: image, scale: 1).resizable().aspectRatio(contentMode: .fit)
            }
            if template.series != nil {
                Image(systemName: "square.stack.fill")
                    .padding(6)
                    .background(.regularMaterial, in: .circle)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    .padding(4)
            }
        }
        .task(id: Content(picture: picture, callsign: model.callsign)) {
            guard let picture else { return image = nil }
            let layout = model.filled(picture.layout, forEditor: true)
            image = await Task.detached(priority: .utility) {
                SSTVPicture.image(from: picture.image).flatMap { picture.mode.preview(of: $0, layout: layout) }
            }.value
        }
    }
}
