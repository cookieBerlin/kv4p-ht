// The SSTV modes and their scan lines, ported from Robot36 by Ahmet Inan (0BSD, ADR-0063). Without HF fax,
// which the app does not offer.

import Foundation

/// Pixels as 0xAARRGGBB, row by row; `line` is the next row to fill, -1 while no image is under way.
public struct SSTVPixelBuffer: Sendable {
    public var pixels: [UInt32]
    public var width: Int
    public var height: Int
    public var line: Int

    init(width: Int, height: Int) {
        pixels = Array(repeating: 0, count: width * height)
        self.width = width
        self.height = height
        line = 0
    }

    init(width: Int, height: Int, line: Int, pixels: [UInt32]) {
        self.pixels = pixels
        self.width = width
        self.height = height
        self.line = line
    }
}

enum ColorConverter {
    private static func clamp(_ value: Int) -> Int { min(max(value, 0), 255) }

    private static func level(_ value: Float) -> Int { clamp(javaRound(255 * value)) }

    private static func yuvToRGB(_ y: Int, _ u: Int, _ v: Int) -> UInt32 {
        let y = y - 16
        let u = u - 128
        let v = v - 128
        let red = clamp((298 * y + 409 * v + 128) >> 8)
        let green = clamp((298 * y - 100 * u - 208 * v + 128) >> 8)
        let blue = clamp((298 * y + 516 * u + 128) >> 8)
        return 0xff00_0000 | UInt32(red << 16 | green << 8 | blue)
    }

    static func gray(_ value: Float) -> UInt32 {
        let compressed = Float(sqrt(Double(min(max(value, 0), 1))))
        return 0xff00_0000 | 0x0001_0101 * UInt32(level(compressed))
    }

    static func rgb(_ red: Float, _ green: Float, _ blue: Float) -> UInt32 {
        0xff00_0000 | UInt32(level(red) << 16 | level(green) << 8 | level(blue))
    }

    static func yuvToRGB(_ y: Float, _ u: Float, _ v: Float) -> UInt32 {
        yuvToRGB(level(y), level(u), level(v))
    }

    /// Y, U and V packed as red, green and blue.
    static func yuvToRGB(_ yuv: UInt32) -> UInt32 {
        yuvToRGB(Int((yuv & 0x00ff_0000) >> 16), Int((yuv & 0x0000_ff00) >> 8), Int(yuv & 0x0000_00ff))
    }
}

/// A mode decodes one scan line into the first rows of a pixel buffer.
protocol SSTVMode: AnyObject {
    var name: String { get }
    /// -1 for the raw mode, which has none.
    var visCode: Int { get }
    var width: Int { get }
    var height: Int { get }
    var firstPixelSampleIndex: Int { get }
    var firstSyncPulseIndex: Int { get }
    var scanLineSamples: Int { get }
    /// Forgets what the mode remembers between lines; only Robot 36 does.
    func resetState()
    /// True if the scan line was decoded; `frequencyOffset` corrects the frequency, as expected minus actual.
    func decodeScanLine(
        _ pixels: inout SSTVPixelBuffer,
        scratch: inout [Float],
        scanLine: [Float],
        scopeWidth: Int,
        syncPulseIndex: Int,
        scanLineSamples: Int,
        frequencyOffset: Float
    ) -> Bool
}

extension SSTVMode {
    func resetState() {}
}

private func frequencyToLevel(_ frequency: Float, _ offset: Float) -> Float {
    0.5 * (frequency - offset + 1)
}

/// Filters the samples from `begin` to `end` forth and back, into levels between 0 (black) and 1 (white).
private func filter(
    _ filter: inout ExponentialMovingAverage,
    scratch: inout [Float],
    scanLine: [Float],
    from source: Int,
    into begin: Int,
    count: Int,
    frequencyOffset: Float
) {
    filter.reset()
    for i in 0..<count {
        scratch[begin + i] = filter.average(scanLine[source + i])
    }
    filter.reset()
    for i in (0..<count).reversed() {
        scratch[begin + i] = frequencyToLevel(filter.average(scratch[begin + i]), frequencyOffset)
    }
}

private func samples(_ seconds: Double, _ sampleRate: Int) -> Int {
    javaRound(seconds * Double(sampleRate))
}

/// Martin, Scottie and Wraase: red, green and blue one after the other.
final class RGBDecoder: SSTVMode {
    let name: String
    let visCode: Int
    let width: Int
    let height: Int
    let firstSyncPulseIndex: Int
    let scanLineSamples: Int
    private var lowPassFilter = ExponentialMovingAverage()
    private let beginSamples: Int
    private let redBeginSamples: Int
    private let redSamples: Int
    private let greenBeginSamples: Int
    private let greenSamples: Int
    private let blueBeginSamples: Int
    private let blueSamples: Int
    private let endSamples: Int

