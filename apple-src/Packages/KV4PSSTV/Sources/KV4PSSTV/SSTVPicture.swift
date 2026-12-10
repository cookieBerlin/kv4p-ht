import CoreGraphics
import CoreText
import Foundation
import ImageIO

/// The image to send (ADR-0063): a photo read upright, cropped to the mode, with the callsign and a line of text.
public enum SSTVPicture {
    /// Larger than any mode, so that cropping keeps the detail; small enough to draw at once.
    public static let largestSide = 1280

    /// An encoded image, as a file or the photo library brings it, turned as it is meant to be shown and scaled down
    /// to `largestSide`; `nil` if it is not an image.
    public static func image(from data: Data, largestSide: Int = largestSide) -> CGImage? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: largestSide,
        ]
        return CGImageSourceCreateWithData(data as CFData, nil)
            .flatMap { CGImageSourceCreateThumbnailAtIndex($0, 0, options as CFDictionary) }
    }
}

extension SSTVEncoder.Mode {
    /// `source` scaled to fill the mode's size and cropped in the middle, the callsign, if any, at the top left and
    /// `text`, if any, at the bottom: white with a black outline, so that it can be read on any photo.
    public func picture(of source: CGImage, callsign: String, text: String) -> SSTVImage {
        var pixels = [UInt32](repeating: 0, count: width * height)
        pixels.withUnsafeMutableBytes { buffer in
            let context = CGColorSpace(name: CGColorSpace.sRGB).flatMap { space in
                CGContext(
                    data: buffer.baseAddress,
                    width: width,
                    height: height,
                    bitsPerComponent: 8,
                    bytesPerRow: 4 * width,
                    space: space,
                    bitmapInfo: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
                )
            }
            guard let context else { return }
            context.interpolationQuality = .high
            let scale = max(Double(width) / Double(source.width), Double(height) / Double(source.height))
            let size = CGSize(width: Double(source.width) * scale, height: Double(source.height) * scale)
            let origin = CGPoint(x: (Double(width) - size.width) / 2, y: (Double(height) - size.height) / 2)
            context.draw(source, in: CGRect(origin: origin, size: size))
            let margin = Double(height) / 32
            if !callsign.isEmpty {
                write(callsign, size: Double(height) / 7, margin: margin, atTop: true, in: context)
            }
            if !text.isEmpty {
                write(text, size: Double(height) / 11, margin: margin, atTop: false, in: context)
            }
        }
        return SSTVImage(mode: name, width: width, height: height, pixels: pixels.map { $0 | 0xff00_0000 })
    }

    /// One line at the left margin, made smaller where it would be wider than the image.
    private func write(_ string: String, size: Double, margin: Double, atTop: Bool, in context: CGContext) {
        let room = Double(width) - 2 * margin
        var line = Self.line(string, size: size)
        let lineWidth = CTLineGetTypographicBounds(line, nil, nil, nil)
        var fitted = size
        if lineWidth > room {
            fitted = size * room / lineWidth
            line = Self.line(string, size: fitted)
        }
        let font = CTFontCreateWithName("Helvetica-Bold" as CFString, fitted, nil)
        let baseline = atTop ? Double(height) - margin - CTFontGetAscent(font) : margin + CTFontGetDescent(font)
        context.textMatrix = .identity
        context.textPosition = CGPoint(x: margin, y: baseline)
        CTLineDraw(line, context)
    }

    private static func line(_ string: String, size: Double) -> CTLine {
        let attributes: [NSAttributedString.Key: Any] = [
            NSAttributedString.Key(kCTFontAttributeName as String): CTFontCreateWithName(
                "Helvetica-Bold" as CFString,
                size,
                nil
            ),
            NSAttributedString.Key(kCTForegroundColorAttributeName as String): CGColor(gray: 1, alpha: 1),
            NSAttributedString.Key(kCTStrokeColorAttributeName as String): CGColor(gray: 0, alpha: 1),
            // Negative: filled and outlined; in percent of the size.
            NSAttributedString.Key(kCTStrokeWidthAttributeName as String): -4,
        ]
        return CTLineCreateWithAttributedString(NSAttributedString(string: string, attributes: attributes))
    }
}
