import Foundation
import KV4PProtocol

/// The SSTV encoder (ADR-0063, roadmap 6.2a): an image becomes the tones of a mode behind its VIS code, from a
/// phase-continuous oscillator. Timing and layout are PySSTV's, which its golden vectors compare sample by sample:
/// each tone lasts whole samples, and the fraction left over goes to the next one.
public struct SSTVEncoder: Sendable {
    /// The modes the app sends, as the decoder names them.
    public enum Mode: String, CaseIterable, Sendable {
        case robot36, martin1, scottie1, pd120, pd180

        public var name: String {
            switch self {
            case .robot36: "Robot 36 Color"
            case .martin1: "Martin 1"
            case .scottie1: "Scottie 1"
            case .pd120: "PD 120"
            case .pd180: "PD 180"
            }
        }

        public var width: Int {
            switch self {
            case .robot36, .martin1, .scottie1: 320
            case .pd120, .pd180: 640
            }
        }

        public var height: Int {
            switch self {
            case .robot36: 240
            case .martin1, .scottie1: 256
            case .pd120, .pd180: 496
            }
        }

        var visCode: Int {
            switch self {
            case .robot36: 0x08
            case .martin1: 0x2c
            case .scottie1: 0x3c
            case .pd120: 0x5f
            case .pd180: 0x60
            }
        }
    }

    public enum Failure: Error, Equatable {
        /// The image is not of the mode's width and height.
        case wrongSize
    }

    /// A tone: its frequency in Hz and how long it lasts in ms.
    typealias Tone = (frequency: Double, milliseconds: Double)

    static let syncFrequency = 1200.0
    static let blackFrequency = 1500.0
    static let leaderFrequency = 1900.0
    static let whiteFrequency = 2300.0

    public let mode: Mode
    public let sampleRate: Int

    public init(mode: Mode, sampleRate: Int = KV4P.audioSampleRate) {
        self.mode = mode
        self.sampleRate = sampleRate
    }

    /// How long the signal lasts, in seconds, whatever the image.
    public var seconds: Double {
        let image = SSTVImage(
            mode: mode.name,
            width: mode.width,
            height: mode.height,
            pixels: Array(repeating: 0, count: mode.width * mode.height)
        )
        return tones(of: image).reduce(0) { $0 + $1.milliseconds } / 1000
    }

    /// The signal, between -1 and 1, at `sampleRate`.
    public func samples(of image: SSTVImage) throws(Failure) -> [Float] {
        guard image.width == mode.width, image.height == mode.height else { throw .wrongSize }
        let samplesPerMillisecond = Double(sampleRate) / 1000
        let factor = 2 * Double.pi / Double(sampleRate)
        var output: [Float] = []
        output.reserveCapacity(Int(seconds * Double(sampleRate)) + 1)
        var due = 0.0
        var phase = 0.0
        for tone in tones(of: image) {
            due += samplesPerMillisecond * tone.milliseconds
            let count = Int(due)
            let step = tone.frequency * factor
            for index in 0..<count {
                output.append(Float(sin(Double(index) * step + phase)))
            }
            phase += Double(count) * step
            due -= Double(count)
        }
        return output
    }

    /// The VIS code and the lines of the image.
    func tones(of image: SSTVImage) -> [Tone] {
        var tones: [Tone] = [
            (Self.leaderFrequency, 300), (Self.syncFrequency, 10), (Self.leaderFrequency, 300),
            (Self.syncFrequency, 30),
        ]
        // Seven bits, the least significant first, and the even parity: 1100 Hz for a one, 1300 Hz for a zero.
        let bits = (0..<7).map { mode.visCode >> $0 & 1 } + [mode.visCode.nonzeroBitCount % 2]
        tones += bits.map { ($0 == 1 ? 1100 : 1300, 30) }
        tones.append((Self.syncFrequency, 30))
        switch mode {
        case .robot36: tones += robot36(image)
        case .martin1: tones += rgb(image, sync: 4.862, gap: 0.572, scan: 146.432, isScottie: false)
        case .scottie1: tones += rgb(image, sync: 9, gap: 1.5, scan: 138.24 - 1.5, isScottie: true)
        case .pd120: tones += pd(image, pixel: 0.19)
        case .pd180: tones += pd(image, pixel: 0.286)
        }
        return tones
    }

