import CoreGraphics
import CoreText
import Foundation
import ImageIO
import UniformTypeIdentifiers

/// The image to send (ADR-0063): a photo read upright, cropped to the mode, with texts on it (ADR-0083).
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

    /// An image to keep in a template: no larger than `largestSide`, as JPEG.
    public static func jpeg(of image: CGImage) -> Data? {
        let data = NSMutableData()
        let options: [CFString: Any] = [
            kCGImageDestinationLossyCompressionQuality: 0.85,
            // A smaller one would be scaled up.
            kCGImageDestinationImageMaxPixelSize: min(largestSide, max(image.width, image.height)),
        ]
        guard
            let destination = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil)
        else { return nil }
        CGImageDestinationAddImage(destination, image, options as CFDictionary)
        return CGImageDestinationFinalize(destination) ? data as Data : nil
    }
}

extension SSTVEncoder.Mode {
    /// What stays free between a text and the edges.
    private var margin: Double { Double(height) / 32 }

    /// `source` scaled to fill the mode's size, in the section of `layout`, with its texts as they stand,
    /// and `received`, if any, in its frame.
    public func picture(of source: CGImage, layout: SSTVLayout, received: CGImage? = nil) -> SSTVImage {
        var pixels = [UInt32](repeating: 0, count: width * height)
        pixels.withUnsafeMutableBytes { buffer in
            _ = context(buffer.baseAddress).map { draw(source, layout: layout, received: received, in: $0) }
        }
        return SSTVImage(mode: name, width: width, height: height, pixels: pixels.map { $0 | 0xff00_0000 })
    }

    /// The same for the screen, quick enough to follow a finger.
    public func preview(of source: CGImage, layout: SSTVLayout, received: CGImage? = nil) -> CGImage? {
        context(nil).flatMap { context in
            draw(source, layout: layout, received: received, in: context)
            return context.makeImage()
        }
    }

    private func context(_ data: UnsafeMutableRawPointer?) -> CGContext? {
        CGColorSpace(name: CGColorSpace.sRGB).flatMap { space in
            CGContext(
                data: data,
                width: width,
                height: height,
                bitsPerComponent: 8,
                bytesPerRow: 4 * width,
                space: space,
                bitmapInfo: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
            )
        }
    }

    private func draw(_ source: CGImage, layout: SSTVLayout, received: CGImage?, in context: CGContext) {
        context.interpolationQuality = .high
        var photo = photoFrame(sourceWidth: source.width, sourceHeight: source.height, layout: layout)
        // Core Graphics counts from the bottom.
        photo.origin.y = Double(height) - photo.maxY
        context.draw(source, in: photo)
        if let received, let place = layout.received {
            let part = frame(of: place, showing: received)
            let frame = CGRect(
                x: part.minX * Double(width),
                y: (1 - part.maxY) * Double(height),
                width: part.width * Double(width),
                height: part.height * Double(height)
            )
            context.draw(received, in: frame)
            context.setStrokeColor(CGColor(gray: 1, alpha: 1))
            context.stroke(frame, width: Double(height) / 120)
        }
        for caption in layout.captions where !caption.text.isEmpty {
            draw(caption, in: context)
        }
    }

    /// Where `received` is drawn, in fractions of the image from its top left: smaller where it would be higher than
    /// the image. Without one, a frame of the usual 5 to 4.
    public func frame(of place: SSTVReceivedFrame, showing received: CGImage? = nil) -> CGRect {
        let shape = received.map { Double($0.width) / Double($0.height) } ?? 1.25
        // Width to height in fractions.
        let ratio = shape * Double(height) / Double(width)
        let size = CGSize(width: min(place.width, ratio), height: min(place.width / ratio, 1))
        return CGRect(
            x: min(max(place.x - size.width / 2, 0), 1 - size.width),
            y: min(max(place.y - size.height / 2, 0), 1 - size.height),
            width: size.width,
            height: size.height
        )
    }

    /// `place`, drawn at `frame`, moved by `offset`, as a text is.
    public func moved(_ place: SSTVReceivedFrame, from frame: CGRect, by offset: CGSize) -> SSTVReceivedFrame {
        var moved = place
        moved.x = Self.place(frame.midX + offset.width, extent: frame.width, margin: 0)
        moved.y = Self.place(frame.midY + offset.height, extent: frame.height, margin: 0)
        return moved
    }

