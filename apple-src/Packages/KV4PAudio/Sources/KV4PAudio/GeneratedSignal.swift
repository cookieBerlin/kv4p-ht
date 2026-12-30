import Foundation

/// What the app sends in place of the microphone: the access tone (ADR-0045) and SSTV (ADR-0063).
public enum GeneratedSignal {
    /// Half of full scale, for now: the deviation it causes is for a hardware test to check.
    public static let level = 0.5

    /// `signal`, between -1 and 1, as samples for the radio.
    public static func samples(_ signal: [Float]) -> [Int16] {
        signal.map { Int16(Double($0) * level * Double(Int16.max)) }
    }
}
