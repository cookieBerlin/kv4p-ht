import Testing

@testable import KV4PTransport

/// TX audio per packet, as Android's `BleKissRadioTransport.txAudioBatchSize`.
@Suite("TX audio per packet")
struct TXAudioPacketTests {
    @Test(
        "150 bytes for each block, at most three",
        arguments: [(20, 1), (182, 1), (299, 1), (300, 2), (450, 3), (514, 3)]
    )
    func framesPerPacket(length: Int, frames: Int) {
        #expect(BLETransport.txAudioFrames(packetLength: length) == frames)
    }
}
