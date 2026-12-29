import Foundation
import KV4PProtocol
import Testing

@testable import KV4PFlasher

/// The one firmware the Mac app bundles and flashes (ADR-0084), taken from the Android app's resources.
@Suite("Firmware images")
struct FirmwareImagesTests {
    /// The repository, from this file's path.
    static let repository = (1...6).reduce(URL(filePath: #filePath)) { url, _ in url.deletingLastPathComponent() }
    static let raw = repository.appending(path: "android-src/KV4PHT/app/src/main/res/raw")

    /// The size of the app partition `app0` in an ESP32 partition table.
    static func app0Size(_ table: [UInt8]) -> Int? {
        stride(from: 0, to: table.count - 31, by: 32).lazy.compactMap { offset -> Int? in
            let entry = Array(table[offset..<(offset + 32)])
            guard entry[0] == 0xAA, entry[1] == 0x50, entry[12...15].elementsEqual("app0".utf8) else { return nil }
            return entry[8...11].reversed().reduce(0) { $0 << 8 | Int($1) }
        }.first
    }

    @Test("the packaged firmware is complete, fits its partition and serves this app")
    func repository() throws {
        #expect(FirmwareImages.packagedFileNames.last == "firmware_v19.bin")
        let images = try #require(FirmwareImages.packaged(in: Self.raw))
        #expect(images.app.first == 0xE9, "the magic byte of an ESP32 app image")
        #expect(images.app.count <= (try #require(Self.app0Size(images.partitions))))
        for text in [BLEGATT.serviceUUID, "adpcm"] {
            #expect(Data(images.app).firstRange(of: Data(text.utf8)) != nil)
        }
    }

    @Test("a missing image leaves nothing to flash")
    func missing() {
        #expect(FirmwareImages.packaged(in: Self.repository) == nil)
    }
}
