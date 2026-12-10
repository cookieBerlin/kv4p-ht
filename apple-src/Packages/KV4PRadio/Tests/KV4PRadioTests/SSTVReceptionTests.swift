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

    func reception(quiet: ManualClock = ManualClock()) -> SSTVReception {
        let clock = clock
        return SSTVReception(gallery: gallery, notifier: notifier, now: { clock.date }, clock: quiet)
    }

    /// An image under way in `mode`, `height` rows high, with its first `lines` done.
    static func part(_ mode: String, height: Int, lines: Int) -> SSTVProgress {
        SSTVProgress(
            image: SSTVImage(
                mode: mode,
                width: 1,
                height: height,
                pixels: Array(repeating: 0xffff_ffff, count: height)
            ),
            lines: lines
        )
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

    @Test("a new image keeps the one it interrupts, if a tenth of it arrived")
    func interrupted() {
        let reception = reception()
        reception.handle(.progress(Self.part("Martin 1", height: 256, lines: 20)))
        reception.handle(.progress(Self.part("Martin 1", height: 256, lines: 60)))
        reception.handle(.progress(Self.part("Robot 36 Color", height: 240, lines: 2)))
        #expect(reception.items.map(\.mode) == ["Martin 1"])
        #expect(reception.progress?.image.mode == "Robot 36 Color")
        // The same mode from its start again, and too little of the image before.
        reception.handle(.progress(Self.part("Robot 36 Color", height: 240, lines: 23)))
        reception.handle(.progress(Self.part("Robot 36 Color", height: 240, lines: 1)))
        #expect(reception.items.count == 1)
    }

    @Test("an image that gets no new lines for 5 s has ended: what arrived is kept, and the receiver starts afresh")
    func quiet() async {
        let clock = ManualClock()
        let reception = reception(quiet: clock)
        reception.handle(.progress(Self.part("PD 120", height: 496, lines: 50)))
        await clock.waitForSleepers(1)
        clock.advance(by: .seconds(4))
        reception.handle(.progress(Self.part("PD 120", height: 496, lines: 60)))
        await clock.waitForSleepers(1)
        clock.advance(by: .seconds(4))
        #expect(reception.progress != nil)  // the second image's wait started anew
        clock.advance(by: .seconds(1))
        #expect(await KV4PTestSupport.eventually { reception.progress == nil })
        #expect(reception.items.map(\.mode) == ["PD 120"])

        // Too little to keep; and a complete image ends the wait.
        reception.handle(.progress(Self.part("PD 120", height: 496, lines: 10)))
        await clock.waitForSleepers(1)
        clock.advance(by: .seconds(5))
        #expect(await KV4PTestSupport.eventually { reception.progress == nil })
        reception.handle(.progress(Self.part("Martin 1", height: 256, lines: 100)))
        reception.handle(.completed(Self.image))
        clock.advance(by: .seconds(5))
        #expect(reception.items.count == 2)
    }

    @Test("switched off, an image under way is not kept when its wait ends")
    func quietWhenOff() async {
        let clock = ManualClock()
        let reception = reception(quiet: clock)
        reception.handle(.progress(Self.part("PD 120", height: 496, lines: 400)))
        await clock.waitForSleepers(1)
        reception.isEnabled = false
        clock.advance(by: .seconds(5))
        await Task.yield()
        #expect(reception.items.isEmpty)
    }

    @Test("the image under way can be thrown away; it is not kept later")
    func discard() async {
        let clock = ManualClock()
        let reception = reception(quiet: clock)
        reception.handle(.progress(Self.part("Martin 1", height: 256, lines: 200)))
        await clock.waitForSleepers(1)
        reception.discardUnderWay()
        #expect(reception.progress == nil)
        clock.advance(by: .seconds(5))
        await Task.yield()
        #expect(reception.items.isEmpty)
    }
}
