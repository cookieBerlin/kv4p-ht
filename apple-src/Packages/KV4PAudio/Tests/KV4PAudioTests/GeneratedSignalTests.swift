import Testing

@testable import KV4PAudio

@Suite("Generated signal")
struct GeneratedSignalTests {
    @Test("a signal between -1 and 1 goes out at half of full scale, as the access tone does")
    func level() {
        #expect(GeneratedSignal.samples([0, 1, -1, 0.5]) == [0, 16383, -16383, 8191])
    }
}