    init(
        name: String,
        code: Int,
        width: Int,
        height: Int,
        firstSyncPulseSeconds: Double,
        scanLineSeconds: Double,
        beginSeconds: Double,
        red: (begin: Double, end: Double),
        green: (begin: Double, end: Double),
        blue: (begin: Double, end: Double),
        endSeconds: Double,
        sampleRate: Int
    ) {
        self.name = name
        visCode = code
        self.width = width
        self.height = height
        firstSyncPulseIndex = samples(firstSyncPulseSeconds, sampleRate)
        scanLineSamples = samples(scanLineSeconds, sampleRate)
        beginSamples = samples(beginSeconds, sampleRate)
        redBeginSamples = samples(red.begin, sampleRate) - beginSamples
        redSamples = samples(red.end - red.begin, sampleRate)
        greenBeginSamples = samples(green.begin, sampleRate) - beginSamples
        greenSamples = samples(green.end - green.begin, sampleRate)
        blueBeginSamples = samples(blue.begin, sampleRate) - beginSamples
        blueSamples = samples(blue.end - blue.begin, sampleRate)
        endSamples = samples(endSeconds, sampleRate)
    }

    var firstPixelSampleIndex: Int { beginSamples }

    func decodeScanLine(
        _ pixels: inout SSTVPixelBuffer,
        scratch: inout [Float],
        scanLine: [Float],
        scopeWidth: Int,
        syncPulseIndex: Int,
        scanLineSamples: Int,
        frequencyOffset: Float
    ) -> Bool {
        guard syncPulseIndex + beginSamples >= 0, syncPulseIndex + endSamples <= scanLine.count else { return false }
        lowPassFilter.cutoff(frequency: Double(width), rate: Double(2 * greenSamples), order: 2)
        filter(
            &lowPassFilter,
            scratch: &scratch,
            scanLine: scanLine,
            from: syncPulseIndex + beginSamples,
            into: 0,
            count: endSamples - beginSamples,
            frequencyOffset: frequencyOffset
        )
        for i in 0..<width {
            pixels.pixels[i] = ColorConverter.rgb(
                scratch[redBeginSamples + (i * redSamples) / width],
                scratch[greenBeginSamples + (i * greenSamples) / width],
                scratch[blueBeginSamples + (i * blueSamples) / width]
            )
        }
        pixels.width = width
        pixels.height = 1
        return true
    }

    static func martin(_ name: String, code: Int, channelSeconds: Double, sampleRate: Int) -> RGBDecoder {
        let syncPulseSeconds = 0.004862
        let separatorSeconds = 0.000572
        let scanLineSeconds = syncPulseSeconds + separatorSeconds + 3 * (channelSeconds + separatorSeconds)
        let greenBegin = separatorSeconds
        let greenEnd = greenBegin + channelSeconds
        let blueBegin = greenEnd + separatorSeconds
        let blueEnd = blueBegin + channelSeconds
        let redBegin = blueEnd + separatorSeconds
        let redEnd = redBegin + channelSeconds
        return RGBDecoder(
            name: "Martin " + name,
            code: code,
            width: 320,
            height: 256,
            firstSyncPulseSeconds: 0,
            scanLineSeconds: scanLineSeconds,
            beginSeconds: greenBegin,
            red: (redBegin, redEnd),
            green: (greenBegin, greenEnd),
            blue: (blueBegin, blueEnd),
            endSeconds: redEnd,
            sampleRate: sampleRate
        )
    }

    static func scottie(_ name: String, code: Int, channelSeconds: Double, sampleRate: Int) -> RGBDecoder {
        let syncPulseSeconds = 0.009
        let separatorSeconds = 0.0015
        let firstSyncPulseSeconds = syncPulseSeconds + 2 * (separatorSeconds + channelSeconds)
        let scanLineSeconds = syncPulseSeconds + 3 * (channelSeconds + separatorSeconds)
        let blueEnd = -syncPulseSeconds
        let blueBegin = blueEnd - channelSeconds
        let greenEnd = blueBegin - separatorSeconds
        let greenBegin = greenEnd - channelSeconds
        let redBegin = separatorSeconds
        let redEnd = redBegin + channelSeconds
        return RGBDecoder(
            name: "Scottie " + name,
            code: code,
            width: 320,
            height: 256,
            firstSyncPulseSeconds: firstSyncPulseSeconds,
            scanLineSeconds: scanLineSeconds,
            beginSeconds: greenBegin,
            red: (redBegin, redEnd),
            green: (greenBegin, greenEnd),
            blue: (blueBegin, blueEnd),
            endSeconds: redEnd,
            sampleRate: sampleRate
        )
    }

