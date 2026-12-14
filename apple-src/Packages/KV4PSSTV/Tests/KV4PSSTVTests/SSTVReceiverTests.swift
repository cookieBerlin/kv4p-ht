import Dispatch
import Foundation
import KV4PTestSupport
import Synchronization
import Testing

@testable import KV4PSSTV

@Suite("SSTV receiver")
struct SSTVReceiverTests {
    /// The received audio of a vector, in the radio's blocks of 128 bytes.
    static func blocks(_ name: String) throws -> [[UInt8]] {
        let vector = try #require(SSTVDecoderVectorTests.vectors.first { $0.name == name })
        let adpcm = try #require(Data(base64Encoded: vector.input.adpcm))
        return stride(from: 0, to: adpcm.count, by: 128).map { [UInt8](adpcm[$0..<min($0 + 128, adpcm.count)]) }
    }

    /// A receiver whose events are recorded; `flush` waits for the blocks to be decoded.
    final class Harness: Sendable {
        final class Log: Sendable {
            let events = Mutex<[SSTVReceiver.Event]>([])
        }

        let log = Log()
        let queue = DispatchQueue(label: "test")
        let receiver: SSTVReceiver

        init() {
            let log = log
            receiver = SSTVReceiver(queue: queue) { event in log.events.withLock { $0.append(event) } }
        }

        func feed(_ blocks: [[UInt8]]) -> [SSTVReceiver.Event] {
            for block in blocks { receiver.receive(block: block) }
            queue.sync {}
            return log.events.withLock { $0 }
        }
    }

    @Test("reports a complete image once, after the image as it builds up")
    func completeImage() throws {
        let events = Harness().feed(try Self.blocks("robot36_complete"))
        guard case .completed(let image) = events.last else {
            Issue.record("no complete image")
            return
        }
        #expect(image.mode == "Robot 36 Color")
        #expect(image.width == 320 && image.height == 240 && image.pixels.count == 320 * 240)
        let expected = try #require(SSTVDecoderVectorTests.vectors.first { $0.name == "robot36_complete" })
        let buffer = SSTVPixelBuffer(width: 320, height: 240, line: 240, pixels: image.pixels)
        let means = SSTVDecoderVectorTests.rowMeans(buffer, rows: 240)
        SSTVDecoderVectorTests.expectClose(means, expected.expected.image.rowMeans, "image rows")
        #expect(events.dropLast().allSatisfy { if case .progress = $0 { true } else { false } })
        let lines = events.compactMap { event -> Int? in
            if case .progress(let progress) = event { progress.lines } else { nil }
        }
        // At most every 250 ms of audio: Robot 36 sends 1.7 rows in that time.
        #expect(lines.count > 100 && lines.count < 150)
        #expect(lines == lines.sorted() && lines.first == 0)
    }

    @Test("an image under way shows the rows done and leaves the others black")
    func progress() throws {
        let events = Harness().feed(Array(try Self.blocks("robot36_complete").prefix(400)))
        guard case .progress(let progress) = events.last else {
            Issue.record("no progress")
            return
        }
        #expect(progress.image.mode == "Robot 36 Color" && progress.lines > 0 && progress.lines < 240)
        #expect(progress.image.pixels[(progress.lines - 1) * 320] != 0)
        #expect(progress.image.pixels.dropFirst(progress.lines * 320).allSatisfy { $0 == 0xff00_0000 })
    }

    @Test("off, it decodes nothing; a reset starts anew")
    func offAndReset() throws {
        let harness = Harness()
        let blocks = try Self.blocks("robot36_complete")
        harness.receiver.isEnabled = false
        #expect(harness.feed(blocks).isEmpty)
        harness.receiver.isEnabled = true
        #expect(harness.receiver.isEnabled)
        _ = harness.feed(Array(blocks.prefix(1500)))
        harness.receiver.reset()
        let events = harness.feed(Array(blocks.dropFirst(1500)))
        #expect(!events.contains { if case .completed = $0 { true } else { false } })
    }

    @Test("lines without a VIS code start no image")
    func withoutVIS() throws {
        #expect(Harness().feed(try Self.blocks("robot36_without_vis")).isEmpty)
    }

    @Test("other audio is not SSTV: the voice of FreeDV and the app's own tones")
    func otherAudio() {
        let harness = Harness()
        harness.receiver.receive(samples: [Int16](repeating: 1000, count: 16000))
        harness.receiver.receive(tone: [Int16](repeating: 1000, count: 16000))
        #expect(harness.feed([]).isEmpty)
    }

    @Test("the microphone's samples are decoded in pieces of any length", arguments: [160, 4800])
    func microphone(length: Int) throws {
        let harness = Harness()
        let signal = try SSTVEncoder(mode: .robot36).samples(of: SSTVEncoderTests.card(.robot36))
        let heard = signal.map { Int16($0 * 8000) } + [Int16](repeating: 0, count: 16000)
        for start in stride(from: 0, to: heard.count, by: length) {
            harness.receiver.listen(Array(heard[start..<min(start + length, heard.count)]))
        }
        guard case .completed(let image) = harness.feed([]).last else {
            Issue.record("no complete image")
            return
        }
        #expect(image.mode == "Robot 36 Color")
    }
}
