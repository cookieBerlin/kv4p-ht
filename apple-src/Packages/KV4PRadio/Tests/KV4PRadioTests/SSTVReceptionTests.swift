import Foundation
import KV4PPersistence
import KV4PTestSupport
import Synchronization
import Testing

@testable import KV4PRadio
@testable import KV4PSSTV

@MainActor
@Suite("SSTV reception")
struct SSTVReceptionTests {
    /// The gallery in memory.
    final class FakeGallery: SSTVGalleryStoring {
        let stored = Mutex<[SSTVGalleryItem]>([])
        let fails = Atomic<Bool>(false)

        func items() throws -> [SSTVGalleryItem] {
            if fails.load(ordering: .relaxed) { throw SSTVGalleryError.notEncoded }
            return stored.withLock { $0.sorted { $0.date > $1.date } }
        }

        func save(_ image: SSTVImage, date: Date, frequency: Float?) throws -> SSTVGalleryItem {
            if fails.load(ordering: .relaxed) { throw SSTVGalleryError.notEncoded }
            let item = SSTVGalleryItem(
                id: "\(date.timeIntervalSince1970)",
                mode: image.mode,
                date: date,
                frequency: frequency,
                url: URL(filePath: "/tmp/\(date.timeIntervalSince1970).png")
            )
            stored.withLock { $0.append(item) }
            return item
        }

        func delete(_ item: SSTVGalleryItem) throws {
            stored.withLock { $0.removeAll { $0.id == item.id } }
        }

        func deleteOlder(than date: Date) throws {
            stored.withLock { $0.removeAll { $0.date < date } }
        }

        func deleteAll() throws {
            if fails.load(ordering: .relaxed) { throw SSTVGalleryError.notEncoded }
            stored.withLock { $0.removeAll() }
        }
    }

    final class FakeNotifier: SSTVImageNotifying {
        var notices: [SSTVImageNotice] = []

        func deliver(_ notice: SSTVImageNotice) {
            notices.append(notice)
        }
    }

    static let image = SSTVImage(mode: "Martin 1", width: 1, height: 2, pixels: [0xffff_ffff, 0xff00_0000])
    static let start = Date(timeIntervalSince1970: 1_800_000_000)

    final class Clock {
        var date = Date(timeIntervalSince1970: 1_800_000_000)
    }

    let gallery = FakeGallery()
    let notifier: FakeNotifier
    let clock = Clock()

    init() {
        notifier = FakeNotifier()
    }

    func reception() -> SSTVReception {
        let clock = clock
        return SSTVReception(gallery: gallery, notifier: notifier, now: { clock.date })
    }

    @Test("what the receiver reports arrives, in its order")
    func fromReceiver() async {
        let reception = reception()
        reception.receiver.onEvent(.progress(SSTVProgress(image: Self.image, lines: 1)))
        reception.receiver.onEvent(.completed(Self.image))
        #expect(await eventually { reception.items.count == 1 })
        #expect(reception.progress == nil)
    }

    @Test("an image under way shows; once complete, it is kept, newest first")
    func keepsImages() {
        let reception = reception()
        reception.frequency = { 145.8 }
        let progress = SSTVProgress(image: Self.image, lines: 1)
        reception.handle(.progress(progress))
        #expect(reception.progress == progress)
        reception.handle(.completed(Self.image))
        #expect(reception.progress == nil)
        #expect(reception.items.map(\.mode) == ["Martin 1"])
        #expect(reception.items.first?.frequency == 145.8)
        #expect(reception.canStore)
    }

    @Test("a notification in the background only, and only when wanted")
    func notifies() {
        let reception = reception()
        reception.frequency = { 145.8 }
        reception.handle(.completed(Self.image))
        #expect(notifier.notices.isEmpty)
        reception.isAppActive = { false }
        reception.handle(.completed(Self.image))
        #expect(notifier.notices.map(\.text) == ["Martin 1 on 145.800 MHz"])
        reception.frequency = { nil }
        reception.handle(.completed(Self.image))
        #expect(notifier.notices.last?.text == "Martin 1")
        reception.notifies = false
        reception.handle(.completed(Self.image))
        #expect(notifier.notices.count == 2)
    }

    @Test("off, the receiver decodes nothing and the image under way goes")
    func off() {
        let reception = reception()
        reception.handle(.progress(SSTVProgress(image: Self.image, lines: 1)))
        reception.isEnabled = false
        #expect(!reception.receiver.isEnabled)
        #expect(reception.progress == nil)
        reception.isEnabled = true
        #expect(reception.receiver.isEnabled)
    }

    @Test("images older than the time to keep them go, at the start and when it changes")
    func retention() throws {
        _ = try gallery.save(Self.image, date: Self.start.addingTimeInterval(-40 * 86_400), frequency: nil)
        _ = try gallery.save(Self.image, date: Self.start.addingTimeInterval(-10 * 86_400), frequency: nil)
        _ = try gallery.save(Self.image, date: Self.start.addingTimeInterval(-3600), frequency: nil)
        let reception = reception()
        reception.load()
        #expect(reception.items.count == 2)
        reception.retentionDays = 0
        #expect(reception.items.count == 2)
        reception.retentionDays = 7
        #expect(reception.items.count == 1)
        #expect(SSTVReception.retentionOptions == [1, 7, 30, 0])
    }

    @Test("deletes one image or all")
    func deletes() {
        let reception = reception()
        reception.handle(.completed(Self.image))
        clock.date += 60
        reception.handle(.completed(Self.image))
        #expect(reception.items.count == 2)
        reception.delete(reception.items[0])
        #expect(reception.items.map(\.date) == [Self.start])
        reception.deleteAll()
        #expect(reception.items.isEmpty)
    }

    @Test("a gallery that fails says so; without one, nothing is kept")
    func failures() {
        let reception = reception()
        gallery.fails.store(true, ordering: .relaxed)
        reception.handle(.completed(Self.image))
        #expect(reception.storageProblem != nil)
        reception.deleteAll()
        reception.load()
        #expect(reception.items.isEmpty)
        let without = SSTVReception(gallery: nil, notifier: nil, now: Date.init)
        #expect(!without.canStore)
        without.handle(.completed(Self.image))
        without.load()
        #expect(without.items.isEmpty && without.storageProblem == nil)
    }

    @Test("changes of a setting are passed on, to be saved")
    func savesSettings() {
        let reception = reception()
        var changes = 0
        reception.onSettingsChange = { changes += 1 }
        reception.isEnabled = false
        reception.notifies = false
        reception.retentionDays = 1
        #expect(changes == 3)
    }
}