    static func wraaseSC2180(sampleRate: Int) -> RGBDecoder {
        let syncPulseSeconds = 0.0055225
        let syncPorchSeconds = 0.0005
        let channelSeconds = 0.235
        let scanLineSeconds = syncPulseSeconds + syncPorchSeconds + 3 * channelSeconds
        let redBegin = syncPorchSeconds
        let redEnd = redBegin + channelSeconds
        let greenBegin = redEnd
        let greenEnd = greenBegin + channelSeconds
        let blueBegin = greenEnd
        let blueEnd = blueBegin + channelSeconds
        return RGBDecoder(
            name: "Wraase SC2–180",
            code: 55,
            width: 320,
            height: 256,
            firstSyncPulseSeconds: 0,
            scanLineSeconds: scanLineSeconds,
            beginSeconds: redBegin,
            red: (redBegin, redEnd),
            green: (greenBegin, greenEnd),
            blue: (blueBegin, blueEnd),
            endSeconds: blueEnd,
            sampleRate: sampleRate
        )
    }
}

/// Robot 36: luminance on every line, the two colour channels on alternate lines.
final class Robot36Color: SSTVMode {
    let name = "Robot 36 Color"
    let visCode = 8
    let width = 320
    let height = 240
    let firstSyncPulseIndex = 0
    let scanLineSamples: Int
    private var lowPassFilter = ExponentialMovingAverage()
    private let luminanceSamples: Int
    private let separatorSamples: Int
    private let chrominanceSamples: Int
    private let beginSamples: Int
    private let luminanceBeginSamples: Int
    private let separatorBeginSamples: Int
    private let chrominanceBeginSamples: Int
    private let endSamples: Int
    private var lastEven = false

    init(sampleRate: Int) {
        let syncPulseSeconds = 0.009
        let syncPorchSeconds = 0.003
        let luminanceSeconds = 0.088
        let separatorSeconds = 0.0045
        let porchSeconds = 0.0015
        let chrominanceSeconds = 0.044
        let scanLineSeconds =
            syncPulseSeconds + syncPorchSeconds + luminanceSeconds + separatorSeconds + porchSeconds
            + chrominanceSeconds
        scanLineSamples = samples(scanLineSeconds, sampleRate)
        luminanceSamples = samples(luminanceSeconds, sampleRate)
        separatorSamples = samples(separatorSeconds, sampleRate)
        chrominanceSamples = samples(chrominanceSeconds, sampleRate)
        let luminanceBeginSeconds = syncPorchSeconds
        luminanceBeginSamples = samples(luminanceBeginSeconds, sampleRate)
        beginSamples = luminanceBeginSamples
        let separatorBeginSeconds = luminanceBeginSeconds + luminanceSeconds
        separatorBeginSamples = samples(separatorBeginSeconds, sampleRate)
        let separatorEndSeconds = separatorBeginSeconds + separatorSeconds
        let chrominanceBeginSeconds = separatorEndSeconds + porchSeconds
        chrominanceBeginSamples = samples(chrominanceBeginSeconds, sampleRate)
        endSamples = samples(chrominanceBeginSeconds + chrominanceSeconds, sampleRate)
    }

    var firstPixelSampleIndex: Int { beginSamples }

    func resetState() {
        lastEven = false
    }

