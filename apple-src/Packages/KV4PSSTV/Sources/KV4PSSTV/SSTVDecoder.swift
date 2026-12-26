// The SSTV decoder, ported from Robot36 by Ahmet Inan (0BSD, ADR-0063): it finds the mode by the VIS code
// or by the distance of the sync pulses, corrects the slant and the frequency offset, and decodes the lines
// into the image and the scope. Left out of the Java original: HF fax, locking a mode by hand, stereo input
// and flushing a finite input, which live reception does not need.

import Foundation

/// Decodes SSTV from received audio. Not thread-safe: feed it from one place.
public final class SSTVDecoder {
    /// The image under way since the last VIS code: `line` rows are done, -1 before the first VIS code.
    public private(set) var image = SSTVPixelBuffer(width: 800, height: 616)
    /// Every decoded line, also without a VIS code, as a ring of `scope.height / 2` rows stored twice, so that
    /// any `scope.height / 2` rows in a row can be shown without wrapping. `line` is the next row to write.
    public private(set) var scope = SSTVPixelBuffer(width: 640, height: 2 * 1280)

    private var pixelBuffer = SSTVPixelBuffer(width: 800, height: 2)
    private var demodulator: Demodulator
    private var pulseFilter: SimpleMovingAverage
    private let pulseFilterDelay: Int
    private var scanLineBuffer: [Float]
    private var scratchBuffer: [Float]
    /// The modes by the width of their sync pulses, 5, 9 and 20 ms, with the last pulses of that width.
    private var groups: [SyncPulseGroup]
    private var visCodeBitFrequencies = [Float](repeating: 0, count: 10)
    private let scanLineMinSamples: Int
    private let syncPulseToleranceSamples: Int
    private let scanLineToleranceSamples: Int
    private let leaderToneSamples: Int
    private let leaderToneToleranceSamples: Int
    private let transitionSamples: Int
    private let visCodeBitSamples: Int
    private let visCodeSamples: Int
    private let rawMode: SSTVMode

    private(set) var mode: SSTVMode
    private var currentSample = 0
    private var leaderBreakIndex = 0
    private var lastSyncPulseIndex = 0
    private var currentScanLineSamples: Int
    private var lastFrequencyOffset: Float = 0

    /// The name of the mode last found, such as "Martin 1", or "Raw" for lines of no known mode.
    public var modeName: String { mode.name }

    public init(sampleRate: Int) {
        func samples(_ seconds: Double) -> Int { javaRound(seconds * Double(sampleRate)) }
        image.line = -1
        demodulator = Demodulator(sampleRate: sampleRate)
        let pulseFilterSamples = samples(0.0025) | 1
        pulseFilterDelay = (pulseFilterSamples - 1) / 2
        pulseFilter = SimpleMovingAverage(length: pulseFilterSamples)
        scanLineBuffer = Array(repeating: 0, count: samples(7))
        scratchBuffer = Array(repeating: 0, count: samples(1.1))
        let leaderToneSeconds = 0.3
        leaderToneSamples = samples(leaderToneSeconds)
        leaderToneToleranceSamples = samples(leaderToneSeconds * 0.2)
        transitionSamples = samples(0.0005)
        visCodeBitSamples = samples(0.03)
        visCodeSamples = samples(0.3)
        scanLineMinSamples = samples(0.05)
        syncPulseToleranceSamples = samples(0.03)
        scanLineToleranceSamples = samples(0.001)
        rawMode = RawDecoder(name: "Raw", sampleRate: sampleRate)
        let robot36 = Robot36Color(sampleRate: sampleRate)
        mode = robot36
        currentScanLineSamples = robot36.scanLineSamples
        let syncPulse5msModes: [SSTVMode] = [
            RGBDecoder.wraaseSC2180(sampleRate: sampleRate),
            RGBDecoder.martin("1", code: 44, channelSeconds: 0.146432, sampleRate: sampleRate),
            RGBDecoder.martin("2", code: 40, channelSeconds: 0.073216, sampleRate: sampleRate),
        ]
        let syncPulse9msModes: [SSTVMode] = [
            robot36,
            Robot72Color(sampleRate: sampleRate),
            RGBDecoder.scottie("1", code: 60, channelSeconds: 0.138240, sampleRate: sampleRate),
            RGBDecoder.scottie("2", code: 56, channelSeconds: 0.088064, sampleRate: sampleRate),
            RGBDecoder.scottie("DX", code: 76, channelSeconds: 0.3456, sampleRate: sampleRate),
        ]
        let syncPulse20msModes: [SSTVMode] = [
            PaulDon("50", code: 93, width: 320, height: 256, channelSeconds: 0.09152, sampleRate: sampleRate),
            PaulDon("90", code: 99, width: 320, height: 256, channelSeconds: 0.17024, sampleRate: sampleRate),
            PaulDon("120", code: 95, width: 640, height: 496, channelSeconds: 0.1216, sampleRate: sampleRate),
            PaulDon("160", code: 98, width: 512, height: 400, channelSeconds: 0.195584, sampleRate: sampleRate),
            PaulDon("180", code: 96, width: 640, height: 496, channelSeconds: 0.18304, sampleRate: sampleRate),
            PaulDon("240", code: 97, width: 640, height: 496, channelSeconds: 0.24448, sampleRate: sampleRate),
            PaulDon("290", code: 94, width: 800, height: 616, channelSeconds: 0.2288, sampleRate: sampleRate),
        ]
        groups = [syncPulse5msModes, syncPulse9msModes, syncPulse20msModes].map(SyncPulseGroup.init)
    }

