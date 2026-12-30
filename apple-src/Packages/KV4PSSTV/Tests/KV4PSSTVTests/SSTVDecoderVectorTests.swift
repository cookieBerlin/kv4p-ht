import Foundation
import KV4PAudio
import KV4PTestSupport
import Testing

@testable import KV4PSSTV

/// Checks the decoder against the unmodified Robot36, which decoded the same signals after the radio's ADPCM
/// (tools/sstv-vectors, ADR-0063).
@Suite("SSTV decoder vectors")
struct SSTVDecoderVectorTests {
    struct Input: Decodable, Sendable {
        let samples: Int
        let adpcm: String
    }

    struct Buffer: Decodable, Sendable {
        let width: Int?
        let height: Int?
        let line: Int
        let pixels: String?
        /// Red, green and blue of each row, flattened.
        let rowMeans: [Double]
    }

    struct Expected: Decodable, Sendable {
        let mode: String
        /// "1" for each block of 20 ms after which there were new lines.
        let newLines: String
        let image: Buffer
        let scope: Buffer
    }

    static let vectors = (try? VectorFile<Input, Expected>.load("sstv", from: .module)) ?? []

    /// The radio's ADPCM, decoded as the app receives it: blocks of 249 samples in 128 bytes.
    static func pcm(_ input: Input) throws -> [Int16] {
        let adpcm = try #require(Data(base64Encoded: input.adpcm))
        let blockBytes = ImaAdpcm.encodedSize(samples: 249)
        var pcm: [Int16] = []
        var offset = 0
        while pcm.count < input.samples {
            let block = adpcm[offset..<min(offset + blockBytes, adpcm.count)]
            pcm += ImaAdpcm.decodeBlock(block, maxSamples: min(249, input.samples - pcm.count))
            offset += blockBytes
        }
        return pcm
    }

    @Test("vector file is present")
    func vectorsPresent() {
        #expect(Self.vectors.count == 19)
    }

    @Test("decodes what Robot36 decodes", arguments: vectors)
    func decodes(vector: VectorFile<Input, Expected>.Vector) throws {
        let pcm = try Self.pcm(vector.input)
        let decoder = SSTVDecoder(sampleRate: 16000)
        var newLines = ""
        for start in stride(from: 0, to: pcm.count, by: 320) {
            let block = pcm[start..<min(start + 320, pcm.count)].map { Float($0) / 32768 }
            newLines += decoder.process(block) ? "1" : "0"
        }
        let expected = vector.expected
        #expect(decoder.modeName == expected.mode)
        #expect(newLines == expected.newLines)
        #expect(decoder.image.width == expected.image.width)
        #expect(decoder.image.height == expected.image.height)
        #expect(decoder.image.line == expected.image.line)
        #expect(decoder.scope.line == expected.scope.line)
        let imageRows = max(0, min(decoder.image.line, decoder.image.height))
        Self.expectClose(Self.rowMeans(decoder.image, rows: imageRows), expected.image.rowMeans, "image rows")
        Self.expectClose(Self.rowMeans(decoder.scope, rows: decoder.scope.line), expected.scope.rowMeans, "scope rows")
        let pixels = try #require(Data(base64Encoded: expected.image.pixels ?? ""))
        #expect(Self.rgb(decoder.image, bytes: pixels.count) == pixels.map(Double.init), "image pixels")
    }

    static func rgb(_ buffer: SSTVPixelBuffer, bytes: Int) -> [Double] {
        buffer.pixels.prefix(bytes / 3).flatMap { pixel in
            [Double((pixel >> 16) & 0xff), Double((pixel >> 8) & 0xff), Double(pixel & 0xff)]
        }
    }

    static func rowMeans(_ buffer: SSTVPixelBuffer, rows: Int) -> [Double] {
        (0..<rows).flatMap { row in
            let pixels = buffer.pixels[row * buffer.width..<(row + 1) * buffer.width]
            return [16, 8, 0].map { shift in
                let sum = pixels.reduce(0) { $0 + Int(($1 >> UInt32(shift)) & 0xff) }
                return (Double(sum) / Double(buffer.width) * 100).rounded() / 100
            }
        }
    }

    /// The same values: pixels exactly, means of rows up to their last digit, as the generator rounds a mean that
    /// ends in 5 differently from `rounded()`.
    static func expectClose(_ actual: [Double], _ expected: [Double], _ what: String) {
        #expect(actual.count == expected.count, "\(what): count")
        let largest = zip(actual, expected).map { abs($0 - $1) }.max() ?? 0
        #expect(largest <= 0.0101, "\(what): largest difference \(largest)")
    }
}
