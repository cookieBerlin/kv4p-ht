import Synchronization
import Testing

@testable import KV4PAudio

@Suite("RX audio tee")
struct RXAudioTeeTests {
    /// Records the calls it gets, in order.
    final class Recorder: RXAudioSink {
        let calls = Mutex<[String]>([])

        func receive(block: [UInt8]) { calls.withLock { $0.append("block \(block)") } }
        func receive(samples: [Int16]) { calls.withLock { $0.append("samples \(samples)") } }
        func receive(tone: [Int16]) { calls.withLock { $0.append("tone \(tone)") } }
        func reset() { calls.withLock { $0.append("reset") } }
    }

    @Test("passes every call to each sink, in order")
    func passesOn() {
        let first = Recorder()
        let second = Recorder()
        let tee = RXAudioTee(first, second)
        tee.receive(block: [1, 2])
        tee.receive(samples: [3])
        tee.receive(tone: [4])
        tee.reset()
        let expected = ["block [1, 2]", "samples [3]", "tone [4]", "reset"]
        #expect(first.calls.withLock { $0 } == expected)
        #expect(second.calls.withLock { $0 } == expected)
    }
}