    /// Decodes the next samples of the received audio, between -1 and 1; true if new lines were decoded.
    public func process(_ samples: [Float]) -> Bool {
        var buffer = samples
        var newLinesPresent = false
        let syncPulseDetected = demodulator.process(&buffer)
        var syncPulseIndex = currentSample + demodulator.syncPulseOffset
        for value in buffer {
            scanLineBuffer[currentSample] = value
            currentSample += 1
            if currentSample >= scanLineBuffer.count {
                shiftSamples(currentScanLineSamples)
                syncPulseIndex -= currentScanLineSamples
            }
        }
        if syncPulseDetected {
            // A pulse of 9 or 20 ms may be the break after the leader tone of a header.
            if demodulator.syncPulseWidth != .fiveMilliseconds {
                leaderBreakIndex = syncPulseIndex
            }
            newLinesPresent = processSyncPulse(group: demodulator.syncPulseWidth.rawValue, syncPulseIndex)
        } else if handleHeader() {
            newLinesPresent = true
        } else if currentSample > lastSyncPulseIndex + (currentScanLineSamples * 5) / 4 {
            copyLines(decodeScanLine(mode, lastSyncPulseIndex, currentScanLineSamples, lastFrequencyOffset))
            lastSyncPulseIndex += currentScanLineSamples
            newLinesPresent = true
        }
        return newLinesPresent
    }

    private func decodeScanLine(_ mode: SSTVMode, _ syncPulseIndex: Int, _ samples: Int, _ offset: Float) -> Bool {
        mode.decodeScanLine(
            &pixelBuffer,
            scratch: &scratchBuffer,
            scanLine: scanLineBuffer,
            scopeWidth: scope.width,
            syncPulseIndex: syncPulseIndex,
            scanLineSamples: samples,
            frequencyOffset: offset
        )
    }

    private func detectMode(_ modes: [SSTVMode], _ line: Int) -> SSTVMode {
        var bestMode = rawMode
        var bestDistance = Int.max
        for mode in modes {
            let distance = abs(line - mode.scanLineSamples)
            if distance <= scanLineToleranceSamples && distance < bestDistance {
                bestDistance = distance
                bestMode = mode
            }
        }
        return bestMode
    }

    private func copyUnscaled() {
        let width = min(scope.width, pixelBuffer.width)
        for row in 0..<pixelBuffer.height {
            let line = scope.width * scope.line
            let source = row * pixelBuffer.width
            scope.pixels.replaceSubrange(line..<line + width, with: pixelBuffer.pixels[source..<source + width])
            scope.pixels.replaceSubrange(
                line + width..<line + scope.width,
                with: repeatElement(0, count: scope.width - width)
            )
            duplicateScopeLine(line)
        }
    }

    private func copyScaled(_ scale: Int) {
        for row in 0..<pixelBuffer.height {
            let line = scope.width * scope.line
            for column in 0..<pixelBuffer.width {
                for i in 0..<scale {
                    scope.pixels[line + column * scale + i] = pixelBuffer.pixels[pixelBuffer.width * row + column]
                }
            }
            let end = line + pixelBuffer.width * scale
            scope.pixels.replaceSubrange(
                end..<line + scope.width,
                with: repeatElement(0, count: line + scope.width - end)
            )
            duplicateScopeLine(line)
            for _ in 1..<scale {
                let next = scope.width * scope.line
                copyScopeRow(from: line, to: next)
                duplicateScopeLine(next)
            }
        }
    }

