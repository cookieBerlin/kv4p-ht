import CoreGraphics
import Foundation
import ImageIO
import KV4PAudio
import KV4PPersistence
import KV4PSimulator
import KV4PTestSupport
import Testing
import UniformTypeIdentifiers

@testable import KV4PProtocol
@testable import KV4PRadio

/// Sending an SSTV image (ADR-0063, roadmap 6.2b): the picture, what blocks it, progress and stop.
@MainActor
@Suite("Radio view model: SSTV sending")
struct RadioViewModelSSTVSendTests {
    typealias Setup = RadioViewModelAccessToneTests.Setup

    static var photo: CGImage? {
        SSTVImage(mode: "", width: 64, height: 48, pixels: Array(repeating: 0xff20_8040, count: 64 * 48)).cgImage
    }

    /// The photo to send, in Robot 36 with the callsign.
    static var draft: SSTVDraft {
        var draft = SSTVDraft()
        if let photo { draft.use(photo) }
        return draft
    }

    @Test("it needs a radio, a callsign, the allowed range, analog voice, and not listen-only")
    func blocked() async {
        let setup = Setup()
        let model = setup.model
        let silent = RadioViewModelTests.model()  // which cannot play it as sound either
        #expect(silent.sstvSendBlockedText != nil && !silent.canSendSSTV)
        await setup.connected()
        #expect(model.sstvSendBlockedText == nil)
        #expect(model.canSendSSTV)

        model.callsign = ""
        #expect(model.sstvSendBlockedText == "Set your callsign to transmit.")
        model.callsign = "N0CALL"
        model.isListenOnly = true
        #expect(model.sstvSendBlockedText == "Listen only: this app does not transmit.")
        model.isListenOnly = false

        var limits = TXLimits()
        limits.max2m = 146
        model.txLimits = limits
        #expect(await RadioViewModelTests.eventually(model) { !$0.canTransmit })
        #expect(model.sstvSendBlockedText?.hasPrefix("Can't transmit here") == true)
        model.txLimits = TXLimits()
        #expect(await RadioViewModelTests.eventually(model) { $0.canTransmit })

        model.isFreeDV = true
        #expect(await RadioViewModelTests.eventually(model) { $0.isFreeDV })
        #expect(model.sstvSendBlockedText == "SSTV goes out as analog FM: turn FreeDV off to send an image.")
        model.isFreeDV = false
        #expect(await RadioViewModelTests.eventually(model) { $0.canSendSSTV })

        await model.pressPTT()
        #expect(model.sstvSendBlockedText == nil)
        #expect(!model.canSendSSTV)  // already on air
        await model.releasePTT()
    }

    @Test("sending shows the image and its progress, without the microphone and without a message")
    func sends() async throws {
        let setup = Setup()
        await setup.connected()
        let model = setup.model
        model.sstvDraft = Self.draft
        let send = Task { await model.sendSSTV(model.sstvDraft, over: .radio) }
        #expect(await RadioViewModelTests.eventually(model) { $0.sstvOutgoing != nil })
        #expect(model.sstvOutgoing?.image.mode == "Robot 36 Color")
        #expect(await RadioViewModelTests.eventually(model) { $0.isSendingSSTV })
        #expect(!model.canPress(.ptt) && !model.canPress(.accessTone))
        let full = try #require(model.sstvSecondsLeft)
        #expect(abs(full - SSTVEncoder(mode: .robot36).seconds) < 1)
        await setup.run(until: send)
        #expect(await send.value)
        #expect(!model.isSendingSSTV && !model.isTransmitting)
        #expect(model.sstvOutgoing == nil && model.sstvSecondsLeft == nil)
        #expect(model.message == nil)
        #expect(setup.microphone.starts == 0)
        #expect(!setup.log.calls.contains { $0.hasPrefix("lower") || $0 == "silence" })
    }

    @Test("stop ends it at once, without a message")
    func stops() async {
        let setup = Setup()
        await setup.connected()
        let model = setup.model
        model.sstvDraft = Self.draft
        let send = Task { await model.sendSSTV(model.sstvDraft, over: .radio) }
        #expect(await RadioViewModelTests.eventually(model) { $0.isSendingSSTV })
        await model.stopSSTV()
        await setup.run(until: send)
        #expect(await !send.value)
        #expect(!model.isTransmitting && model.sstvOutgoing == nil)
        #expect(model.message == nil)
    }

