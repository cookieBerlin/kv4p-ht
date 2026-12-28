/// Whether this build of the app has iCloud (ADR-0083). The sideloaded iOS app is signed without iCloud entitlements,
/// and creating a CloudKit container or using iCloud's key-value store without them crashes or fails, so a build
/// without iCloud must not create anything of it. The build says so in its Info.plist; one that says nothing has it.
public struct ICloudAvailability: Sendable, Equatable {
    /// The Info.plist key, set from the build setting `KV4P_ICLOUD`.
    public static let infoKey = "KV4PICloud"

    public let isAvailable: Bool

    public init(info: [String: Any]?) {
        isAvailable = info?[Self.infoKey] as? String != "NO"
    }

    /// What `make` creates, only in a build with iCloud.
    public func ifAvailable<Value>(_ make: () -> Value) -> Value? {
        isAvailable ? make() : nil
    }

    /// Whether the memories sync: the user wants it and the build can.
    public func syncsMemories(userWants: Bool) -> Bool {
        isAvailable && userWants
    }
}