    /// Copies the scope row at `start` into the second half and moves on to the next row.
    private func duplicateScopeLine(_ start: Int) {
        copyScopeRow(from: start, to: scope.width * (scope.line + scope.height / 2))
        scope.line = (scope.line + 1) % (scope.height / 2)
    }

    /// Through a row of its own: a slice of the scope would keep its storage shared and copy all of it.
    private func copyScopeRow(from source: Int, to target: Int) {
        let row = Array(scope.pixels[source..<source + scope.width])
        scope.pixels.replaceSubrange(target..<target + scope.width, with: row)
    }

    private func copyLines(_ okay: Bool) {
        guard okay else { return }
        var finish = false
        if image.line >= 0 && image.line < image.height && image.width == pixelBuffer.width {
            let width = image.width
            var row = 0
            while row < pixelBuffer.height && image.line < image.height {
                let target = image.line * width
                image.pixels.replaceSubrange(
                    target..<target + width,
                    with: pixelBuffer.pixels[row * width..<(row + 1) * width]
                )
                row += 1
                image.line += 1
            }
            finish = image.line == image.height
        }
        let scale = scope.width / pixelBuffer.width
        if scale <= 1 {
            copyUnscaled()
        } else {
            copyScaled(scale)
        }
        if finish {
            drawLines(0xff00_0000, 10)
        }
    }

    /// Marks an event in the scope with `count` rows of one colour.
    private func drawLines(_ color: UInt32, _ count: Int) {
        for _ in 0..<count {
            let line = scope.line * scope.width
            scope.pixels.replaceSubrange(line..<line + scope.width, with: repeatElement(color, count: scope.width))
            let copy = (scope.line + scope.height / 2) * scope.width
            scope.pixels.replaceSubrange(copy..<copy + scope.width, with: repeatElement(color, count: scope.width))
            scope.line = (scope.line + 1) % (scope.height / 2)
        }
    }

    private func shiftSamples(_ shift: Int) {
        guard shift > 0, shift <= currentSample else { return }
        currentSample -= shift
        leaderBreakIndex -= shift
        lastSyncPulseIndex -= shift
        for group in groups.indices {
            for i in groups[group].syncPulses.indices { groups[group].syncPulses[i] -= shift }
        }
        let kept = Array(scanLineBuffer[shift..<shift + currentSample])
        scanLineBuffer.replaceSubrange(0..<currentSample, with: kept)
    }