    @Test("stop while the signal is being made sends nothing")
    func stopsBeforeSending() async {
        let setup = Setup()
        await setup.connected()
        let model = setup.model
        model.sstvDraft = Self.draft
        // Made only when the test lets it.
        let (gate, open) = AsyncStream.makeStream(of: Void.self)
        model.makeSSTVSignal = { _, _ in
            for await _ in gate { break }
            return [Int16](repeating: 8000, count: 16000)
        }
        let send = Task { await model.sendSSTV(model.sstvDraft, over: .radio) }
        #expect(await RadioViewModelTests.eventually(model) { $0.sstvOutgoing != nil })
        await model.stopSSTV()
        #expect(model.sstvOutgoing == nil)
        open.yield()
        _ = await send.value
        #expect(!model.isTransmitting && model.sstvOutgoing == nil && model.message == nil)
    }

    @Test("a radio that does not transmit within 2 s is reported")
    func notTransmitting() async {
        let setup = Setup(respond: false)
        await setup.model.connect()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReady })
        setup.model.frequencyText = "146.52"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.canSendSSTV })
        setup.model.sstvDraft = Self.draft
        let send = Task { await setup.model.sendSSTV(setup.model.sstvDraft, over: .radio) }
        await setup.run(until: send)
        #expect(setup.model.message == "The radio did not start transmitting, so the image did not go out.")
    }

    @Test("a busy radio is reported; without a photo, a radio or permission to send, nothing happens")
    func refused() async {
        let setup = Setup()
        let model = setup.model
        model.sstvDraft = Self.draft
        await model.sendSSTV(model.sstvDraft, over: .radio)  // no radio
        #expect(model.message == nil)
        await setup.connected()
        model.isListenOnly = true
        await model.sendSSTV(model.sstvDraft, over: .radio)
        #expect(model.message == nil && !model.isTransmitting)
        model.isListenOnly = false
        model.sstvDraft = SSTVDraft()
        await model.sendSSTV(model.sstvDraft, over: .radio)
        #expect(model.message == nil && !model.isTransmitting)

        model.sstvDraft = Self.draft
        await model.pressPTT()
        await model.sendSSTV(model.sstvDraft, over: .radio)
        #expect(model.message == "The radio is busy transmitting or scanning.")
        await model.releasePTT()
    }

    @Test("a received image becomes the picture to send back, in its mode if the app sends that one")
    func sendBack() async throws {
        let model = Setup().model
        let url = FileManager.default.temporaryDirectory.appending(path: "sstv-\(UUID().uuidString).png")
        defer { try? FileManager.default.removeItem(at: url) }
        let destination = try #require(
            CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil)
        )
        CGImageDestinationAddImage(destination, try #require(Self.photo), nil)
        #expect(CGImageDestinationFinalize(destination))

        let received = SSTVGalleryItem(id: "1", mode: "Martin 1", date: .now, frequency: nil, url: url)
        #expect(model.useForSSTV(received))
        #expect(model.sstvDraft.source?.width == 64 && model.sstvDraft.mode == .martin1)
        let other = SSTVGalleryItem(id: "2", mode: "Wraase SC2-180", date: .now, frequency: nil, url: url)
        #expect(model.useForSSTV(other))
        #expect(model.sstvDraft.mode == .martin1)
        let gone = SSTVGalleryItem(id: "3", mode: "PD 120", date: .now, frequency: nil, url: url.appending(path: "x"))
        #expect(!model.useForSSTV(gone))

        // In the frame of a template.
        let templates = RadioViewModelSSTVAcousticsTests.Setup().model
        var draft = Self.draft
        draft.name = "Plain"
        await templates.sstvTemplates.save(try #require(draft.template))
        draft.name = "Reply"
        draft.layout.received = SSTVReceivedFrame()
        await templates.sstvTemplates.save(try #require(draft.template))
        #expect(templates.sstvReplyTemplates.map(\.name) == ["Reply"])
        let template = try #require(templates.sstvReplyTemplates.first)
        let reply = try #require(templates.sstvReply(to: received, with: template))
        #expect(reply.received?.width == 64 && reply.templateId == template.id)
        #expect(templates.sstvReply(to: gone, with: template) == nil)
        #expect(model.sstvDraft.mode == .martin1)
    }
}
