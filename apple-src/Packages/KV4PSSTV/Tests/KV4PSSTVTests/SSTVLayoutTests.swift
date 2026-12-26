import Foundation
import Testing

@testable import KV4PSSTV

/// The texts of an image to send and their placeholders (ADR-0083).
@Suite("SSTV layout")
struct SSTVLayoutTests {
    @Test("an image starts with the callsign at the top left")
    func standard() throws {
        let caption = try #require(SSTVLayout.standard.captions.first)
        #expect(caption.text == "{call}" && caption.x == 0 && caption.y == 0)
        #expect(SSTVLayout.standard.placeholders == [.call])
    }

    @Test("placeholders become their values; what is not known is left out")
    func filling() {
        let layout = SSTVLayout(captions: [
            SSTVCaption(text: "{call} de {call} {locator}"), SSTVCaption(text: "{freq}"),
            SSTVCaption(text: "{other} 59"),
        ])
        #expect(layout.placeholders == [.call, .locator, .freq])
        let filled = layout.filled(with: [.call: "N0CALL", .time: "12:00 UTC"])
        #expect(filled.captions.map(\.text) == ["N0CALL de N0CALL", "", "{other} 59"])
        #expect(filled.captions.map(\.id) == layout.captions.map(\.id))
    }

    @Test("a new text goes to the first free line from the bottom, up to ten texts")
    func adding() throws {
        var layout = SSTVLayout.standard
        let added = layout.addCaption()
        let first = try #require(added)
        #expect(layout.captions.last?.id == first && layout.captions.last?.text == "")
        #expect(layout.captions.last?.x == 0.5 && layout.captions.last?.y == 1)
        layout.addCaption()
        #expect(layout.captions.last?.y == 0.875)
        layout.captions.removeAll { $0.id == first }
        layout.addCaption()
        #expect(layout.captions.last?.y == 1)
        while layout.canAddCaption { layout.addCaption() }
        #expect(layout.captions.count == SSTVLayout.captionLimit)
        let refused = layout.addCaption()
        #expect(refused == nil && layout.captions.count == 10)
    }

    @Test("with every line taken, a new text goes to the bottom")
    func addingWithoutRoom() {
        var layout = SSTVLayout(captions: stride(from: 0.0, through: 1, by: 0.125).map { SSTVCaption(text: "", y: $0) })
        layout.addCaption()
        #expect(layout.captions.last?.y == 1)
    }

    @Test("a text is one line of at most 60 characters")
    func line() {
        #expect(SSTVCaption.line("CQ\nfrom the\rpark") == "CQ from the park")
        #expect(SSTVCaption.line(String(repeating: "A", count: 70)).count == 60)
    }

    @Test("a layout is stored and read again as it was")
    func coding() throws {
        let layout = SSTVLayout(zoom: 2, centreX: 0.3, captions: [SSTVCaption(text: "CQ", colour: 0xff0000)])
        #expect(try JSONDecoder().decode(SSTVLayout.self, from: JSONEncoder().encode(layout)) == layout)
        var reply = layout
        reply.received = SSTVReceivedFrame()
        #expect(try JSONDecoder().decode(SSTVLayout.self, from: JSONEncoder().encode(reply)) == reply)
    }
}
