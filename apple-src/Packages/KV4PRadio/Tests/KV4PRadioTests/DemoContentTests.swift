import KV4PAPRS
import KV4PPersistence
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// What the app shows in its demo mode, for the accessibility audit (ADR-0062).
@MainActor
@Suite("Demo content")
struct DemoContentTests {
    @Test("the demo brings memories, packets of each kind and chats")
    func content() async throws {
        let model = RadioViewModel(
            makeController: { _, _ in RadioController(transport: ScriptedTransport()) },
            serialDevices: { [] },
            memories: try SwiftDataMemoryRepository.inMemory()
        )
        model.callsign = "N0CALL"
        await model.loadDemoContent()
        #expect(
            await KV4PTestSupport.eventually {
                model.memories.count == DemoContent.memories(small: false).count
            }
        )
        #expect(Set(model.aprsEvents.map(\.kind)).isSuperset(of: [.message, .position, .object, .weather, .status]))
        #expect(model.conversations.map(\.peer) == ["N2CALL-7", "N1CALL"])
        #expect(model.newAPRSMessages > 0)
    }

    @Test("the demo brings received SSTV images and one under way, on each test card")
    func sstv() async throws {
        let model = RadioViewModel(
            makeController: { _, _ in RadioController(transport: ScriptedTransport()) },
            serialDevices: { [] },
            memories: try SwiftDataMemoryRepository.inMemory(),
            sstvGallery: SSTVReceptionTests.FakeGallery(),
            sstvTemplates: SSTVTemplateLibraryTests.FakeStore()
        )
        await model.loadDemoContent()
        #expect(Set(model.sstv.items.map(\.mode)) == ["Martin 1", "PD 120"])
        #expect(model.sstvTemplates.items.map(\.name) == ["CQ", "Report", "Evening"])
        let series = try #require(model.sstvTemplates.items.last?.series)
        #expect(model.sstvImages(of: series).map(\.name) == ["CQ", "Report", "CQ", "Report"])
        let progress = try #require(model.sstv.progress)
        #expect(progress.image.mode == "Robot 36 Color" && progress.lines > 0 && progress.lines < 240)
        #expect(model.sstv.quietWait == nil)  // no lines follow, and it stays nevertheless
        #expect(progress.image.pixels.dropFirst(progress.lines * 320).allSatisfy { $0 == 0xff00_0000 })
        let card = DemoContent.sstvCard(mode: "Martin 1", width: 320, height: 256)
        #expect(card.pixels.count == 320 * 256)
        #expect(card.pixels[0] == 0xffff_ffff && card.pixels[319] == 0xff00_0000)
        #expect(card.pixels[255 * 320] == 0xff00_0000 && card.pixels[255 * 320 + 319] == 0xffff_ffff)
    }

    @Test("the UI tests' demo stays small, so that each check of a screen keeps within the time XCTest gives it")
    func small() {
        #expect(DemoContent.memories(small: true).count <= 5)
        #expect(DemoContent.aprsLines(small: true).count <= 8)
    }

    @Test("the demo looks like a day on air: groups, stations around, a chat to read")
    func lively() async throws {
        let model = RadioViewModel(
            makeController: { _, _ in RadioController(transport: ScriptedTransport()) },
            serialDevices: { [] },
            memories: try SwiftDataMemoryRepository.inMemory()
        )
        model.callsign = "N0CALL"
        await model.loadDemoContent()
        #expect(
            await KV4PTestSupport.eventually {
                model.memories.count == DemoContent.memories(small: false).count
            }
        )
        #expect(model.groups.count >= 3)
        #expect(model.memories.count >= 10)
        let places = Set(model.mapStations.map { "\($0.point.latitude),\($0.point.longitude)" })
        #expect(places.count >= 6)
        let chat = model.aprsEvents.filter { $0.chatPeer(ownCallsign: "N0CALL") == "N1CALL" }
        #expect(chat.count >= 5)
        #expect(model.conversations.map(\.peer) == ["N2CALL-7", "N1CALL"])
    }

    @Test("a second time adds nothing, so the demo stays as it is")
    func once() async throws {
        let model = RadioViewModel(
            makeController: { _, _ in RadioController(transport: ScriptedTransport()) },
            serialDevices: { [] },
            memories: try SwiftDataMemoryRepository.inMemory()
        )
        model.callsign = "N0CALL"
        await model.loadDemoContent()
        let count = DemoContent.memories(small: false).count
        #expect(await KV4PTestSupport.eventually { model.memories.count == count })
        await model.loadDemoContent()
        #expect(model.memories.count == count)
    }
}
