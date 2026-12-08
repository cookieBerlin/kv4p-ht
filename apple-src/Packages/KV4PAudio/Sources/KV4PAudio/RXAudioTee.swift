/// Passes the received audio to several sinks, such as the player and the SSTV decoder (ADR-0063).
public struct RXAudioTee: RXAudioSink {
    private let sinks: [any RXAudioSink]

    public init(_ sinks: any RXAudioSink...) {
        self.sinks = sinks
    }

    public func receive(block: [UInt8]) {
        for sink in sinks { sink.receive(block: block) }
    }

    public func receive(samples: [Int16]) {
        for sink in sinks { sink.receive(samples: samples) }
    }

    public func receive(tone: [Int16]) {
        for sink in sinks { sink.receive(tone: tone) }
    }

    public func reset() {
        for sink in sinks { sink.reset() }
    }
}
