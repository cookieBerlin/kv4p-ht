import Foundation
import KV4PPersistence

/// What the app shows in its demo mode: a day on air for the screenshots (ADR-0076), and less for the UI tests, which
/// only need every screen filled. Placeholders only.
public enum DemoContent {
    /// All memories, or the small demo's, in the order of the list.
    public static func memories(small: Bool) -> [ChannelMemory] {
        small ? allMemories.filter { !notInSmallDemoMemories.contains($0.name) } : allMemories
    }

    /// All packets, or the small demo's, in the order they come in.
    public static func aprsLines(small: Bool) -> [String] {
        small ? allAPRSLines.filter { !notInSmallDemoAPRSLines.contains($0) } : allAPRSLines
    }

    /// Not in the small demo: a list as long as on a day on air makes each check of a screen take longer than XCTest
    /// allows on a slow machine.
    private static let notInSmallDemoMemories: Set = [
        "Hilltop repeater", "Lake repeater", "Valley repeater", "Simplex 1", "Simplex 2", "Hiking net", "FreeDV",
    ]

    private static let allMemories = [
        // A meeting point, for the frequencies on the map.
        ChannelMemory(name: "Calling channel", frequency: 145.5, latitude: 49.02, longitude: -72.08),
        ChannelMemory(
            name: "Local repeater",
            frequency: 145.6,
            offset: .down,
            txTone: "88.5",
            group: "Repeaters",
            accessToneHz: 1750,
            kind: .repeater,
            comment: "Example repeater",
            latitude: 49.058_33,
            longitude: -72.029_17
        ),
        ChannelMemory(
            name: "Local beacon",
            frequency: 144.49,
            group: "Repeaters",
            kind: .beacon,
            latitude: 49.1,
            longitude: -71.98
        ),
        ChannelMemory(
            name: "Hilltop repeater",
            frequency: 145.725,
            offset: .down,
            txTone: "100.0",
            group: "Repeaters",
            kind: .repeater,
            comment: "Wide coverage",
            latitude: 49.083_33,
            longitude: -71.95
        ),
        ChannelMemory(
            name: "Lake repeater",
            frequency: 145.65,
            offset: .down,
            txTone: "88.5",
            group: "Repeaters",
            kind: .repeater,
            latitude: 48.991_67,
            longitude: -72.116_67
        ),
        ChannelMemory(
            name: "Valley repeater",
            frequency: 145.775,
            offset: .down,
            txTone: "123.0",
            group: "Repeaters",
            kind: .repeater
        ),
        ChannelMemory(name: "Simplex 1", frequency: 145.55, group: "Simplex"),
        ChannelMemory(name: "Simplex 2", frequency: 145.525, group: "Simplex"),
        ChannelMemory(name: "Hiking net", frequency: 145.575, group: "Simplex", comment: "Sundays at 9 am"),
        ChannelMemory(name: "FreeDV", frequency: 145.45, group: "Digital", comment: "FreeDV 2400B"),
        // For 70 cm: the demo radio is one for 2 m, so the list hides it and says so.
        ChannelMemory(name: "Far repeater", frequency: 439.1, offset: .down, offsetKHz: 7600, kind: .repeater),
        ChannelMemory(name: "APRS", frequency: 144.8, group: "Digital"),
    ]

    /// Every kind of packet the list shows, and two chats, one of them unread. Beyond the small demo's, more stations stand
    /// around the memories' repeaters, each at a place of its own, so that the map shows them apart, and the chat is
    /// longer.
    private static let allAPRSLines = [
        "N1CALL>APRS,TCPIP*:=4903.50N/07201.75W>Mobile station",
        "N1CALL>APRS,TCPIP*:;OBJECT   *111111z4902.10N/07204.30W-Test object",
        "N4CALL-13>APRS,TCPIP*:=4900.80N/07203.40W_220/004g005t077r000p000P000h50b09900",
        "N3CALL-9>APRS,WIDE1-1:=4904.20N/07158.90W>On the way home",
        "N5CALL-1>APRS,TCPIP*:!4904.90N/07155.00W#Fill-in digipeater",
        "N6CALL-7>APRS,WIDE1-1:=4901.50N/07206.20W[Hiking the north trail",
        "N7CALL>APRS,TCPIP*:=4905.80N/07157.40W-Home station",
        "N1CALL>APRS,TCPIP*:>On the air",
        "N1CALL>APRS,TCPIP*::N0CALL   :GM OM! QRV on the hilltop rpt tonight?{1",
        "N0CALL>APRS,TCPIP*::N1CALL   :GM! Yes, QRV from 7 pm with the kv4p HT{2",
        "N1CALL>APRS,TCPIP*::N0CALL   :FB, will call you on 145.725. WX looks good{3",
        "N0CALL>APRS,TCPIP*::N1CALL   :TNX, CU on the rpt. 73{4",
        "N1CALL>APRS,TCPIP*::N0CALL   :73 es CUL{5",
        "N2CALL-7>APRS,TCPIP*::N0CALL   :QRV for a QSO on 145.550?{3",
        "N1CALL>APRS,TCPIP*::BLN1CQ   :Net tonight 8 pm on the hilltop rpt",
    ]

