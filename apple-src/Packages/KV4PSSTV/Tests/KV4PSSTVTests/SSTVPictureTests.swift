import CoreGraphics
import Foundation
import ImageIO
import Testing
import UniformTypeIdentifiers

@testable import KV4PSSTV

/// The image to send (ADR-0063, roadmap 6.2b): a photo cropped to the mode, with texts on it (ADR-0083).
@Suite("SSTV picture")
struct SSTVPictureTests {
    static let red: UInt32 = 0xffff_0000
    static let blue: UInt32 = 0xff00_00ff

    /// `width` × `height`, red in the middle and blue at the sides: blue left and right of `inner` columns, or
    /// above and below `inner` rows when `isTall`.
    static func source(width: Int, height: Int, inner: Int, isTall: Bool = false) -> CGImage? {
        let pixels = (0..<height).flatMap { y in
            (0..<width).map { x in
                let position = isTall ? y : x
                let size = isTall ? height : width
                return abs(2 * position - size + 1) < inner ? red : blue
            }
        }
        return SSTVImage(mode: "", width: width, height: height, pixels: pixels).cgImage
    }

    /// The share of `pixels` of a colour within 40 of `colour` in each channel.
    static func share(of colour: UInt32, in pixels: [UInt32]) -> Double {
        let near = pixels.filter { pixel in
            [16, 8, 0].allSatisfy { (shift: UInt32) in
                abs(Int(pixel >> shift & 0xff) - Int(colour >> shift & 0xff)) <= 40
            }
        }
        return Double(near.count) / Double(pixels.count)
    }

    /// The rows `rows` of `image`.
    static func band(_ image: SSTVImage, rows: Range<Int>) -> [UInt32] {
        Array(image.pixels[rows.lowerBound * image.width..<rows.upperBound * image.width])
    }

    /// The smallest box of the pixels of `image` that are not red, in pixels from the top left.
    static func box(_ image: SSTVImage) -> (left: Int, top: Int, right: Int, bottom: Int)? {
        let marks = image.pixels.indices.filter {
            image.pixels[$0] >> 16 & 0xff < 200 || image.pixels[$0] & 0xffff > 0x4000
        }
        let columns = marks.map { $0 % image.width }
        guard let left = columns.min(), let right = columns.max(), let first = marks.first, let last = marks.last
        else { return nil }
        return (left, first / image.width, right, last / image.width)
    }

    private static let mode = SSTVEncoder.Mode.martin1

    private static func written(_ caption: SSTVCaption, mode: SSTVEncoder.Mode = mode) throws -> SSTVImage {
        let source = try #require(source(width: 320, height: 256, inner: 320))
        return mode.picture(of: source, layout: SSTVLayout(captions: [caption]))
    }

    @Test("a wide photo fills the mode's size and loses its sides", arguments: SSTVEncoder.Mode.allCases)
    func wide(mode: SSTVEncoder.Mode) throws {
        let source = try #require(Self.source(width: 800, height: 200, inner: 400))
        let picture = mode.picture(of: source, layout: SSTVLayout())
        #expect(picture.mode == mode.name)
        #expect(picture.width == mode.width && picture.height == mode.height)
        #expect(Self.share(of: Self.red, in: picture.pixels) > 0.99)
    }

    @Test("a tall photo loses its top and bottom")
    func tall() throws {
        let source = try #require(Self.source(width: 200, height: 800, inner: 170, isTall: true))
        #expect(Self.share(of: Self.red, in: Self.mode.picture(of: source, layout: SSTVLayout()).pixels) > 0.99)
    }

