import Foundation
import KV4PAudio
import Testing

@testable import KV4PSSTV

/// The encoder against PySSTV, sample by sample (tools/sstv-vectors, ADR-0063), and through the radio's ADPCM into
/// the decoder, which is Robot36 ported exactly: so Robot36 decodes the encoder's signal.
@Suite("SSTV encoder")
struct SSTVEncoderTests {
    struct Vectors: Decodable {
        struct Mode: Decodable, Sendable, CustomTestStringConvertible {
            let mode: String
            let count: Int
            let samples: [Double]
            var testDescription: String { mode }
        }

        let sampleRate: Int
        let stride: Int
        let modes: [Mode]
    }

    static let vectors: Vectors? = Bundle.module.url(
        forResource: "sstv-encoder",
        withExtension: "json",
        subdirectory: "Vectors"
    )
    .flatMap { try? Data(contentsOf: $0) }
    .flatMap { try? JSONDecoder().decode(Vectors.self, from: $0) }

    /// The pattern of the vectors, as signals.py draws it.
    static func pattern(_ mode: SSTVEncoder.Mode) -> SSTVImage {
        var pixels: [UInt32] = []
        for y in 0..<mode.height {
            for x in 0..<mode.width {
                let red = UInt32((x * 7 + y * 3) % 256)
                let green = UInt32((x * y) % 256)
                let blue = UInt32((x + 5 * y) % 256)
                pixels.append(0xff00_0000 | red << 16 | green << 8 | blue)
            }
        }
        return SSTVImage(mode: mode.name, width: mode.width, height: mode.height, pixels: pixels)
    }

    static let bars: [UInt32] = [
        0xffff_ffff, 0xffff_ff00, 0xff00_ffff, 0xff00_ff00, 0xffff_00ff, 0xffff_0000, 0xff00_00ff, 0xff00_0000,
    ]

    /// Colour bars from the left to the right, over the whole height.
    static func card(_ mode: SSTVEncoder.Mode) -> SSTVImage {
        let pixels = (0..<mode.height).flatMap { _ in
            (0..<mode.width).map { x in bars[x * bars.count / mode.width] }
        }
        return SSTVImage(mode: mode.name, width: mode.width, height: mode.height, pixels: pixels)
    }

    @Test("vector file is present, with every mode")
    func vectorsPresent() throws {
        let vectors = try #require(Self.vectors)
        #expect(vectors.sampleRate == 16000)
        #expect(vectors.modes.map(\.mode) == SSTVEncoder.Mode.allCases.map(\.rawValue))
    }

    @Test("the signal is PySSTV's, sample by sample", arguments: vectors?.modes ?? [])
    func matchesPySSTV(vector: Vectors.Mode) throws {
        let mode = try #require(SSTVEncoder.Mode(rawValue: vector.mode))
        let samples = try SSTVEncoder(mode: mode).samples(of: Self.pattern(mode))
        #expect(samples.count == vector.count)
        let stride = try #require(Self.vectors).stride
        let differences = vector.samples.enumerated().map { index, expected in
            abs(Double(samples[index * stride]) - expected)
        }
        #expect(differences.max() ?? 1 < 1e-6)
    }

    @Test("the duration is that of the signal", arguments: SSTVEncoder.Mode.allCases)
    func duration(mode: SSTVEncoder.Mode) throws {
        let encoder = SSTVEncoder(mode: mode)
        let samples = try encoder.samples(of: Self.card(mode))
        #expect(abs(encoder.seconds - Double(samples.count) / 16000) < 1.0 / 16000)
    }

    @Test("through the radio's ADPCM, the decoder finds the mode and the colours", arguments: SSTVEncoder.Mode.allCases)
    func roundTrip(mode: SSTVEncoder.Mode) throws {
        let signal = try SSTVEncoder(mode: mode).samples(of: Self.card(mode))
        var encoder = ImaAdpcm.Encoder()
        let decoder = SSTVDecoder(sampleRate: 16000)
        let pcm = signal.map { Int16(($0 * 16000).rounded()) } + [Int16](repeating: 0, count: 16000)
        for start in stride(from: 0, to: pcm.count, by: 249) {
            let block = encoder.encodeBlock(Array(pcm[start..<min(start + 249, pcm.count)]))
            _ = decoder.process(ImaAdpcm.decodeBlock(block, maxSamples: 249).map { Float($0) / 32768 })
        }
        let image = decoder.image
        #expect(decoder.modeName == mode.name)
        #expect(image.width == mode.width && image.height == mode.height && image.line == mode.height)
        // The middle of each bar, halfway down: each channel within a tenth of its range.
        for (index, bar) in Self.bars.enumerated() {
            let x = (2 * index + 1) * mode.width / (2 * Self.bars.count)
            let pixel = image.pixels[mode.height / 2 * image.width + x]
            for shift in [16, 8, 0] as [UInt32] {
                let expected = Int(bar >> shift & 0xff)
                let decoded = Int(pixel >> shift & 0xff)
                #expect(abs(decoded - expected) <= 26, "\(mode.name), bar \(index)")
            }
        }
    }

    @Test("names and sizes are those of the decoder")
    func modes() {
        #expect(
            SSTVEncoder.Mode.allCases.map(\.name) == ["Robot 36 Color", "Martin 1", "Scottie 1", "PD 120", "PD 180"]
        )
        #expect(SSTVEncoder.Mode.allCases.map(\.width) == [320, 320, 320, 640, 640])
        #expect(SSTVEncoder.Mode.allCases.map(\.height) == [240, 256, 256, 496, 496])
    }

    @Test("an image of another size is refused")
    func wrongSize() {
        let image = SSTVImage(mode: "", width: 1, height: 1, pixels: [0])
        #expect(throws: SSTVEncoder.Failure.wrongSize) { try SSTVEncoder(mode: .robot36).samples(of: image) }
    }

    @Test("colours become JPEG's YCbCr, rounded")
    func ycbcr() {
        func converted(_ pixel: UInt32) -> [Int] {
            let (y, cb, cr) = SSTVEncoder.ycbcr(pixel)
            return [y, cb, cr]
        }
        #expect(converted(0xffff_ffff) == [255, 128, 128])
        #expect(converted(0xff00_0000) == [0, 128, 128])
        #expect(converted(0xffff_0000) == [76, 85, 255])
        #expect(converted(0xff00_00ff) == [29, 255, 107])
    }
}
