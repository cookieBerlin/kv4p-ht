import CoreGraphics
import Foundation
import KV4PPersistence
import KV4PSSTV

/// An image to send as the editor shows it: for once, or of a template (ADR-0083).
public struct SSTVDraft: Equatable, Sendable {
    /// The template it comes from; `nil` until it is saved as one.
    public var templateId: String?
    public var name = ""
    public var mode = SSTVEncoder.Mode.robot36
    public var layout = SSTVLayout.standard
    /// What a template keeps of the photo.
    public private(set) var image: Data?
    /// The photo, upright.
    public private(set) var source: CGImage?
    /// The received image to show in the frame of the layout; a template does not keep it.
    public var received: CGImage?

    public init() {}

    /// `nil` for a series, or an image that cannot be read.
    public init?(_ template: SSTVTemplate) {
        guard let picture = template.picture, let source = SSTVPicture.image(from: picture.image) else { return nil }
        templateId = template.id
        name = template.name
        mode = picture.mode
        layout = picture.layout
        image = picture.image
        self.source = source
    }

    /// Another photo, of which the whole is shown as far as it fits; the texts stay.
    public mutating func use(_ photo: CGImage) {
        image = SSTVPicture.jpeg(of: photo)
        source = photo
        layout.zoom = 1
        layout.centreX = 0.5
        layout.centreY = 0.5
    }

    /// The template to save, a new one without `templateId`; `nil` without a photo or a name.
    public var template: SSTVTemplate? {
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let image, !name.isEmpty else { return nil }
        let picture = SSTVTemplate.Picture(mode: mode, layout: layout, image: image)
        return SSTVTemplate(id: templateId ?? UUID().uuidString, name: name, content: .picture(picture))
    }

    /// The photo is what `image` holds.
    public static func == (one: SSTVDraft, other: SSTVDraft) -> Bool {
        one.templateId == other.templateId && one.name == other.name && one.mode == other.mode
            && one.layout == other.layout && one.image == other.image
    }
}

extension GeoPoint {
    /// The Maidenhead locator with six characters, such as JO62qm.
    public var locator: String {
        // The very north and east belong to the last field.
        let east = min(max(longitude + 180, 0), 359.9999)
        let north = min(max(latitude + 90, 0), 179.9999)
        let upper = Array("ABCDEFGHIJKLMNOPQR")
        let lower = Array("abcdefghijklmnopqrstuvwx")
        let (column, row) = (east.truncatingRemainder(dividingBy: 2), north.truncatingRemainder(dividingBy: 1))
        return "\(upper[Int(east / 20)])\(upper[Int(north / 10)])"
            + "\(Int(east / 2) % 10)\(Int(north) % 10)"
            + "\(lower[Int(column * 12)])\(lower[Int(row * 24)])"
    }
}