    /// The leader tone, the VIS code and the first sync pulse: an image starts in the mode the code names.
    private func handleHeader() -> Bool {
        if leaderBreakIndex < visCodeBitSamples + leaderToneToleranceSamples
            || currentSample
                < leaderBreakIndex + leaderToneSamples + leaderToneToleranceSamples + visCodeSamples + visCodeBitSamples
        {
            return false
        }
        let breakPulseIndex = leaderBreakIndex
        leaderBreakIndex = 0
        var preBreakFrequency: Float = 0
        for i in 0..<leaderToneToleranceSamples {
            preBreakFrequency += scanLineBuffer[breakPulseIndex - visCodeBitSamples - leaderToneToleranceSamples + i]
        }
        let leaderToneFrequency: Float = 1900
        let centerFrequency: Float = 1900
        let toleranceFrequency: Float = 50
        let halfBandWidth: Float = 400
        preBreakFrequency = preBreakFrequency * halfBandWidth / Float(leaderToneToleranceSamples) + centerFrequency
        if abs(preBreakFrequency - leaderToneFrequency) > toleranceFrequency { return false }
        var leaderFrequency: Float = 0
        for i in transitionSamples..<leaderToneSamples - leaderToneToleranceSamples {
            leaderFrequency += scanLineBuffer[breakPulseIndex + i]
        }
        let leaderFrequencyOffset =
            leaderFrequency / Float(leaderToneSamples - transitionSamples - leaderToneToleranceSamples)
        leaderFrequency = leaderFrequencyOffset * halfBandWidth + centerFrequency
        if abs(leaderFrequency - leaderToneFrequency) > toleranceFrequency { return false }
        let stopBitFrequency: Float = 1200
        let pulseThresholdFrequency = (stopBitFrequency + leaderToneFrequency) / 2
        let pulseThresholdValue = (pulseThresholdFrequency - centerFrequency) / halfBandWidth
        var visBeginIndex = breakPulseIndex + leaderToneSamples - leaderToneToleranceSamples
        var visEndIndex = breakPulseIndex + leaderToneSamples + leaderToneToleranceSamples + visCodeBitSamples
        for _ in 0..<pulseFilter.length {
            _ = pulseFilter.average(scanLineBuffer[visBeginIndex] - leaderFrequencyOffset)
            visBeginIndex += 1
        }
        while true {
            visBeginIndex += 1
            if visBeginIndex >= visEndIndex { return false }
            if pulseFilter.average(scanLineBuffer[visBeginIndex] - leaderFrequencyOffset) < pulseThresholdValue {
                break
            }
        }
        visBeginIndex -= pulseFilterDelay
        visEndIndex = visBeginIndex + visCodeSamples
        for j in 0..<10 {
            visCodeBitFrequencies[j] = 0
            for i in transitionSamples..<visCodeBitSamples - transitionSamples {
                visCodeBitFrequencies[j] +=
                    scanLineBuffer[visBeginIndex + visCodeBitSamples * j + i] - leaderFrequencyOffset
            }
        }
        for i in 0..<10 {
            visCodeBitFrequencies[i] =
                visCodeBitFrequencies[i] * halfBandWidth / Float(visCodeBitSamples - 2 * transitionSamples)
                + centerFrequency
        }
        if abs(visCodeBitFrequencies[0] - stopBitFrequency) > toleranceFrequency
            || abs(visCodeBitFrequencies[9] - stopBitFrequency) > toleranceFrequency
        {
            return false
        }
        let oneBitFrequency: Float = 1100
        let zeroBitFrequency: Float = 1300
        for i in 1..<9
        where abs(visCodeBitFrequencies[i] - oneBitFrequency) > toleranceFrequency
            && abs(visCodeBitFrequencies[i] - zeroBitFrequency) > toleranceFrequency
        {
            return false
        }
        var visCode = 0
        for i in 0..<8 where visCodeBitFrequencies[i + 1] < stopBitFrequency {
            visCode |= 1 << i
        }
        // Even parity over the seven bits of the code and the parity bit.
        guard visCode.nonzeroBitCount.isMultiple(of: 2) else { return false }
        visCode &= 127
        let syncPorchFrequency: Float = 1500
        let syncPulseFrequency: Float = 1200
        let syncThresholdFrequency = (syncPulseFrequency + syncPorchFrequency) / 2
        let syncThresholdValue = (syncThresholdFrequency - centerFrequency) / halfBandWidth
        var syncPulseIndex = visEndIndex - visCodeBitSamples
        let syncPulseMaxIndex = visEndIndex + visCodeBitSamples
        for _ in 0..<pulseFilter.length {
            _ = pulseFilter.average(scanLineBuffer[syncPulseIndex] - leaderFrequencyOffset)
            syncPulseIndex += 1
        }
        while true {
            syncPulseIndex += 1
            if syncPulseIndex >= syncPulseMaxIndex { return false }
            if pulseFilter.average(scanLineBuffer[syncPulseIndex] - leaderFrequencyOffset) > syncThresholdValue {
                break
            }
        }
        syncPulseIndex -= pulseFilterDelay
        guard
            let group = groups.firstIndex(where: { group in group.modes.contains { $0.visCode == visCode } }),
            let mode = groups[group].modes.first(where: { $0.visCode == visCode })
        else {
            drawLines(0xffff_0000, 8)
            return false
        }
        restart(mode, group: group, syncPulseIndex, leaderFrequencyOffset)
        shiftSamples(lastSyncPulseIndex + mode.firstPixelSampleIndex)
        drawLines(0xff00_ff00, 8)
        drawLines(0xff00_0000, 10)
        return true
    }

