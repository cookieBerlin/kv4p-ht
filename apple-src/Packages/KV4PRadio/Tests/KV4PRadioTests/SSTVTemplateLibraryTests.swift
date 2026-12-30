import Foundation
import KV4PDiagnostics
import KV4PPersistence
import KV4PSSTV
import KV4PTestSupport
import Synchronization
import Testing

@testable import KV4PRadio

/// The templates of the SSTV page (ADR-0083).
@MainActor
@Suite("SSTV template library")
struct SSTVTemplateLibraryTests {
    /// The templates in memory; another device changes them with `arrive`.
    final class FakeStore: SSTVTemplateStoring {
        struct Full: Error {}

        let stored = Mutex<[SSTVTemplate]>([])
        let fails = Atomic<Bool>(false)
        let changes: AsyncStream<Void>
        private let continuation: AsyncStream<Void>.Continuation

        init() { (changes, continuation) = AsyncStream.makeStream() }

        func arrive(_ template: SSTVTemplate) {
            stored.withLock { $0.append(template) }
            continuation.yield()
        }

        private func check() throws {
            if fails.load(ordering: .relaxed) { throw Full() }
        }

        func all() async throws -> [SSTVTemplate] {
            try check()
            return stored.withLock { $0 }
        }

        func save(_ template: SSTVTemplate) async throws {
            try check()
            stored.withLock { stored in
                if let index = stored.firstIndex(where: { $0.id == template.id }) {
                    stored[index] = template
                } else {
                    stored.append(template)
                }
            }
        }

        func delete(id: String) async throws {
            try check()
            stored.withLock { $0.removeAll { $0.id == id } }
        }

        func reorder(_ ids: [String]) async throws {
            try check()
            stored.withLock { stored in stored = ids.compactMap { id in stored.first { $0.id == id } } }
        }
    }

    static func series(_ name: String) -> SSTVTemplate {
        SSTVTemplate(id: name, name: name, content: .series(.init()))
    }

    @Test("it shows what is stored, and what another device brings")
    func loads() async {
        let store = FakeStore()
        store.stored.withLock { $0 = [Self.series("A")] }
        let library = SSTVTemplateLibrary(store: store)
        #expect(library.isAvailable)
        #expect(await eventually { library.items.map(\.name) == ["A"] })
        store.arrive(Self.series("B"))
        #expect(await eventually { library.items.map(\.name) == ["A", "B"] })
    }

    @Test("templates are saved, copied, sorted and deleted")
    func changes() async {
        let store = FakeStore()
        let library = SSTVTemplateLibrary(store: store)
        for name in ["A", "B", "C"] { #expect(await library.save(Self.series(name))) }
        await library.move([0], to: 3)
        #expect(library.items.map(\.name) == ["B", "C", "A"])
        await library.move([2], to: 0)
        #expect(library.items.map(\.name) == ["A", "B", "C"])
        #expect(store.stored.withLock { $0.map(\.name) } == ["A", "B", "C"])
        await library.duplicate(Self.series("A"))
        #expect(library.items.map(\.name) == ["A", "B", "C", "A copy"])
        #expect(Set(library.items.map(\.id)).count == 4)
        await library.delete(Self.series("B"))
        #expect(library.items.map(\.name) == ["A", "C", "A copy"])
    }

    @Test("a change that is not kept is told and logged, until one is")
    func failures() async {
        let store = FakeStore()
        let log = MemoryLogStore()
        let diagnostics = DiagnosticLog(store: log, now: { 0 })
        let library = SSTVTemplateLibrary(store: store, diagnostics: diagnostics)
        store.fails.store(true, ordering: .relaxed)
        #expect(await !library.save(Self.series("A")))
        #expect(library.problem == "The templates could not be saved.")
        #expect(await eventually { log.read().contains("SSTV templates not saved") })
        store.fails.store(false, ordering: .relaxed)
        #expect(await library.save(Self.series("A")))
        #expect(library.problem == nil)
    }

    @Test("without a store there are none")
    func none() async {
        let library = SSTVTemplateLibrary(store: nil)
        #expect(!library.isAvailable)
        #expect(await !library.save(Self.series("A")))
        #expect(library.items.isEmpty && library.problem == nil)
    }
}
