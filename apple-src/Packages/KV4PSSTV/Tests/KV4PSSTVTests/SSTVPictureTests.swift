import CoreGraphics
import Foundation
import ImageIO
import Testing
import UniformTypeIdentifiers

@testable import KV4PSSTV

/// The image to send (ADR-0063, roadmap 6.2b): a photo cropped to the mode, with the callsign and a line of text.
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

    @Test("a wide photo fills the mode's size and loses its sides", arguments: SSTVEncoder.Mode.allCases)
    func wide(mode: SSTVEncoder.Mode) throws {
        let source = try #require(Self.source(width: 800, height: 200, inner: 400))
        let picture = mode.picture(of: source, callsign: "N0CALL", text: "")
        #expect(picture.mode == mode.name)
        #expect(picture.width == mode.width && picture.height == mode.height)
        let middle = Self.band(picture, rows: picture.height / 3..<picture.height * 3 / 4)
        #expect(Self.share(of: Self.red, in: middle) > 0.99)
    }

    @Test("a tall photo loses its top and bottom")
    func tall() throws {
        let source = try #require(Self.source(width: 200, height: 800, inner: 140, isTall: true))
        let picture = SSTVEncoder.Mode.martin1.picture(of: source, callsign: "N0CALL", text: "")
        let middle = Self.band(picture, rows: picture.height / 3..<picture.height * 3 / 4)
        #expect(Self.share(of: Self.red, in: middle) > 0.99)
    }

    @Test("the callsign is written at the top, the text at the bottom only when there is one")
    func writing() throws {
        let source = try #require(Self.source(width: 320, height: 256, inner: 320))
        let mode = SSTVEncoder.Mode.martin1
        let plain = mode.picture(of: source, callsign: "N0CALL", text: "")
        let top = 0..<mode.height / 5
        let bottom = mode.height * 4 / 5..<mode.height
        #expect(Self.share(of: Self.red, in: Self.band(plain, rows: top)) < 0.9)
        #expect(Self.share(of: Self.red, in: Self.band(plain, rows: bottom)) > 0.99)

        // Without a callsign, as a prepared image may carry it already.
        let bare = mode.picture(of: source, callsign: "", text: "")
        #expect(Self.share(of: Self.red, in: bare.pixels) > 0.99)

        let written = mode.picture(of: source, callsign: "N0CALL", text: "CQ CQ from the park")
        #expect(Self.share(of: Self.red, in: Self.band(written, rows: bottom)) < 0.95)
        #expect(Self.band(written, rows: top) == Self.band(plain, rows: top))
    }

    @Test("a long text is made smaller to fit the width")
    func longText() throws {
        let source = try #require(Self.source(width: 320, height: 256, inner: 320))
        let mode = SSTVEncoder.Mode.robot36
        let text = String(repeating: "W", count: 80)
        let picture = mode.picture(of: source, callsign: "N0CALL", text: text)
        // Written, but not into the last columns at the right, which keep their margin.
        let bottom = Self.band(picture, rows: mode.height * 4 / 5..<mode.height)
        #expect(Self.share(of: Self.red, in: bottom) < 0.95)
        let rightEdge = bottom.enumerated().filter { $0.offset % mode.width >= mode.width - 3 }.map(\.element)
        #expect(Self.share(of: Self.red, in: rightEdge) > 0.99)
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
}