    @Test("the section is zoomed and moved, but never past the photo")
    func section() throws {
        // Red in the middle half, blue at both sides.
        let source = try #require(Self.source(width: 640, height: 256, inner: 320))
        let left = Self.mode.picture(of: source, layout: SSTVLayout(centreX: -1))
        #expect(abs(Self.share(of: Self.blue, in: left.pixels) - 0.5) < 0.02)
        let whole = try #require(Self.source(width: 320, height: 256, inner: 160))
        #expect(
            abs(Self.share(of: Self.red, in: Self.mode.picture(of: whole, layout: SSTVLayout()).pixels) - 0.5) < 0.02
        )
        let close = Self.mode.picture(of: whole, layout: SSTVLayout(zoom: 2.1))
        #expect(Self.share(of: Self.red, in: close.pixels) > 0.99)
    }

    @Test("the section follows the finger, up to the edge of the photo and back at once")
    func panning() throws {
        let source = try #require(Self.source(width: 640, height: 256, inner: 320))
        let layout = SSTVLayout()
        // The photo is twice as wide as the image: moved by half an image, its centre moves by a quarter.
        let right = Self.mode.panned(layout, of: source, by: CGSize(width: 0.5, height: 0.3))
        #expect(abs(right.centreX - 0.25) < 0.001 && abs(right.centreY - 0.5) < 0.001)
        let far = Self.mode.panned(layout, of: source, by: CGSize(width: 5, height: 0))
        #expect(abs(far.centreX - 0.25) < 0.001)
        let back = Self.mode.panned(SSTVLayout(centreX: -3), of: source, by: CGSize(width: -0.2, height: 0))
        #expect(abs(back.centreX - 0.35) < 0.001)
    }

    @Test("a text stands around its place, in its colour, and an empty one is not drawn")
    func placing() throws {
        let caption = SSTVCaption(text: "HELLO", x: 0.5, y: 0.25, colour: 0x00ff00, isOutlined: false)
        let picture = try Self.written(caption)
        let box = try #require(Self.box(picture))
        #expect(abs(box.left + box.right - 320) < 8 && abs(box.top + box.bottom - 128) < 12)
        #expect(Self.share(of: 0xff00_ff00, in: picture.pixels) > 0.005)
        let frame = Self.mode.frame(of: caption)
        #expect(Double(box.left) >= frame.minX * 320 - 2 && Double(box.right) <= frame.maxX * 320 + 2)
        #expect(Double(box.top) >= frame.minY * 256 - 2 && Double(box.bottom) <= frame.maxY * 256 + 2)
        #expect(Self.box(try Self.written(SSTVCaption(text: ""))) == nil)
    }

    @Test("the preview has the size of the mode", arguments: SSTVEncoder.Mode.allCases)
    func preview(mode: SSTVEncoder.Mode) throws {
        let source = try #require(Self.source(width: 64, height: 48, inner: 64))
        let preview = try #require(mode.preview(of: source, layout: .standard))
        #expect(preview.width == mode.width && preview.height == mode.height)
    }

    @Test("a light text has a black outline, a dark one a white one")
    func outline() throws {
        let light = try Self.written(SSTVCaption(text: "HELLO", size: 0.3))
        #expect(Self.share(of: 0xff00_0000, in: light.pixels) > 0.001)
        let dark = try Self.written(SSTVCaption(text: "HELLO", size: 0.3, colour: 0x000080))
        #expect(Self.share(of: 0xffff_ffff, in: dark.pixels) > 0.001)
        let plain = try Self.written(SSTVCaption(text: "HELLO", size: 0.3, isOutlined: false))
        #expect(Self.share(of: 0xff00_0000, in: plain.pixels) == 0)
    }

    @Test("a text at an edge keeps the margin, whatever its length")
    func edges() throws {
        for text in ["A", "N0CALL from the park"] {
            let start = Self.mode.frame(of: SSTVCaption(text: text, x: 0, y: 0))
            #expect(abs(start.minX * 320 - 8) < 0.01 && abs(start.minY * 256 - 8) < 0.01)
            let end = Self.mode.frame(of: SSTVCaption(text: text, x: 1, y: 1))
            #expect(abs(end.maxX * 320 - 312) < 0.01 && abs(end.maxY * 256 - 248) < 0.01)
        }
    }

    @Test("a received image stands in its frame with a border, and only if there is one")
    func received() throws {
        let source = try #require(Self.source(width: 320, height: 256, inner: 320))
        let reply = try #require(Self.source(width: 50, height: 40, inner: 0))
        let layout = SSTVLayout(received: SSTVReceivedFrame(x: 0.5, y: 0.5, width: 0.5))
        let picture = Self.mode.picture(of: source, layout: layout, received: reply)
        #expect(abs(Self.share(of: Self.blue, in: picture.pixels) - 0.25) < 0.02)
        #expect(Self.share(of: 0xffff_ffff, in: picture.pixels) > 0.005)
        let box = try #require(Self.box(picture))
        #expect(abs(box.left + box.right - 319) < 3 && abs(box.top + box.bottom - 255) < 3)
        #expect(Self.share(of: Self.red, in: Self.mode.picture(of: source, layout: layout).pixels) == 1)
        let preview = Self.mode.preview(of: source, layout: SSTVLayout(), received: reply)
        #expect(preview?.width == 320)
    }

    @Test("the frame stays inside the image, moves along and sticks to the edges")
    func receivedFrame() throws {
        let corner = SSTVReceivedFrame(x: 1, y: 0, width: 0.4)
        let frame = Self.mode.frame(of: corner)
        #expect(abs(frame.maxX - 1) < 0.001 && frame.minY == 0)
        #expect(abs(frame.height - 0.4) < 0.001)
        let moved = Self.mode.moved(corner, from: frame, by: CGSize(width: -0.3, height: 0.2))
        #expect(abs(moved.x - 0.5) < 0.001 && abs(moved.y - 0.4) < 0.001)
        #expect(Self.mode.moved(moved, from: Self.mode.frame(of: moved), by: CGSize(width: 1, height: -1)) == corner)
        // A tall one is made to fit.
        let tall = try #require(Self.source(width: 20, height: 80, inner: 20))
        let fitted = Self.mode.frame(of: SSTVReceivedFrame(width: 0.7), showing: tall)
        #expect(fitted.height == 1 && fitted.width < 0.25)
    }

    @Test("a long text is made smaller to fit the width")
    func longText() throws {
        let picture = try Self.written(SSTVCaption(text: String(repeating: "W", count: 60)), mode: .robot36)
        let box = try #require(Self.box(picture))
        #expect(box.left >= 5 && box.right <= 314 && box.right - box.left > 280)
    }

    @Test("a moved text goes along, and sticks to an edge it reaches")
    func moving() {
        let caption = SSTVCaption(text: "CQ", x: 0, y: 0)
        let frame = Self.mode.frame(of: caption)
        let middle = Self.mode.moved(caption, from: frame, by: CGSize(width: 0.5, height: 0.4))
        #expect(abs(middle.x - frame.midX - 0.5) < 0.001 && abs(middle.y - frame.midY - 0.4) < 0.001)
        let corner = Self.mode.moved(caption, from: frame, by: CGSize(width: 2, height: 2))
        #expect(corner.x == 1 && corner.y == 1)
        let back = Self.mode.moved(corner, from: Self.mode.frame(of: corner), by: CGSize(width: -2, height: -2))
        #expect(back == caption)
    }

    @Test("an encoded photo is read upright and no larger than needed")
    func reading() throws {
        let source = try #require(Self.source(width: 40, height: 20, inner: 20))
        let data = NSMutableData()
        let destination = try #require(
            CGImageDestinationCreateWithData(data, UTType.png.identifier as CFString, 1, nil)
        )
        // Rotated by 90° on display, as a photo taken upright often is.
        CGImageDestinationAddImage(destination, source, [kCGImagePropertyOrientation: 6] as CFDictionary)
        #expect(CGImageDestinationFinalize(destination))

        let upright = try #require(SSTVPicture.image(from: data as Data))
        #expect(upright.width == 20 && upright.height == 40)
        let small = try #require(SSTVPicture.image(from: data as Data, largestSide: 10))
        #expect(max(small.width, small.height) == 10)
        #expect(SSTVPicture.image(from: Data([1, 2, 3])) == nil)
    }

    @Test("the image of a template is a JPEG no larger than needed")
    func jpeg() throws {
        let source = try #require(Self.source(width: 1600, height: 800, inner: 1600))
        let data = try #require(SSTVPicture.jpeg(of: source))
        #expect(data.starts(with: [0xff, 0xd8]))
        let image = try #require(CGImageSourceCreateWithData(data as CFData, nil))
        #expect(CGImageSourceCreateImageAtIndex(image, 0, nil)?.width == 1280)
        let small = try #require(Self.source(width: 64, height: 48, inner: 64))
        #expect(SSTVPicture.jpeg(of: small).flatMap { SSTVPicture.image(from: $0) }?.width == 64)
    }
}