    func decodeScanLine(
        _ pixels: inout SSTVPixelBuffer,
        scratch: inout [Float],
        scanLine: [Float],
        scopeWidth: Int,
        syncPulseIndex: Int,
        scanLineSamples: Int,
        frequencyOffset: Float
    ) -> Bool {
        guard syncPulseIndex + beginSamples >= 0, syncPulseIndex + endSamples <= scanLine.count else { return false }
        var separator: Float = 0
        for i in 0..<separatorSamples {
            separator += scanLine[syncPulseIndex + separatorBeginSamples + i]
        }
        separator /= Float(separatorSamples)
        separator -= frequencyOffset
        // The separator tells the line with the V channel from the one with U; when it is unclear, they alternate.
        // Compared in double precision, as Java does with these literals.
        var even = separator < 0
        let value = Double(separator)
        if value < -1.1 || value > -0.9 && value < 0.9 || value > 1.1 {
            even = !lastEven
        }
        lastEven = even
        lowPassFilter.cutoff(frequency: Double(width), rate: Double(2 * luminanceSamples), order: 2)
        filter(
            &lowPassFilter,
            scratch: &scratch,
            scanLine: scanLine,
            from: syncPulseIndex + beginSamples,
            into: beginSamples,
            count: endSamples - beginSamples,
            frequencyOffset: frequencyOffset
        )
        for i in 0..<width {
            let luminance = scratch[luminanceBeginSamples + (i * luminanceSamples) / width]
            let chrominance = scratch[chrominanceBeginSamples + (i * chrominanceSamples) / width]
            if even {
                pixels.pixels[i] = ColorConverter.rgb(luminance, 0, chrominance)
            } else {
                let evenYUV = pixels.pixels[i]
                let oddYUV = ColorConverter.rgb(luminance, chrominance, 0)
                pixels.pixels[i] = ColorConverter.yuvToRGB((evenYUV & 0x00ff_00ff) | (oddYUV & 0x0000_ff00))
                pixels.pixels[i + width] = ColorConverter.yuvToRGB((oddYUV & 0x00ff_ff00) | (evenYUV & 0x0000_00ff))
            }
        }
        pixels.width = width
        pixels.height = 2
        return !even
    }
}

/// Robot 72: luminance and both colour channels on every line.
final class Robot72Color: SSTVMode {
    let name = "Robot 72 Color"
    let visCode = 12
    let width = 320
    let height = 240
    let firstSyncPulseIndex = 0
    let scanLineSamples: Int
    private var lowPassFilter = ExponentialMovingAverage()
    private let luminanceSamples: Int
    private let chrominanceSamples: Int
    private let beginSamples: Int
    private let vBeginSamples: Int
    private let uBeginSamples: Int
    private let endSamples: Int

    init(sampleRate: Int) {
        let syncPulseSeconds = 0.009
        let syncPorchSeconds = 0.003
        let luminanceSeconds = 0.138
        let separatorSeconds = 0.0045
        let porchSeconds = 0.0015
        let chrominanceSeconds = 0.069
        let scanLineSeconds =
            syncPulseSeconds + syncPorchSeconds + luminanceSeconds
            + 2 * (separatorSeconds + porchSeconds + chrominanceSeconds)
        scanLineSamples = samples(scanLineSeconds, sampleRate)
        luminanceSamples = samples(luminanceSeconds, sampleRate)
        chrominanceSamples = samples(chrominanceSeconds, sampleRate)
        let yBeginSeconds = syncPorchSeconds
        beginSamples = samples(yBeginSeconds, sampleRate)
        let yEndSeconds = yBeginSeconds + luminanceSeconds
        let vBeginSeconds = yEndSeconds + separatorSeconds + porchSeconds
        vBeginSamples = samples(vBeginSeconds, sampleRate)
        let vEndSeconds = vBeginSeconds + chrominanceSeconds
        let uBeginSeconds = vEndSeconds + separatorSeconds + porchSeconds
        uBeginSamples = samples(uBeginSeconds, sampleRate)
        endSamples = samples(uBeginSeconds + chrominanceSeconds, sampleRate)
    }

    var firstPixelSampleIndex: Int { beginSamples }

    func decodeScanLine(
        _ pixels: inout SSTVPixelBuffer,
        scratch: inout [Float],
        scanLine: [Float],
        scopeWidth: Int,
        syncPulseIndex: Int,
        scanLineSamples: Int,
        frequencyOffset: Float
    ) -> Bool {
        guard syncPulseIndex + beginSamples >= 0, syncPulseIndex + endSamples <= scanLine.count else { return false }
        lowPassFilter.cutoff(frequency: Double(width), rate: Double(2 * luminanceSamples), order: 2)
        filter(
            &lowPassFilter,
            scratch: &scratch,
            scanLine: scanLine,
            from: syncPulseIndex + beginSamples,
            into: beginSamples,
            count: endSamples - beginSamples,
            frequencyOffset: frequencyOffset
        )
        for i in 0..<width {
            pixels.pixels[i] = ColorConverter.yuvToRGB(
                scratch[beginSamples + (i * luminanceSamples) / width],
                scratch[uBeginSamples + (i * chrominanceSamples) / width],
                scratch[vBeginSamples + (i * chrominanceSamples) / width]
            )
        }
        pixels.width = width
        pixels.height = 1
        return true
    }
}

/// PD modes: two lines of luminance share one line of each colour channel.
final class PaulDon: SSTVMode {
    let name: String
    let visCode: Int
    let width: Int
    let height: Int
    let firstSyncPulseIndex = 0
    let scanLineSamples: Int
    private var lowPassFilter = ExponentialMovingAverage()
    private let channelSamples: Int
    private let beginSamples: Int
    private let vAverageBeginSamples: Int
    private let uAverageBeginSamples: Int
    private let yOddBeginSamples: Int
    private let endSamples: Int