    /// 1500 Hz for 0 up to 2300 Hz for 255.
    static func frequency(_ value: Double) -> Double {
        blackFrequency + 800 * value / 255
    }

    /// Green, blue and red after each other. Martin: the sync pulse first, a gap before green and after each
    /// colour. Scottie: a gap before and after each colour, the sync pulse before red.
    private func rgb(_ image: SSTVImage, sync: Double, gap: Double, scan: Double, isScottie: Bool) -> [Tone] {
        let pixel = scan / Double(image.width)
        var tones: [Tone] = []
        for line in 0..<image.height {
            if !isScottie { tones.append((Self.syncFrequency, sync)) }
            for shift in [8, 0, 16] as [UInt32] {
                if isScottie, shift == 16 { tones.append((Self.syncFrequency, sync)) }
                if isScottie || shift == 8 { tones.append((Self.blackFrequency, gap)) }
                for x in 0..<image.width {
                    let value = image.pixels[line * image.width + x] >> shift & 0xff
                    tones.append((Self.frequency(Double(value)), pixel))
                }
                tones.append((Self.blackFrequency, gap))
            }
        }
        return tones
    }

    /// Luma on every line; red difference on even lines, blue difference on odd ones, at half the time.
    private func robot36(_ image: SSTVImage) -> [Tone] {
        let lumaPixel = 88 / Double(image.width)
        let chromaPixel = 44 / Double(image.width)
        var tones: [Tone] = []
        for line in 0..<image.height {
            let row = (0..<image.width).map { Self.ycbcr(image.pixels[line * image.width + $0]) }
            let isEven = line % 2 == 0
            tones.append((Self.syncFrequency, 9))
            tones.append((Self.blackFrequency, 3))
            tones += row.map { (Self.frequency(Double($0.y)), lumaPixel) }
            tones.append((isEven ? Self.blackFrequency : Self.whiteFrequency, 4.5))
            tones.append((Self.leaderFrequency, 1.5))
            tones += row.map { (Self.frequency(Double(isEven ? $0.cr : $0.cb)), chromaPixel) }
        }
        return tones
    }

    /// Two lines at a time: luma of the first, the mean red and blue difference of both, luma of the second.
    private func pd(_ image: SSTVImage, pixel: Double) -> [Tone] {
        var tones: [Tone] = []
        for line in stride(from: 0, to: image.height, by: 2) {
            let first = (0..<image.width).map { Self.ycbcr(image.pixels[line * image.width + $0]) }
            let second = (0..<image.width).map { Self.ycbcr(image.pixels[(line + 1) * image.width + $0]) }
            tones.append((Self.syncFrequency, 20))
            tones.append((Self.blackFrequency, 2.08))
            tones += first.map { (Self.frequency(Double($0.y)), pixel) }
            tones += zip(first, second).map { (Self.frequency(Double($0.cr + $1.cr) / 2), pixel) }
            tones += zip(first, second).map { (Self.frequency(Double($0.cb + $1.cb) / 2), pixel) }
            tones += second.map { (Self.frequency(Double($0.y)), pixel) }
        }
        return tones
    }

    /// JPEG's YCbCr (ITU-T T.871) of a pixel 0xAARRGGBB, rounded half up and kept in 0...255.
    static func ycbcr(_ pixel: UInt32) -> (y: Int, cb: Int, cr: Int) {
        let red = Double(pixel >> 16 & 0xff)
        let green = Double(pixel >> 8 & 0xff)
        let blue = Double(pixel & 0xff)
        let y = 0.299 * red + 0.587 * green + 0.114 * blue
        let cb = 128 - 0.168736 * red - 0.331264 * green + 0.5 * blue
        let cr = 128 + 0.5 * red - 0.418688 * green - 0.081312 * blue
        func byte(_ value: Double) -> Int { min(255, Int((value + 0.5).rounded(.down))) }
        return (byte(y), byte(cb), byte(cr))
    }
}