    /// Starts an image in `mode`, with the sync pulses before it assumed in their places.
    private func restart(_ mode: SSTVMode, group: Int, _ syncPulseIndex: Int, _ frequencyOffset: Float) {
        mode.resetState()
        image.width = mode.width
        image.height = mode.height
        image.line = 0
        self.mode = mode
        lastSyncPulseIndex = syncPulseIndex + mode.firstSyncPulseIndex
        currentScanLineSamples = mode.scanLineSamples
        lastFrequencyOffset = frequencyOffset
        let count = groups[group].syncPulses.count
        var oldestSyncPulseIndex = lastSyncPulseIndex - (count - 1) * currentScanLineSamples
        if mode.firstSyncPulseIndex > 0 {
            oldestSyncPulseIndex -= currentScanLineSamples
        }
        groups[group].syncPulses = (0..<count).map { oldestSyncPulseIndex + $0 * currentScanLineSamples }
        groups[group].scanLines = Array(repeating: currentScanLineSamples, count: groups[group].scanLines.count)
    }

    /// A sync pulse: the lines since the last one are decoded, and without an image under way the mode is
    /// found by the mean distance of the last pulses.
    private func processSyncPulse(group: Int, _ latestSyncIndex: Int) -> Bool {
        groups[group].push(syncPulse: latestSyncIndex, frequencyOffset: demodulator.frequencyOffset)
        let modes = groups[group].modes
        let syncIndexes = groups[group].syncPulses
        let lineLengths = groups[group].scanLines
        let frequencyOffsets = groups[group].frequencyOffsets
        if lineLengths[0] == 0 { return false }
        let mean = Double(lineLengths.reduce(0, +)) / Double(lineLengths.count)
        let scanLineSamples = javaRound(mean)
        if scanLineSamples < scanLineMinSamples || scanLineSamples > scratchBuffer.count { return false }
        var variance = 0.0
        for length in lineLengths {
            variance += (Double(length) - mean) * (Double(length) - mean)
        }
        if (variance / Double(lineLengths.count)).squareRoot() > Double(scanLineToleranceSamples) { return false }
        var pictureChanged = false
        if image.line >= 0 && image.line < image.height {
            if mode !== rawMode && abs(scanLineSamples - mode.scanLineSamples) > scanLineToleranceSamples {
                return false
            }
        } else {
            let previousMode = mode
            mode = detectMode(modes, scanLineSamples)
            pictureChanged =
                mode !== previousMode
                || abs(currentScanLineSamples - scanLineSamples) > scanLineToleranceSamples
                || abs(lastSyncPulseIndex + scanLineSamples - syncIndexes[syncIndexes.count - 1])
                    > syncPulseToleranceSamples
        }
        if pictureChanged {
            drawLines(0xff00_0000, 10)
            drawLines(0xff00_ffff, 8)
            drawLines(0xff00_0000, 10)
        }
        var offsetSum = 0.0
        for offset in frequencyOffsets {
            offsetSum += Double(offset)
        }
        let frequencyOffset = Float(offsetSum / Double(frequencyOffsets.count))
        if syncIndexes[0] >= scanLineSamples && pictureChanged {
            let endPulse = syncIndexes[0]
            let firstPulse = endPulse - (endPulse / scanLineSamples) * scanLineSamples
            for pulseIndex in stride(from: firstPulse, to: endPulse, by: scanLineSamples) {
                copyLines(decodeScanLine(mode, pulseIndex, scanLineSamples, frequencyOffset))
            }
        }
        for i in (pictureChanged ? 0 : lineLengths.count - 1)..<lineLengths.count {
            copyLines(decodeScanLine(mode, syncIndexes[i], lineLengths[i], frequencyOffset))
        }
        lastSyncPulseIndex = syncIndexes[syncIndexes.count - 1]
        currentScanLineSamples = scanLineSamples
        lastFrequencyOffset = frequencyOffset
        shiftSamples(lastSyncPulseIndex + mode.firstPixelSampleIndex)
        return true
    }
}

/// The modes whose sync pulses have one width, and the last pulses of that width.
private struct SyncPulseGroup {
    let modes: [SSTVMode]
    /// Where the last five pulses were found, oldest first.
    var syncPulses = [Int](repeating: 0, count: 5)
    /// The distances between them.
    var scanLines = [Int](repeating: 0, count: 4)
    var frequencyOffsets = [Float](repeating: 0, count: 5)

    init(modes: [SSTVMode]) {
        self.modes = modes
    }

    mutating func push(syncPulse: Int, frequencyOffset: Float) {
        syncPulses = Array(syncPulses.dropFirst()) + [syncPulse]
        scanLines = Array(scanLines.dropFirst()) + [syncPulses[4] - syncPulses[3]]
        frequencyOffsets = Array(frequencyOffsets.dropFirst()) + [frequencyOffset]
    }
}
