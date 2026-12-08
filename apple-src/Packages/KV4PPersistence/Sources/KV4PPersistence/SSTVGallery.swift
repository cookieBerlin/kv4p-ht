import Foundation
import ImageIO
import KV4PSSTV

/// A received SSTV image in the gallery (ADR-0063).
public struct SSTVGalleryItem: Equatable, Identifiable, Sendable {
    /// The name of its files, without extension.
    public let id: String
    /// Such as "Martin 1".
    public let mode: String
    public let date: Date
    /// The frequency it was received on, in MHz, if the radio was tuned to one.
    public let frequency: Float?
    /// The PNG file.
    public let url: URL

    public init(id: String, mode: String, date: Date, frequency: Float?, url: URL) {
        self.id = id
        self.mode = mode
        self.date = date
        self.frequency = frequency
        self.url = url
    }
}

/// The received images, kept on this device only (ADR-0063).
public protocol SSTVGalleryStoring: Sendable {
    /// Newest first.
    func items() throws -> [SSTVGalleryItem]
    func save(_ image: SSTVImage, date: Date, frequency: Float?) throws -> SSTVGalleryItem
    func delete(_ item: SSTVGalleryItem) throws
    func deleteOlder(than date: Date) throws
    func deleteAll() throws
}

public enum SSTVGalleryError: Error, Equatable {
    case notEncoded
}

/// Each image as a PNG file, which can be shared as it is, beside a JSON file with its mode, time and frequency.
public struct FileSSTVGallery: SSTVGalleryStoring {
    private struct Metadata: Codable {
        let mode: String
        let date: Date
        let frequency: Float?
    }

    private let folder: URL

    public init(folder: URL) {
        self.folder = folder
    }

    public func items() throws -> [SSTVGalleryItem] {
        let files = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
        return files.filter { $0.pathExtension == "json" }
            .compactMap { url -> SSTVGalleryItem? in
                let name = url.deletingPathExtension().lastPathComponent
                guard let data = try? Data(contentsOf: url),
                    let metadata = try? JSONDecoder().decode(Metadata.self, from: data)
                else { return nil }
                return item(name, metadata)
            }
            .sorted { ($0.date, $0.id) > ($1.date, $1.id) }
    }

    public func save(_ image: SSTVImage, date: Date, frequency: Float?) throws -> SSTVGalleryItem {
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let base = "sstv-\(Int64((date.timeIntervalSince1970 * 1000).rounded()))"
        var name = base
        var count = 1
        while FileManager.default.fileExists(atPath: folder.appending(path: name + ".json").path) {
            count += 1
            name = "\(base)-\(count)"
        }
        let metadata = Metadata(mode: image.mode, date: date, frequency: frequency)
        try Self.png(image).write(to: folder.appending(path: name + ".png"))
        try JSONEncoder().encode(metadata).write(to: folder.appending(path: name + ".json"))
        return item(name, metadata)
    }

    public func delete(_ item: SSTVGalleryItem) throws {
        try? FileManager.default.removeItem(at: item.url)
        try FileManager.default.removeItem(at: folder.appending(path: item.id + ".json"))
    }

    public func deleteOlder(than date: Date) throws {
        for item in try items() where item.date < date {
            try delete(item)
        }
    }

    public func deleteAll() throws {
        for item in try items() {
            try delete(item)
        }
    }

    private func item(_ name: String, _ metadata: Metadata) -> SSTVGalleryItem {
        SSTVGalleryItem(
            id: name,
            mode: metadata.mode,
            date: metadata.date,
            frequency: metadata.frequency,
            url: folder.appending(path: name + ".png")
        )
    }

    /// The pixels, 0xAARRGGBB in the byte order of the device, as an sRGB PNG.
    static func png(_ image: SSTVImage) throws -> Data {
        let data = image.pixels.withUnsafeBytes { Data($0) } as CFData
        let output = NSMutableData()
        guard let provider = CGDataProvider(data: data),
            let space = CGColorSpace(name: CGColorSpace.sRGB),
            let cgImage = CGImage(
                width: image.width,
                height: image.height,
                bitsPerComponent: 8,
                bitsPerPixel: 32,
                bytesPerRow: 4 * image.width,
                space: space,
                bitmapInfo: CGBitmapInfo(
                    rawValue: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
                ),
                provider: provider,
                decode: nil,
                shouldInterpolate: false,
                intent: .defaultIntent
            ),
            let destination = CGImageDestinationCreateWithData(output, "public.png" as CFString, 1, nil)
        else { throw SSTVGalleryError.notEncoded }
        CGImageDestinationAddImage(destination, cgImage, nil)
        guard CGImageDestinationFinalize(destination) else { throw SSTVGalleryError.notEncoded }
        return output as Data
    }
}
