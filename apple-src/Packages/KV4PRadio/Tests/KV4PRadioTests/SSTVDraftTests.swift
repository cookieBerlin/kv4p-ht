import Foundation
import KV4PPersistence
import KV4PSSTV
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// The image the editor shows, its placeholders and its template (ADR-0083).
@MainActor
@Suite("SSTV draft")
struct SSTVDraftTests {
    typealias Setup = RadioViewModelAccessToneTests.Setup

    @Test("a draft becomes a template once it has a photo and a name, and is read from it again")
    func template() throws {
        var draft = SSTVDraft()
        draft.name = " CQ "
        #expect(draft.template == nil)
        draft.use(try #require(RadioViewModelSSTVSendTests.photo))
        draft.mode = .pd120
        draft.layout.captions.append(SSTVCaption(text: "CQ"))
        let template = try #require(draft.template)
        #expect(template.name == "CQ" && template.picture?.mode == .pd120)
        var read = try #require(SSTVDraft(template))
        #expect(read.templateId == template.id && read.source?.width == 64)
        #expect(read.template == template)
        #expect(read != draft)
        let saved = read
        #expect(read == saved)
        read.name = " "
        #expect(read.template == nil && read != saved)
    }

    @Test("a series or an unreadable image is no draft")
    func unreadable() {
        #expect(SSTVDraft(SSTVTemplateLibraryTests.series("A")) == nil)
        let picture = SSTVTemplate.Picture(mode: .robot36, layout: .standard, image: Data([1]))
        #expect(SSTVDraft(SSTVTemplate(name: "A", content: .picture(picture))) == nil)
    }

    @Test("another photo starts in its middle again, and the texts stay")
    func otherPhoto() throws {
        var draft = RadioViewModelSSTVSendTests.draft
        draft.layout.zoom = 3
        draft.layout.centreX = 0.1
        draft.layout.centreY = 0.9
        draft.use(try #require(RadioViewModelSSTVSendTests.photo))
        #expect(draft.layout.zoom == 1 && draft.layout.centreX == 0.5 && draft.layout.centreY == 0.5)
        #expect(draft.layout.placeholders == [.call])
    }

    @Test(
        "the locator of a place",
        arguments: [
            (0.0, 0.0, "JJ00aa"), (51.4779, -0.0015, "IO91xl"), (-34.6, -58.4, "GF05tj"), (90, 180, "RR99xx"),
            (-90, -180, "AA00aa"),
        ]
    )
    func locator(latitude: Double, longitude: Double, locator: String) {
        #expect(GeoPoint(latitude: latitude, longitude: longitude).locator == locator)
    }

    @Test("placeholders are what the app knows now; the rest is left out, but shown in the editor")
    func values() async {
        let location = FakeLocation()
        let model = RadioViewModel(
            makeController: { _, _ in RadioController(transport: ScriptedTransport()) },
            serialDevices: { [] },
            location: location,
            now: { 1_765_700_000_000 }
        )
        let layout = SSTVLayout(captions: SSTVPlaceholder.allCases.map { SSTVCaption(text: $0.token) })
        #expect(model.missingPlaceholders(in: layout) == [.call, .freq, .locator])
        #expect(model.filled(layout).captions.map(\.text) == ["", "2025-12-14", "08:13 UTC", "", ""])
        #expect(model.filled(layout, forEditor: true).captions.map(\.text).first == "{call}")
        model.callsign = "N0CALL"
        await model.locateForSSTV()
        #expect(model.missingPlaceholders(in: layout) == [.freq])
        #expect(model.sstvValues[.locator]?.count == 6)
        #expect(model.missingPlaceholders(in: SSTVLayout()).isEmpty)
    }

    @Test("on air the frequency is known, and an image without our callsign is told")
    func onAir() async {
        let setup = Setup()
        let model = setup.model
        #expect(!model.lacksCallsign(SSTVLayout()))
        await setup.connected()
        #expect(model.sstvValues[.freq] == "146.520 MHz")
        #expect(model.lacksCallsign(SSTVLayout()) && !model.lacksCallsign(.standard))
        #expect(!model.lacksCallsign(SSTVLayout(captions: [SSTVCaption(text: "cq de n0call")])))
        model.callsign = ""
        #expect(!model.lacksCallsign(SSTVLayout()))
    }
}