    init(_ name: String, code: Int, width: Int, height: Int, channelSeconds: Double, sampleRate: Int) {
        self.name = "PD " + name
        visCode = code
        self.width = width
        self.height = height
        let syncPulseSeconds = 0.02
        let syncPorchSeconds = 0.00208
        scanLineSamples = samples(syncPulseSeconds + syncPorchSeconds + 4 * channelSeconds, sampleRate)
        channelSamples = samples(channelSeconds, sampleRate)
        let yEvenBeginSeconds = syncPorchSeconds
        beginSamples = samples(yEvenBeginSeconds, sampleRate)
        let vAverageBeginSeconds = yEvenBeginSeconds + channelSeconds
        vAverageBeginSamples = samples(vAverageBeginSeconds, sampleRate)
        let uAverageBeginSeconds = vAverageBeginSeconds + channelSeconds
        uAverageBeginSamples = samples(uAverageBeginSeconds, sampleRate)
        let yOddBeginSeconds = uAverageBeginSeconds + channelSeconds
        yOddBeginSamples = samples(yOddBeginSeconds, sampleRate)
        endSamples = samples(yOddBeginSeconds + channelSeconds, sampleRate)
    }

    var firstPixelSampleIndex: Int { beginSamples }

    func decodeScanLine(
        _ pixels: inout SSTVPixelBuffer,
        scratch: inout [Float],
        scanLine: [Float],
        scopeWidth: Int,
        syncPulseIndex: Int,
        scanLineSamples: Int,
        frequencyOffset: Float
    ) -> Bool {
        guard syncPulseIndex + beginSamples >= 0, syncPulseIndex + endSamples <= scanLine.count else { return false }
        lowPassFilter.cutoff(frequency: Double(width), rate: Double(2 * channelSamples), order: 2)
        filter(
            &lowPassFilter,
            scratch: &scratch,
            scanLine: scanLine,
            from: syncPulseIndex + beginSamples,
            into: beginSamples,
            count: endSamples - beginSamples,
            frequencyOffset: frequencyOffset
        )
        for i in 0..<width {
            let position = (i * channelSamples) / width
            let u = scratch[position + uAverageBeginSamples]
            let v = scratch[position + vAverageBeginSamples]
            pixels.pixels[i] = ColorConverter.yuvToRGB(scratch[position + beginSamples], u, v)
            pixels.pixels[i + width] = ColorConverter.yuvToRGB(scratch[position + yOddBeginSamples], u, v)
        }
        pixels.width = width
        pixels.height = 2
        return true
    }
}

/// Scan lines of no known mode, in grey: shown in the scope, never as an image.
final class RawDecoder: SSTVMode {
    let name: String
    let visCode = -1
    let width = -1
    let height = -1
    let firstPixelSampleIndex = 0
    let firstSyncPulseIndex = -1
    let scanLineSamples = -1
    private var lowPassFilter = ExponentialMovingAverage()
    private let smallPictureMaxSamples: Int
    private let mediumPictureMaxSamples: Int

    init(name: String, sampleRate: Int) {
        self.name = name
        smallPictureMaxSamples = samples(0.125, sampleRate)
        mediumPictureMaxSamples = samples(0.175, sampleRate)
    }

    func decodeScanLine(
        _ pixels: inout SSTVPixelBuffer,
        scratch: inout [Float],
        scanLine: [Float],
        scopeWidth: Int,
        syncPulseIndex: Int,
        scanLineSamples: Int,
        frequencyOffset: Float
    ) -> Bool {
        guard syncPulseIndex >= 0, syncPulseIndex + scanLineSamples <= scanLine.count else { return false }
        var horizontalPixels = scopeWidth
        if scanLineSamples < smallPictureMaxSamples { horizontalPixels /= 2 }
        if scanLineSamples < mediumPictureMaxSamples { horizontalPixels /= 2 }
        lowPassFilter.cutoff(frequency: Double(horizontalPixels), rate: Double(2 * scanLineSamples), order: 2)
        filter(
            &lowPassFilter,
            scratch: &scratch,
            scanLine: scanLine,
            from: syncPulseIndex,
            into: 0,
            count: scanLineSamples,
            frequencyOffset: frequencyOffset
        )
        for i in 0..<horizontalPixels {
            pixels.pixels[i] = ColorConverter.gray(scratch[(i * scanLineSamples) / horizontalPixels])
        }
        pixels.width = horizontalPixels
        pixels.height = 1
        return true
    }
}
