import CoreGraphics
import Foundation

/// What the app writes in place of a token such as `{call}` as an image goes out (ADR-0083).
public enum SSTVPlaceholder: String, CaseIterable, Sendable {
    case call, date, time, freq, locator

    public var token: String { "{\(rawValue)}" }
}

/// A line of text on an image to send. Its places and sizes are fractions of the image, so that it fits every mode.
public struct SSTVCaption: Codable, Hashable, Identifiable, Sendable {
    public static let textLimit = 60
    public static let sizes = 0.05...0.4

    public var id: UUID
    /// One line, which can hold tokens of `SSTVPlaceholder`.
    public var text: String
    /// The centre of the text, from the left and from the top; the text is kept inside the image.
    public var x: Double
    public var y: Double
    /// The size of the font.
    public var size: Double
    /// 0xRRGGBB.
    public var colour: UInt32
    /// With an outline, black or white, whichever the colour stands out from.
    public var isOutlined: Bool

    public init(
        id: UUID = UUID(),
        text: String,
        x: Double = 0.5,
        y: Double = 0.5,
        size: Double = 0.1,
        colour: UInt32 = 0xffffff,
        isOutlined: Bool = true
    ) {
        self.id = id
        self.text = text
        self.x = x
        self.y = y
        self.size = size
        self.colour = colour
        self.isOutlined = isOutlined
    }

    /// `text` as a caption can hold it: one line of at most `textLimit` characters.
    public static func line(_ text: String) -> String {
        String(text.map { $0.isNewline ? " " : $0 }.prefix(textLimit))
    }

    /// Dark colours get a white outline, light ones a black one.
    var outline: CGColor {
        let (red, green, blue) = channels
        return CGColor(gray: 0.299 * red + 0.587 * green + 0.114 * blue < 0.4 ? 1 : 0, alpha: 1)
    }

    var fill: CGColor {
        let (red, green, blue) = channels
        return CGColor(srgbRed: red, green: green, blue: blue, alpha: 1)
    }

    private var channels: (red: Double, green: Double, blue: Double) {
        let channel = { (shift: UInt32) in Double(colour >> shift & 0xff) / 255 }
        return (channel(16), channel(8), channel(0))
    }
}

/// Where a reply shows the received image (ADR-0083), in fractions of the image as `SSTVCaption`.
public struct SSTVReceivedFrame: Codable, Hashable, Sendable {
    public static let widths = 0.15...0.7

    /// The centre; the frame is kept inside the image.
    public var x: Double
    public var y: Double
    /// The height follows from the received image.
    public var width: Double

    public init(x: Double = 1, y: Double = 0.5, width: Double = 0.35) {
        self.x = x
        self.y = y
        self.width = width
    }
}

/// The section of the photo and the texts on it (ADR-0083). A field added later must be optional: layouts are stored
/// and synced.
public struct SSTVLayout: Codable, Hashable, Sendable {
    public static let zooms = 1.0...5.0
    /// More texts would hardly be readable on an image of 320 pixels.
    public static let captionLimit = 10
    /// Where new texts go, from the bottom up.
    private static let lines = stride(from: 1.0, through: 0, by: -0.125)

    /// 1 fills the image with as much of the photo as fits.
    public var zoom: Double
    /// The place of the photo in the middle of the image, from its left and from its top.
    public var centreX: Double
    public var centreY: Double
    public var captions: [SSTVCaption]
    /// For a template to reply with.
    public var received: SSTVReceivedFrame?

    public init(
        zoom: Double = 1,
        centreX: Double = 0.5,
        centreY: Double = 0.5,
        captions: [SSTVCaption] = [],
        received: SSTVReceivedFrame? = nil
    ) {
        self.zoom = zoom
        self.centreX = centreX
        self.centreY = centreY
        self.captions = captions
        self.received = received
    }

    /// Where every image starts: the callsign at the top left.
    public static var standard: SSTVLayout {
        SSTVLayout(captions: [SSTVCaption(text: SSTVPlaceholder.call.token, x: 0, y: 0, size: 0.14)])
    }

    public var canAddCaption: Bool { captions.count < Self.captionLimit }

    /// Adds an empty text in the middle of the first line from the bottom that no text stands on, or at the bottom if
    /// there is none; returns its id, or nil at the limit.
    @discardableResult
    public mutating func addCaption() -> SSTVCaption.ID? {
        guard canAddCaption else { return nil }
        let free = Self.lines.first { line in !captions.contains { abs($0.y - line) < 0.06 } }
        let caption = SSTVCaption(text: "", y: free ?? 1)
        captions.append(caption)
        return caption.id
    }

    /// The placeholders in the texts.
    public var placeholders: Set<SSTVPlaceholder> {
        Set(
            SSTVPlaceholder.allCases.filter { placeholder in captions.contains { $0.text.contains(placeholder.token) } }
        )
    }

    /// The layout with `values` in place of their tokens, and nothing in place of those without one.
    public func filled(with values: [SSTVPlaceholder: String]) -> SSTVLayout {
        var filled = self
        for index in captions.indices {
            var text = captions[index].text
            for placeholder in SSTVPlaceholder.allCases {
                text = text.replacing(placeholder.token, with: values[placeholder, default: ""])
            }
            filled.captions[index].text = text.trimmingCharacters(in: .whitespaces)
        }
        return filled
    }
}