    private static let notInSmallDemoAPRSLines: Set = [
        "N3CALL-9>APRS,WIDE1-1:=4904.20N/07158.90W>On the way home",
        "N5CALL-1>APRS,TCPIP*:!4904.90N/07155.00W#Fill-in digipeater",
        "N6CALL-7>APRS,WIDE1-1:=4901.50N/07206.20W[Hiking the north trail",
        "N7CALL>APRS,TCPIP*:=4905.80N/07157.40W-Home station",
        "N1CALL>APRS,TCPIP*::N0CALL   :FB, will call you on 145.725. WX looks good{3",
        "N0CALL>APRS,TCPIP*::N1CALL   :TNX, CU on the rpt. 73{4",
        "N1CALL>APRS,TCPIP*::N0CALL   :73 es CUL{5",
    ]
}

extension RadioViewModel {
    /// Fills the app for the demo mode, with less for the UI tests; a second time adds nothing.
    public func loadDemoContent(small: Bool = false) async {
        guard memories.isEmpty else { return }
        for memory in DemoContent.memories(small: small) {
            await save(memory)
        }
        receiveDemo(DemoContent.aprsLines(small: small))
        for template in DemoContent.sstvTemplates { await sstvTemplates.save(template) }
        sstv.handle(.completed(DemoContent.sstvCard(mode: "PD 120", width: 640, height: 496)))
        sstv.handle(.completed(DemoContent.sstvCard(mode: "Martin 1", width: 320, height: 256)))
        let card = DemoContent.sstvCard(mode: "Robot 36 Color", width: 320, height: 240)
        // As the receiver shows it: the rows to come are black.
        let pixels = card.pixels.prefix(150 * 320) + [UInt32](repeating: 0xff00_0000, count: 90 * 320)
        let underWay = SSTVImage(mode: card.mode, width: 320, height: 240, pixels: Array(pixels))
        sstv.showStill(SSTVProgress(image: underWay, lines: 150))
    }
}

extension DemoContent {
    private static let bars: [UInt32] = [
        0xffff_ffff, 0xffff_ff00, 0xff00_ffff, 0xff00_ff00, 0xffff_00ff, 0xffff_0000, 0xff00_00ff, 0xff00_0000,
    ]

    /// The templates of the demo: two on the test card, and a series of both.
    static var sstvTemplates: [SSTVTemplate] {
        let card = sstvCard(mode: "", width: 640, height: 512).cgImage
        let pictures = [("CQ", "CQ SSTV", SSTVEncoder.Mode.robot36), ("Report", "UR 59 {time}", .martin1)].compactMap {
            (name, text, mode) in
            var draft = SSTVDraft()
            draft.name = name
            draft.mode = mode
            card.map { draft.use($0) }
            draft.layout.captions.append(SSTVCaption(text: text, y: 1, size: 0.15, colour: 0xffff00))
            if name == "Report" { draft.layout.received = SSTVReceivedFrame() }
            return draft.template
        }
        let series = SSTVTemplate.Series(steps: pictures.map(\.id), pause: 60, rounds: 2)
        return pictures + [SSTVTemplate(name: "Evening", content: .series(series))]
    }

    /// A test card for the SSTV page of the demo: colour bars over the top half, a grey ramp below.
    static func sstvCard(mode: String, width: Int, height: Int) -> SSTVImage {
        var pixels: [UInt32] = []
        pixels.reserveCapacity(width * height)
        for y in 0..<height {
            for x in 0..<width {
                if y < height / 2 {
                    pixels.append(bars[x * bars.count / width])
                } else {
                    let grey = UInt32(255 * x / (width - 1))
                    pixels.append(0xff00_0000 | grey << 16 | grey << 8 | grey)
                }
            }
        }
        return SSTVImage(mode: mode, width: width, height: height, pixels: pixels)
    }
}
