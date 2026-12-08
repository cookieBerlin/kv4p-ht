// Ported from Robot36 by Ahmet Inan (0BSD, ADR-0063): the frequency of the received audio and its sync
// pulses. Mono only; the Java original also takes stereo channels.

import Foundation

struct Demodulator {
    /// The raw value is the index of the group of modes with that width in the decoder.
    enum SyncPulseWidth: Int {
        case fiveMilliseconds, nineMilliseconds, twentyMilliseconds
    }

    static let syncPulseFrequency = 1200.0
    static let blackFrequency = 1500.0
    static let whiteFrequency = 2300.0

    private var syncPulseFilter: SimpleMovingAverage
    private var baseBandLowPass: ComplexConvolution
    private var frequencyModulation: FrequencyModulation
    private var syncPulseTrigger: SchmittTrigger
    private var baseBandOscillator: Phasor
    private var syncPulseValueDelay: Delay
    private let scanLineBandwidth: Double
    private let centerFrequency: Double
    private let syncPulseFrequencyValue: Float
    private let syncPulseFrequencyTolerance: Float
    private let syncPulse5msMinSamples: Int
    private let syncPulse5msMaxSamples: Int
    private let syncPulse9msMaxSamples: Int
    private let syncPulse20msMaxSamples: Int
    private let syncPulseFilterDelay: Int
    private var syncPulseCounter = 0

    /// Of the last sync pulse found by `process`.
    private(set) var syncPulseWidth = SyncPulseWidth.fiveMilliseconds
    private(set) var syncPulseOffset = 0
    private(set) var frequencyOffset: Float = 0

    init(sampleRate: Int) {
        let rate = Double(sampleRate)
        scanLineBandwidth = Self.whiteFrequency - Self.blackFrequency
        frequencyModulation = FrequencyModulation(bandwidth: scanLineBandwidth, sampleRate: rate)
        let syncPulse5msSeconds = 0.005
        let syncPulse9msSeconds = 0.009
        let syncPulse20msSeconds = 0.020
        syncPulse5msMinSamples = javaRound(syncPulse5msSeconds / 2 * rate)
        syncPulse5msMaxSamples = javaRound((syncPulse5msSeconds + syncPulse9msSeconds) / 2 * rate)
        syncPulse9msMaxSamples = javaRound((syncPulse9msSeconds + syncPulse20msSeconds) / 2 * rate)
        syncPulse20msMaxSamples = javaRound((syncPulse20msSeconds + syncPulse5msSeconds) * rate)
        let syncPulseFilterSamples = javaRound(syncPulse5msSeconds / 2 * rate) | 1
        syncPulseFilterDelay = (syncPulseFilterSamples - 1) / 2
        syncPulseFilter = SimpleMovingAverage(length: syncPulseFilterSamples)
        syncPulseValueDelay = Delay(length: syncPulseFilterSamples)
        let lowestFrequency = 1000.0
        let highestFrequency = 2800.0
        let cutoffFrequency = (highestFrequency - lowestFrequency) / 2
        let baseBandLowPassSamples = javaRound(0.002 * rate) | 1
        baseBandLowPass = ComplexConvolution(length: baseBandLowPassSamples)
        for i in 0..<baseBandLowPassSamples {
            baseBandLowPass.taps[i] = Float(
                Kaiser.window(2.0, i, baseBandLowPassSamples)
                    * Filter.lowPass(cutoff: cutoffFrequency, rate: rate, i, baseBandLowPassSamples)
            )
        }
        centerFrequency = (lowestFrequency + highestFrequency) / 2
        baseBandOscillator = Phasor(frequency: -centerFrequency, rate: rate)
        let center = centerFrequency
        let bandwidth = scanLineBandwidth
        func normalize(_ frequency: Double) -> Double { (frequency - center) * 2 / bandwidth }
        syncPulseFrequencyValue = Float(normalize(Self.syncPulseFrequency))
        syncPulseFrequencyTolerance = Float(100 / scanLineBandwidth)
        let syncPorchFrequency = 1500.0
        let syncHighFrequency = (Self.syncPulseFrequency + syncPorchFrequency) / 2
        let syncLowFrequency = (Self.syncPulseFrequency + syncHighFrequency) / 2
        syncPulseTrigger = SchmittTrigger(
            low: Float(normalize(syncLowFrequency)),
            high: Float(normalize(syncHighFrequency))
        )
    }

    /// Replaces each sample of `buffer` by its frequency, normalized so that black is -1 and white is 1; true if
    /// it found a sync pulse, whose width, position in `buffer` and frequency offset are then set.
    mutating func process(_ buffer: inout [Float]) -> Bool {
        var syncPulseDetected = false
        for i in buffer.indices {
            let baseBand = baseBandLowPass.push(Complex(buffer[i]).times(baseBandOscillator.rotate()))
            let frequencyValue = frequencyModulation.demodulate(baseBand)
            let syncPulseValue = syncPulseFilter.average(frequencyValue)
            let syncPulseDelayedValue = syncPulseValueDelay.push(syncPulseValue)
            buffer[i] = frequencyValue
            if !syncPulseTrigger.latch(syncPulseValue) {
                syncPulseCounter += 1
            } else if syncPulseCounter < syncPulse5msMinSamples || syncPulseCounter > syncPulse20msMaxSamples
                || abs(syncPulseDelayedValue - syncPulseFrequencyValue) > syncPulseFrequencyTolerance
            {
                syncPulseCounter = 0
            } else {
                if syncPulseCounter < syncPulse5msMaxSamples {
                    syncPulseWidth = .fiveMilliseconds
                } else if syncPulseCounter < syncPulse9msMaxSamples {
                    syncPulseWidth = .nineMilliseconds
                } else {
                    syncPulseWidth = .twentyMilliseconds
                }
                syncPulseOffset = i - syncPulseFilterDelay
                frequencyOffset = syncPulseDelayedValue - syncPulseFrequencyValue
                syncPulseDetected = true
                syncPulseCounter = 0
            }
        }
        return syncPulseDetected
    }
}
