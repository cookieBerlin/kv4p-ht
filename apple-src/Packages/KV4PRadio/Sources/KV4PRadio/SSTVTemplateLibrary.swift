import Foundation
import KV4PDiagnostics
import KV4PPersistence
import Observation

/// The SSTV templates the SSTV page shows (ADR-0083).
@MainActor
@Observable
public final class SSTVTemplateLibrary {
    public private(set) var items: [SSTVTemplate] = []
    /// Why the last change was not kept.
    public private(set) var problem: String?
    /// There is a store to keep templates in.
    public var isAvailable: Bool { store != nil }

    private let store: (any SSTVTemplateStoring)?
    private let diagnostics: DiagnosticLog?
    private var observer: Task<Void, Never>?

    init(store: (any SSTVTemplateStoring)?, diagnostics: DiagnosticLog? = nil) {
        self.store = store
        self.diagnostics = diagnostics
        guard let changes = store?.changes else { return }
        observer = Task { [weak self] in
            await self?.load()
            for await _ in changes {
                await self?.load()
            }
        }
    }

    isolated deinit {
        observer?.cancel()
    }

    func load() async {
        await attempt("read") { _ in }
    }

    /// Adds a template, or replaces the one of the same id; `false` if it could not be kept.
    @discardableResult
    public func save(_ template: SSTVTemplate) async -> Bool {
        await attempt("saved") { try await $0.save(template) }
    }

    public func delete(_ template: SSTVTemplate) async {
        await attempt("deleted") { try await $0.delete(id: template.id) }
    }

    public func duplicate(_ template: SSTVTemplate) async {
        await save(SSTVTemplate(name: "\(template.name) copy", content: template.content))
    }

    /// As a list reports a move: the items at `offsets` go in front of the one at `destination`.
    public func move(_ offsets: IndexSet, to destination: Int) async {
        let moved = offsets.map { items[$0] }
        let before = items[..<destination].filter { !moved.contains($0) }
        let after = items[destination...].filter { !moved.contains($0) }
        items = before + moved + after
        let ids = items.map(\.id)
        await attempt("sorted") { try await $0.reorder(ids) }
    }

    /// Changes the store and shows what it then holds.
    @discardableResult
    private func attempt(_ verb: String, _ change: (any SSTVTemplateStoring) async throws -> Void) async -> Bool {
        guard let store else { return false }
        do {
            try await change(store)
            let stored = try await store.all()
            if stored != items { items = stored }
            problem = nil
            return true
        } catch {
            problem = "The templates could not be \(verb)."
            diagnostics?.log(.error, .storage, "SSTV templates not \(verb): \(DiagnosticLog.describe(error))")
            return false
        }
    }
}
