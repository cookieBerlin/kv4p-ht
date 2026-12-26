/// Where to update the firmware when the app cannot (iOS has no access to the radio's USB port): a Mac with this app,
/// or the project's web flasher, which writes the firmware this app requires (ADR-0086).
public enum FirmwareHelp {
    public static let manualAddress = AboutInfo.sourceAddress + "/blob/main/docs/apple/manual.md#firmware-updates"
    /// Runs in Chrome or Edge on a computer, over USB.
    public static let webFlasherAddress = "https://kv4p.com/firmware.html"
}
