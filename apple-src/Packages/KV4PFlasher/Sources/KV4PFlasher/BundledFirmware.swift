import CryptoKit
import Foundation
import KV4PProtocol

/// The firmware the Mac app writes to the radio: the Android app's, which suits both apps since firmware 19
/// (ADR-0086).
public struct BundledFirmware: Equatable, Sendable {
    public let images: FirmwareImages
    /// Of the app image, in lowercase hexadecimal.
    public let sha256: String

    /// `KV4P.packagedFirmwareVersion`, the only version the app accepts.
    public var version: UInt16 { KV4P.packagedFirmwareVersion }

    public init(images: FirmwareImages) {
        self.images = images
        sha256 = SHA256.hash(data: images.app).map { String(format: "%02x", $0) }.joined()
    }

    /// The firmware in `directory`; `nil` if one of its images is missing.
    public static func bundled(in directory: URL) -> BundledFirmware? {
        FirmwareImages.packaged(in: directory).map(BundledFirmware.init(images:))
    }
}