    /// Where the whole photo lies, in pixels from the top left, so that the image is its section.
    private func photoFrame(sourceWidth: Int, sourceHeight: Int, layout: SSTVLayout) -> CGRect {
        let (width, height) = (Double(width), Double(height))
        let (sourceWidth, sourceHeight) = (Double(sourceWidth), Double(sourceHeight))
        let scale = max(width / sourceWidth, height / sourceHeight) * max(1, layout.zoom)
        let size = CGSize(width: sourceWidth * scale, height: sourceHeight * scale)
        return CGRect(
            x: min(0, max(width - size.width, width / 2 - layout.centreX * size.width)),
            y: min(0, max(height - size.height, height / 2 - layout.centreY * size.height)),
            width: size.width,
            height: size.height
        )
    }

    /// `layout` with the photo moved by `offset`, in fractions of the image, as far as it still covers the image.
    public func panned(_ layout: SSTVLayout, of source: CGImage, by offset: CGSize) -> SSTVLayout {
        let photo = photoFrame(sourceWidth: source.width, sourceHeight: source.height, layout: layout)
        // From where the photo lies, not from a centre that its edge kept it from reaching.
        var moved = layout
        moved.centreX = (Double(width) * (0.5 - offset.width) - photo.minX) / photo.width
        moved.centreY = (Double(height) * (0.5 - offset.height) - photo.minY) / photo.height
        let kept = photoFrame(sourceWidth: source.width, sourceHeight: source.height, layout: moved)
        moved.centreX = (Double(width) / 2 - kept.minX) / kept.width
        moved.centreY = (Double(height) / 2 - kept.minY) / kept.height
        return moved
    }

    /// The text as it is drawn: made smaller where it would be wider than the image, and kept inside of it.
    private func placed(_ caption: SSTVCaption) -> (line: CTLine, frame: CGRect, descent: Double) {
        let room = Double(width) - 2 * margin
        var size = caption.size * Double(height)
        var line = Self.line(caption, size: size)
        let lineWidth = CTLineGetTypographicBounds(line, nil, nil, nil)
        if lineWidth > room {
            size *= room / lineWidth
            line = Self.line(caption, size: size)
        }
        let font = Self.font(size)
        let descent = CTFontGetDescent(font)
        let extent = CGSize(width: min(lineWidth, room), height: CTFontGetAscent(font) + descent)
        let x = caption.x * Double(width) - extent.width / 2
        let y = caption.y * Double(height) - extent.height / 2
        let frame = CGRect(
            x: max(margin, min(Double(width) - margin - extent.width, x)),
            y: max(margin, min(Double(height) - margin - extent.height, y)),
            width: extent.width,
            height: extent.height
        )
        return (line, frame, descent)
    }

    /// Where `caption` is drawn, in fractions of the image from its top left.
    public func frame(of caption: SSTVCaption) -> CGRect {
        let frame = placed(caption).frame
        let (width, height) = (Double(width), Double(height))
        return CGRect(
            x: frame.minX / width,
            y: frame.minY / height,
            width: frame.width / width,
            height: frame.height / height
        )
    }

    /// `caption`, drawn at `frame`, moved by `offset`. One moved to an edge stays there, however long its text gets.
    public func moved(_ caption: SSTVCaption, from frame: CGRect, by offset: CGSize) -> SSTVCaption {
        var moved = caption
        moved.x = Self.place(frame.midX + offset.width, extent: frame.width, margin: margin / Double(width))
        moved.y = Self.place(frame.midY + offset.height, extent: frame.height, margin: margin / Double(height))
        return moved
    }

    private static func place(_ centre: Double, extent: Double, margin: Double) -> Double {
        if centre - extent / 2 <= margin { return 0 }
        return centre + extent / 2 >= 1 - margin ? 1 : centre
    }

    private func draw(_ caption: SSTVCaption, in context: CGContext) {
        let (line, frame, descent) = placed(caption)
        context.textMatrix = .identity
        context.textPosition = CGPoint(x: frame.minX, y: Double(height) - frame.maxY + descent)
        CTLineDraw(line, context)
    }

    private static func font(_ size: Double) -> CTFont {
        CTFontCreateWithName("Helvetica-Bold" as CFString, size, nil)
    }

    private static func line(_ caption: SSTVCaption, size: Double) -> CTLine {
        let attributes: [NSAttributedString.Key: Any] = [
            NSAttributedString.Key(kCTFontAttributeName as String): font(size),
            NSAttributedString.Key(kCTForegroundColorAttributeName as String): caption.fill,
            NSAttributedString.Key(kCTStrokeColorAttributeName as String): caption.outline,
            // Negative: filled and outlined; in percent of the size.
            NSAttributedString.Key(kCTStrokeWidthAttributeName as String): caption.isOutlined ? -4 : 0,
        ]
        return CTLineCreateWithAttributedString(NSAttributedString(string: caption.text, attributes: attributes))
    }
}
