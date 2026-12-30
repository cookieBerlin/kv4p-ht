import CoreData
import Foundation
import KV4PSSTV
import SwiftData

/// A stored template. It follows CloudKit's rules as `StoredMemory` does (ADR-0052), and what can grow is JSON, as the
/// fields of CloudKit's schema can not be changed once they are in use (ADR-0083).
@Model
final class StoredSSTVTemplate {
    var globalId: String = ""
    var name: String = ""
    /// What `content` holds: a `Kind`.
    var kind: String = ""
    var content: Data = Data()
    @Attribute(.externalStorage) var image: Data?
    var position: Int = 0

    private enum Kind: String {
        case picture, series
    }

    /// The content of a picture, without its image.
    private struct PictureContent: Codable {
        var mode: String
        var layout: SSTVLayout
    }

    init(globalId: String, position: Int) {
        self.globalId = globalId
        self.position = position
    }

    func update(from template: SSTVTemplate) throws {
        name = template.name
        switch template.content {
        case .picture(let picture):
            kind = Kind.picture.rawValue
            content = try JSONEncoder().encode(PictureContent(mode: picture.mode.rawValue, layout: picture.layout))
            // Not uploaded again for a change of the text.
            if image != picture.image { image = picture.image }
        case .series(let series):
            kind = Kind.series.rawValue
            content = try JSONEncoder().encode(series)
            image = nil
        }
    }

    /// `nil` for one this version cannot read, as from a newer one, or whose image has not arrived yet.
    var template: SSTVTemplate? {
        let decoder = JSONDecoder()
        switch Kind(rawValue: kind) {
        case .picture:
            guard let stored = try? decoder.decode(PictureContent.self, from: content),
                let mode = SSTVEncoder.Mode(rawValue: stored.mode), let image
            else { return nil }
            let picture = SSTVTemplate.Picture(mode: mode, layout: stored.layout, image: image)
            return SSTVTemplate(id: globalId, name: name, content: .picture(picture))
        case .series:
            guard let series = try? decoder.decode(SSTVTemplate.Series.self, from: content) else { return nil }
            return SSTVTemplate(id: globalId, name: name, content: .series(series))
        case nil: return nil
        }
    }
}

/// The templates in the store of the memories, with which they sync (ADR-0083).
@ModelActor
public actor SwiftDataSSTVTemplates: SSTVTemplateStoring {
    public nonisolated var changes: AsyncStream<Void> { SyncedStore.changes }

    public func all() throws -> [SSTVTemplate] {
        try ordered(in: ModelContext(modelContainer)).compactMap(\.template)
    }

    public func save(_ template: SSTVTemplate) throws {
        let context = ModelContext(modelContainer)
        let existing = try ordered(in: context)
        if let stored = existing.first(where: { $0.globalId == template.id }) {
            try stored.update(from: template)
        } else {
            let stored = StoredSSTVTemplate(globalId: template.id, position: (existing.last?.position ?? 0) + 1)
            try stored.update(from: template)
            context.insert(stored)
        }
        try context.save()
    }

    public func delete(id: String) throws {
        let context = ModelContext(modelContainer)
        for stored in try ordered(in: context) where stored.globalId == id {
            context.delete(stored)
        }
        try context.save()
    }

    public func reorder(_ ids: [String]) throws {
        let context = ModelContext(modelContainer)
        let existing = try ordered(in: context)
        let named = ids.compactMap { id in existing.first { $0.globalId == id } }
        let others = existing.filter { !ids.contains($0.globalId) }
        for (index, stored) in (named + others).enumerated() where stored.position != index + 1 {
            stored.position = index + 1
        }
        try context.save()
    }

    /// Two from different devices on one position stand by global id, so in the same order on each device.
    private func ordered(in context: ModelContext) throws -> [StoredSSTVTemplate] {
        try context.fetch(
            FetchDescriptor<StoredSSTVTemplate>(sortBy: [SortDescriptor(\.position), SortDescriptor(\.globalId)])
        )
    }
}

/// The one store that syncs through CloudKit: the memories and the SSTV templates. Two stores must not share a CloudKit
/// database (ADR-0083).
enum SyncedStore {
    static func container(_ configuration: ModelConfiguration) throws -> ModelContainer {
        try ModelContainer(for: StoredMemory.self, StoredSSTVTemplate.self, configurations: configuration)
    }

    /// iCloud has delivered changes, or this app has saved some.
    static var changes: AsyncStream<Void> {
        AsyncStream { continuation in
            let task = Task {
                for await _ in NotificationCenter.default.notifications(named: .NSPersistentStoreRemoteChange) {
                    continuation.yield()
                }
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }
}
