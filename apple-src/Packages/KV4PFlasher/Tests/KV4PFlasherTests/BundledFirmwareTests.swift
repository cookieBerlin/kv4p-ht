import CryptoKit
import Foundation
import KV4PProtocol
import Testing

@testable import KV4PFlasher

/// The firmware the Mac app offers (ADR-0086).
@Suite("Bundled firmware")
struct BundledFirmwareTests {
    /// A folder like the app's resources, with one-byte images.
    final class Folder {
        let url = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)

        init() throws {
            try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
            for (index, name) in FirmwareImages.packagedFileNames.enumerated() {
                try write(name, Data([UInt8(index + 1)]))
            }
        }

        deinit {
            try? FileManager.default.removeItem(at: url)
        }

        func write(_ name: String, _ data: Data) throws {
            try data.write(to: url.appending(path: name))
        }
    }

    /// `apple-src/`, from this file's path, for the images in the repository.
    static let appleSource = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

    @Test("the Android app's images, with the checksum of the app image and the required version")
    func bundled() throws {
        let folder = try Folder()
        let firmware = try #require(BundledFirmware.bundled(in: folder.url))
        #expect(firmware.images == FirmwareImages(bootloader: [1], partitions: [2], bootApp0: [3], app: [4]))
        #expect(firmware.sha256 == SHA256.hash(data: Data([4])).map { String(format: "%02x", $0) }.joined())
        #expect(firmware.version == KV4P.packagedFirmwareVersion)
    }

    @Test("without one of the images there is nothing to offer")
    func missingImage() throws {
        let folder = try Folder()
        try FileManager.default.removeItem(at: folder.url.appending(path: "bootloader.bin"))
        #expect(BundledFirmware.bundled(in: folder.url) == nil)
    }

    /// The size of the app partition `app0` in an ESP32 partition table.
    static func app0Size(_ table: [UInt8]) -> Int? {
        stride(from: 0, to: table.count - 31, by: 32).lazy.compactMap { offset -> Int? in
            let entry = Array(table[offset..<(offset + 32)])
            guard entry[0] == 0xAA, entry[1] == 0x50, entry[12...15].elementsEqual("app0".utf8) else { return nil }
            return entry[8...11].reversed().reduce(0) { $0 << 8 | Int($1) }
        }.first
    }

    @Test("the images in the repository suit this app: Bluetooth LE, ADPCM voice, and they fit the partition")
    func repository() throws {
        let folder = try Folder()
        let raw = Self.appleSource.deletingLastPathComponent()
            .appending(path: "android-src/KV4PHT/app/src/main/res/raw")
        for name in FirmwareImages.packagedFileNames {
            try folder.write(name, Data(contentsOf: raw.appending(path: name)))
        }
        let images = try #require(BundledFirmware.bundled(in: folder.url)).images
        #expect(Data(images.app).firstRange(of: Data(BLEGATT.serviceUUID.utf8)) != nil)
        #expect(Data(images.app).firstRange(of: Data("adpcm".utf8)) != nil)
        #expect(images.app.count <= (try #require(Self.app0Size(images.partitions))))
        #expect(images.app.first == 0xE9, "the magic byte of an ESP32 app image")
    }
}
