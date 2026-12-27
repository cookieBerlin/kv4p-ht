import Foundation

/// Where to update the firmware when the app cannot (iOS has no access to the radio's USB port).
public enum FirmwareHelp {
    public static func manualAddress(in links: ProjectLinks) -> String {
        links.source + "/blob/main/docs/apple/manual.md#firmware-updates"
    }

    /// Nil for an app that does not know its repository.
    public static func manualURL(in links: ProjectLinks?) -> URL? {
        links.flatMap { URL(string: manualAddress(in: $0)) }
    }
}
