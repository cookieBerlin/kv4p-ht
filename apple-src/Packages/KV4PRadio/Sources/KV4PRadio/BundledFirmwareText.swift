import KV4PFlasher

/// What the user reads before flashing (ADR-0086).
extension BundledFirmware {
    public var title: String { "Firmware \(version)" }

    public var details: String { "SHA-256 \(sha256)" }
}
