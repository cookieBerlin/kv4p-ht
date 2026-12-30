// The signal processing of the SSTV decoder, ported from Robot36 by Ahmet Inan (0BSD, ADR-0063). The
// arithmetic follows the Java original step by step, in the same precision, so that the decoded images
// match its golden vectors.

import Foundation

/// Java's `Math.round`: the nearest integer, halves rounded up (-2.5 becomes -2); NaN becomes 0.
func javaRound(_ value: Double) -> Int {
    guard !value.isNaN else { return 0 }
    let floor = value.rounded(.down)
    let rounded = value - floor >= 0.5 ? floor + 1 : floor
    return Int(max(Double(Int.min), min(Double(Int.max), rounded)))
}

/// Java's `Math.round` of a float, which returns an `int`.
func javaRound(_ value: Float) -> Int {
    guard !value.isNaN else { return 0 }
    let floor = value.rounded(.down)
    let rounded = value - floor >= 0.5 ? floor + 1 : floor
    return Int(max(Float(Int32.min), min(Float(Int32.max), rounded)))
}

struct Complex {
    var real: Float
    var imag: Float

    init(_ real: Float = 0, _ imag: Float = 0) {
        self.real = real
        self.imag = imag
    }

    var norm: Float { real * real + imag * imag }
    var abs: Float { Float(Foundation.sqrt(Double(norm))) }
    var arg: Float { Float(atan2(Double(imag), Double(real))) }

    func times(_ other: Complex) -> Complex {
        Complex(real * other.real - imag * other.imag, real * other.imag + imag * other.real)
    }

    func divided(by value: Float) -> Complex {
        Complex(real / value, imag / value)
    }
}

/// A FIR filter of complex samples.
struct ComplexConvolution {
    var taps: [Float]
    private var real: [Float]
    private var imag: [Float]
    private var position = 0

    init(length: Int) {
        taps = Array(repeating: 0, count: length)
        real = Array(repeating: 0, count: length)
        imag = Array(repeating: 0, count: length)
    }

    var length: Int { taps.count }

    mutating func push(_ input: Complex) -> Complex {
        real[position] = input.real
        imag[position] = input.imag
        position = position + 1 >= length ? 0 : position + 1
        var sum = Complex()
        for tap in taps {
            sum.real += tap * real[position]
            sum.imag += tap * imag[position]
            position = position + 1 >= length ? 0 : position + 1
        }
        return sum
    }
}

/// An oscillator: a unit vector turned by a fixed angle per sample.
struct Phasor {
    private var value = Complex(1, 0)
    private let delta: Complex

    init(frequency: Double, rate: Double) {
        let omega = 2 * Double.pi * frequency / rate
        delta = Complex(Float(cos(omega)), Float(sin(omega)))
    }

    mutating func rotate() -> Complex {
        value = value.times(delta)
        value = value.divided(by: value.abs)
        return value
    }
}

enum Kaiser {
    /// The zero-th order modified Bessel function of the first kind, summed from the smallest term up.
    static func i0(_ x: Double) -> Double {
        var summands = [Double](repeating: 0, count: 35)
        summands[0] = 1
        var value = 1.0
        for n in 1..<summands.count {
            value *= x / Double(2 * n)
            summands[n] = value * value
        }
        summands.sort()
        var sum = 0.0
        for summand in summands.reversed() {
            sum += summand
        }
        return sum
    }

    static func window(_ a: Double, _ n: Int, _ count: Int) -> Double {
        let x = (2.0 * Double(n)) / Double(count - 1) - 1
        return i0(Double.pi * a * (1 - x * x).squareRoot()) / i0(Double.pi * a)
    }
}

enum Filter {
    static func sinc(_ x: Double) -> Double {
        if x == 0 { return 1 }
        let angle = x * Double.pi
        return sin(angle) / angle
    }

    static func lowPass(cutoff: Double, rate: Double, _ n: Int, _ count: Int) -> Double {
        let f = 2 * cutoff / rate
        let x = Double(n) - Double(count - 1) / 2.0
        return f * sinc(f * x)
    }
}

struct Delay {
    private var buffer: [Float]
    private var position = 0

    init(length: Int) {
        buffer = Array(repeating: 0, count: length)
    }

    mutating func push(_ input: Float) -> Float {
        let output = buffer[position]
        buffer[position] = input
        position = position + 1 >= buffer.count ? 0 : position + 1
        return output
    }
}

struct SchmittTrigger {
    let low: Float
    let high: Float
    private var previous = false

    init(low: Float, high: Float) {
        self.low = low
        self.high = high
    }

    mutating func latch(_ input: Float) -> Bool {
        if previous {
            if input < low { previous = false }
        } else if input > high {
            previous = true
        }
        return previous
    }
}

/// A moving sum over a binary tree, which does not drift as a running sum would.
struct SimpleMovingAverage {
    let length: Int
    private var tree: [Float]
    private var leaf: Int

    init(length: Int) {
        self.length = length
        tree = Array(repeating: 0, count: 2 * length)
        leaf = length
    }

    mutating func average(_ input: Float) -> Float {
        tree[leaf] = input
        var child = leaf
        var parent = leaf / 2
        while parent > 0 {
            tree[parent] = tree[child] + tree[child ^ 1]
            child = parent
            parent /= 2
        }
        leaf = leaf + 1 >= tree.count ? length : leaf + 1
        return tree[1] / Float(length)
    }
}

struct ExponentialMovingAverage {
    private var alpha: Float = 1
    private var previous: Float = 0

    mutating func average(_ input: Float) -> Float {
        previous = previous * (1 - alpha) + alpha * input
        return previous
    }

    mutating func cutoff(frequency: Double, rate: Double, order: Int) {
        let x = cos(2 * Double.pi * frequency / rate)
        alpha = Float(pow(x - 1 + (x * (x - 4) + 3).squareRoot(), 1.0 / Double(order)))
    }

    mutating func reset() {
        previous = 0
    }
}

/// The frequency of a complex baseband signal, from the change of its phase.
struct FrequencyModulation {
    private var previous: Float = 0
    private let scale: Float

    init(bandwidth: Double, sampleRate: Double) {
        scale = Float(sampleRate / (bandwidth * Double.pi))
    }

    mutating func demodulate(_ input: Complex) -> Float {
        let phase = input.arg
        var delta = phase - previous
        let pi = Float(Double.pi)
        if delta < -pi {
            delta += 2 * pi
        } else if delta > pi {
            delta -= 2 * pi
        }
        previous = phase
        return scale * delta
    }
}
