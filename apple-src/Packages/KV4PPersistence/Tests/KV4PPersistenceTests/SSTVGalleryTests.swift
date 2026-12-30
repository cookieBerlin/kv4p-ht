import Foundation
import ImageIO
import KV4PSSTV
import Testing

@testable import KV4PPersistence

@Suite("SSTV gallery")
struct SSTVGalleryTests {
    let folder = FileManager.default.temporaryDirectory.appending(path: "sstv-\(UUID().uuidString)")

    /// Two rows of two pixels: red, green; blue, white.
    static let image = SSTVImage(
        mode: "Martin 1",
        width: 2,
        height: 2,
        pixels: [0xffff_0000, 0xff00_ff00, 0xff00_00ff, 0xffff_ffff]
    )

    static let noon = Date(timeIntervalSince1970: 1_800_000_000)

    @Test("keeps an image as PNG with its mode, time and frequency, newest first")
    func savesAndLists() throws {
        let gallery = FileSSTVGallery(folder: folder)
        #expect(try gallery.items().isEmpty)
        let first = try gallery.save(Self.image, date: Self.noon, frequency: 145.8)
        let second = try gallery.save(Self.image, date: Self.noon.addingTimeInterval(60), frequency: nil)
        #expect(try gallery.items() == [second, first])
        #expect(first.mode == "Martin 1" && first.date == Self.noon && first.frequency == 145.8)
        #expect(second.frequency == nil)
        let source = try #require(CGImageSourceCreateWithURL(first.url as CFURL, nil))
        let png = try #require(CGImageSourceCreateImageAtIndex(source, 0, nil))
        #expect(png.width == 2 && png.height == 2)
        #expect(try Self.pixels(png) == Self.image.pixels)
    }

    @Test("two images in the same millisecond are both kept")
    func sameTime() throws {
        let gallery = FileSSTVGallery(folder: folder)
        _ = try gallery.save(Self.image, date: Self.noon, frequency: nil)
        _ = try gallery.save(Self.image, date: Self.noon, frequency: nil)
        #expect(try gallery.items().count == 2)
    }

    @Test("deletes one image, those before a time, or all")
    func deletes() throws {
        let gallery = FileSSTVGallery(folder: folder)
        let old = try gallery.save(Self.image, date: Self.noon, frequency: nil)
        let new = try gallery.save(Self.image, date: Self.noon.addingTimeInterval(3600), frequency: nil)
        let newest = try gallery.save(Self.image, date: Self.noon.addingTimeInterval(7200), frequency: nil)
        try gallery.delete(newest)
        #expect(!FileManager.default.fileExists(atPath: newest.url.path))
        try gallery.deleteOlder(than: Self.noon.addingTimeInterval(60))
        #expect(try gallery.items() == [new])
        #expect(!FileManager.default.fileExists(atPath: old.url.path))
        try gallery.deleteAll()
        #expect(try gallery.items().isEmpty)
    }

    @Test("files that are not images of the gallery are left out")
    func foreignFiles() throws {
        let gallery = FileSSTVGallery(folder: folder)
        _ = try gallery.save(Self.image, date: Self.noon, frequency: nil)
        try Data("{".utf8).write(to: folder.appending(path: "broken.json"))
        try Data().write(to: folder.appending(path: "notes.txt"))
        #expect(try gallery.items().count == 1)
    }

    /// The pixels of an image as 0xAARRGGBB.
    static func pixels(_ image: CGImage) throws -> [UInt32] {
        var pixels = [UInt32](repeating: 0, count: image.width * image.height)
        let context = try #require(
            CGContext(
                data: &pixels,
                width: image.width,
                height: image.height,
                bitsPerComponent: 8,
                bytesPerRow: 4 * image.width,
                space: CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
            )
        )
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return pixels
    }
}
