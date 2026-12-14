import Dispatch
import KV4PAudio
import KV4PProtocol
import Synchronization

/// A received image, as 0xAARRGGBB pixels row by row.
public struct SSTVImage: Equatable, Sendable {
    /// Such as "Martin 1".
    public let mode: String
    public let width: Int
    public let height: Int
    public let pixels: [UInt32]

    public init(mode: String, width: Int, height: Int, pixels: [UInt32]) {
        self.mode = mode
        self.width = width
        self.height = height
        self.pixels = pixels
    }
}

/// An image under way: its first `lines` rows are done, the others black.
public struct SSTVProgress: Equatable, Sendable {
    public let image: SSTVImage
    public let lines: Int

    public init(image: SSTVImage, lines: Int) {
        self.image = image
        self.lines = lines
    }
}

/// Decodes SSTV from the radio's received audio (ADR-0063): a sink beside the player, which decodes on a queue of its
/// own and reports an image as it builds up and once it is complete. Lines without a VIS code start no image.
public final class SSTVReceiver: RXAudioSink, Sendable {
    public enum Event: Equatable, Sendable {
        /// At the start of an image, then at most every `progressInterval` samples of audio while it builds up.
        case progress(SSTVProgress)
        case completed(SSTVImage)
    }

    /// 250 ms at 16 kHz: often enough to watch the image grow, rarely enough to copy it.
    public static let progressInterval = 4000

    private struct State {
        var decoder = SSTVDecoder(sampleRate: KV4P.audioSampleRate)
        /// The rows of the image under way that were reported, or -1.
        var reportedLines = -1
        var samplesSinceProgress = 0
    }

    private let queue: DispatchQueue
    /// Internal for the tests of who listens.
    let onEvent: @Sendable (Event) -> Void
    private let enabled = Atomic<Bool>(true)
    /// Touched on `queue` only; the lock is never contended.
    private let state = Mutex(State())

    /// `onEvent` is called on `queue`.
    public init(
        queue: DispatchQueue = DispatchQueue(label: "SSTV", qos: .utility),
        onEvent: @escaping @Sendable (Event) -> Void
    ) {
        self.queue = queue
        self.onEvent = onEvent
    }

    /// Off, received audio is dropped; the image under way is lost.
    public var isEnabled: Bool {
        get { enabled.load(ordering: .relaxed) }
        set {
            enabled.store(newValue, ordering: .relaxed)
            if !newValue { reset() }
        }
    }

    public func receive(block: [UInt8]) {
        decode { ImaAdpcm.decodeBlock(block, maxSamples: KV4P.audioBlockSamples) }
    }

    /// What the microphone hears, at `KV4P.audioSampleRate`, in pieces of any length (ADR-0082).
    public func listen(_ samples: [Int16]) {
        decode { samples }
    }

    private func decode(_ samples: @escaping @Sendable () -> [Int16]) {
        guard isEnabled else { return }
        queue.async { [self] in
            let signal = samples().map { Float($0) / 32768 }
            // The decoder finds one sync pulse per call at most, so a long piece passes in the radio's blocks.
            for start in stride(from: 0, to: signal.count, by: KV4P.audioBlockSamples) {
                let block = Array(signal[start..<min(start + KV4P.audioBlockSamples, signal.count)])
                for event in state.withLock({ Self.process(block, &$0) }) {
                    onEvent(event)
                }
            }
        }
    }

    /// The decoded voice of FreeDV carries no SSTV.
    public func receive(samples: [Int16]) {}

    /// The app's own tones carry no SSTV.
    public func receive(tone: [Int16]) {}

    /// The connection ended or the app transmits: the image under way is lost.
    public func reset() {
        queue.async { [self] in
            state.withLock { $0 = State() }
        }
    }

    private static func process(_ samples: [Float], _ state: inout State) -> [Event] {
        state.samplesSinceProgress += samples.count
        guard state.decoder.process(samples), state.decoder.image.line >= 0 else { return [] }
        let image = state.decoder.image
        // A new VIS code starts the image again, from its first row.
        let isNew = state.reportedLines < 0 || image.line < state.reportedLines
        if image.line == image.height, state.reportedLines < image.height {
            state.reportedLines = image.height
            return [.completed(snapshot(image, mode: state.decoder.modeName, lines: image.height).image)]
        }
        guard image.line < image.height,
            isNew || state.samplesSinceProgress >= progressInterval && image.line > state.reportedLines
        else { return [] }
        state.reportedLines = image.line
        state.samplesSinceProgress = 0
        return [.progress(snapshot(image, mode: state.decoder.modeName, lines: image.line))]
    }

    private static func snapshot(_ buffer: SSTVPixelBuffer, mode: String, lines: Int) -> SSTVProgress {
        let done = lines * buffer.width
        let black = [UInt32](repeating: 0xff00_0000, count: (buffer.height - lines) * buffer.width)
        let pixels = Array(buffer.pixels[0..<done]) + black
        return SSTVProgress(
            image: SSTVImage(mode: mode, width: buffer.width, height: buffer.height, pixels: pixels),
            lines: lines
        )
    }
}
