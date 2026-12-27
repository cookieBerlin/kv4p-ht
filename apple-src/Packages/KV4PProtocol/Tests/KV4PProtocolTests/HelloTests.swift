import Testing

@testable import KV4PProtocol

/// The forms of `HELLO`: with the device name (firmware 19) and without it (firmware 17), which Android no longer
/// reads, so no golden vector has it.
@Suite("HELLO")
struct HelloTests {
    static func hello(version: UInt16, name: String?) -> Hello {
        Hello(
            version: FirmwareVersion(
                version: version,
                radioModuleStatus: .found,
                windowSize: 4096,
                moduleType: .sa818VHF,
                minRadioFreq: 134,
                maxRadioFreq: 174,
                features: [.freeDV2400B]
            ),
            deviceState: DeviceState(radio: RadioState(), radioModuleStatus: .found, mode: .stopped),
            name: name
        )
    }

    @Test("firmware 17 sends no name: 43 bytes")
    func withoutName() throws {
        let bytes = Self.hello(version: 17, name: nil).encoded()
        #expect(bytes.count == 43)
        #expect(try Hello(decoding: bytes) == Self.hello(version: 17, name: nil))
    }

    @Test("firmware 19 must name itself, as Android demands")
    func nameRequired() {
        let bytes = Self.hello(version: 19, name: nil).encoded()
        #expect(throws: ProtocolError.invalidLength(expected: 45, actual: 43)) {
            try Hello(decoding: bytes)
        }
    }

    @Test("the name follows its length")
    func name() throws {
        let bytes = Self.hello(version: 19, name: "kv4p-uhf").encoded()
        #expect(bytes.count == 52)
        #expect(bytes[43] == 8)
        #expect(try Hello(decoding: bytes).name == "kv4p-uhf")
    }

    @Test(
        "malformed lengths are rejected",
        arguments: [
            (count: 42, nameLength: 0, expected: 43), (count: 44, nameLength: 0, expected: 45),
            (count: 44, nameLength: 1, expected: 45), (count: 46, nameLength: 1, expected: 45),
            (count: 69, nameLength: 25, expected: 68),
        ]
    )
    func malformed(count: Int, nameLength: UInt8, expected: Int) {
        var bytes = Array(Self.hello(version: 19, name: nil).encoded().prefix(count))
        if count > 43 {
            bytes += [nameLength] + [UInt8](repeating: 0x61, count: count - 44)
        }
        #expect(throws: ProtocolError.invalidLength(expected: expected, actual: count)) {
            try Hello(decoding: bytes)
        }
    }

    @Test("a later firmware may append fields after the name")
    func appended() throws {
        let bytes = Self.hello(version: 20, name: "kv4p").encoded() + [1, 2, 3]
        #expect(try Hello(decoding: bytes).name == "kv4p")
        let current = Self.hello(version: 19, name: "kv4p").encoded() + [1]
        #expect(throws: ProtocolError.invalidLength(expected: 48, actual: 49)) {
            try Hello(decoding: current)
        }
    }

    @Test("a name too long to send is cut to the maximum, as the firmware does")
    func cut() throws {
        let bytes = Self.hello(version: 19, name: String(repeating: "a", count: 30)).encoded()
        #expect(bytes.count == 68)
        #expect(try Hello(decoding: bytes).name == String(repeating: "a", count: 24))
    }
}
