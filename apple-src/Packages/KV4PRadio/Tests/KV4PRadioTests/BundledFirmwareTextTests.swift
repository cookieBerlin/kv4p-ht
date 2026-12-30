import KV4PFlasher
import KV4PProtocol
import Testing

@testable import KV4PRadio

/// What the user reads before flashing (ADR-0086).
@MainActor
@Suite("Bundled firmware text")
struct BundledFirmwareTextTests {
    @Test("the firmware shows its version and the checksum of its app image")
    func text() {
        let firmware = RadioViewModelFirmwareTests.firmware
        #expect(firmware.title == "Firmware \(KV4P.packagedFirmwareVersion)")
        #expect(firmware.details == "SHA-256 \(firmware.sha256)")
        #expect(firmware.sha256.count == 64)
    }
}
