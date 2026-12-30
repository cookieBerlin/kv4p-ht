import Foundation
import KV4PSSTV
import SwiftData
import Testing

@testable import KV4PPersistence

/// The SSTV templates in the store of the memories (ADR-0083).
@Suite("SSTV template store")
struct SSTVTemplateStoreTests {
    private static func picture(_ name: String, id: String = UUID().uuidString) -> SSTVTemplate {
        let layout = SSTVLayout(zoom: 2, captions: [SSTVCaption(text: "CQ", x: 0.2)])
        return SSTVTemplate(
            id: id,
            name: name,
            content: .picture(.init(mode: .pd120, layout: layout, image: Data([1, 2, 3])))
        )
    }

    private static func templates() throws -> SwiftDataSSTVTemplates {
        try SwiftDataMemoryRepository.inMemory().sstvTemplates
    }

    @Test("a picture and a series are kept as they are, in the order they came")
    func keeps() async throws {
        let templates = try Self.templates()
        let picture = Self.picture("CQ")
        let series = SSTVTemplate(
            name: "Evening",
            content: .series(.init(steps: [picture.id, picture.id], pause: 90, rounds: 3))
        )
        try await templates.save(picture)
        try await templates.save(series)
        #expect(try await templates.all() == [picture, series])
        #expect(picture.series == nil && picture.picture?.mode == .pd120)
        #expect(series.picture == nil && series.series?.rounds == 3)
    }

    @Test("saving one again replaces it in its place; deleting removes only it")
    func changes() async throws {
        let templates = try Self.templates()
        var first = Self.picture("A")
        let second = Self.picture("B")
        try await templates.save(first)
        try await templates.save(second)
        first.name = "A2"
        first.content = .picture(.init(mode: .robot36, layout: .standard, image: Data([9])))
        try await templates.save(first)
        #expect(try await templates.all() == [first, second])
        try await templates.delete(id: first.id)
        #expect(try await templates.all() == [second])
        try await templates.delete(id: "gone")
        #expect(try await templates.all() == [second])
    }

    @Test("a new order is kept, with those not named behind")
    func order() async throws {
        let templates = try Self.templates()
        for name in ["A", "B", "C"] { try await templates.save(Self.picture(name, id: name)) }
        try await templates.reorder(["C", "gone", "A"])
        #expect(try await templates.all().map(\.name) == ["C", "A", "B"])
        try await templates.save(Self.picture("D"))
        #expect(try await templates.all().map(\.name) == ["C", "A", "B", "D"])
    }

    @Test("what a newer version made is neither shown nor lost, nor is one whose image is still on its way")
    func unreadable() async throws {
        let url = MemorySyncTests.storeURL()
        let container = try SyncedStore.container(ModelConfiguration(url: url, cloudKitDatabase: .none))
        let context = ModelContext(container)
        let rows: [(kind: String, content: String, image: Data?)] = [
            ("film", "{}", nil),
            ("picture", "{}", Data([1])),
            ("picture", #"{"mode":"pd999","layout":{"zoom":1,"centreX":0.5,"centreY":0.5,"captions":[]}}"#, Data([1])),
            ("picture", #"{"mode":"pd120","layout":{"zoom":1,"centreX":0.5,"centreY":0.5,"captions":[]}}"#, nil),
            ("series", "{}", nil),
        ]
        for (index, row) in rows.enumerated() {
            let stored = StoredSSTVTemplate(globalId: "\(index)", position: index + 1)
            stored.kind = row.kind
            stored.content = Data(row.content.utf8)
            stored.image = row.image
            context.insert(stored)
        }
        try context.save()
        let templates = try SwiftDataMemoryRepository(storeURL: url, syncs: false).sstvTemplates
        #expect(try await templates.all().isEmpty)
        let mine = Self.picture("Mine")
        try await templates.save(mine)
        try await templates.reorder([mine.id])
        #expect(try await templates.all() == [mine])
        #expect(try ModelContext(container).fetchCount(FetchDescriptor<StoredSSTVTemplate>()) == 6)
    }

    @Test("a change of another device is told and seen")
    func synced() async throws {
        let url = MemorySyncTests.storeURL()
        let device = try SwiftDataMemoryRepository(storeURL: url, syncs: false).sstvTemplates
        let cloud = try SwiftDataMemoryRepository(storeURL: url, syncs: false).sstvTemplates
        var changes = device.changes.makeAsyncIterator()
        let template = Self.picture("A")
        let saving = Task {
            while !Task.isCancelled {
                try? await cloud.save(template)
                try? await Task.sleep(for: .milliseconds(20))
            }
        }
        await changes.next()
        saving.cancel()
        _ = await saving.value
        #expect(try await device.all() == [template])
    }
}
