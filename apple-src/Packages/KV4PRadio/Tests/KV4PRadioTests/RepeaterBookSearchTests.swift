import Foundation
import KV4PProtocol
import Testing

@testable import KV4PRadio

/// The search page of RepeaterBook that the browser opens (ADR-0091).
@Suite("RepeaterBook search")
struct RepeaterBookSearchTests {
    private static func values(_ url: URL?, _ name: String) -> [String] {
        let items = url.flatMap { URLComponents(url: $0, resolvingAgainstBaseURL: false)?.queryItems } ?? []
        return items.filter { $0.name == name }.compactMap(\.value)
    }

    @Test("a place: FM repeaters on the air within 25 miles, in both bands without a radio")
    func place() {
        let url = RepeaterBookSearch.url(near: "  Portland, OR ", module: nil)
        #expect(url?.absoluteString.hasPrefix("https://www.repeaterbook.com/search/radius_result.php?") == true)
        #expect(Self.values(url, "service") == ["amateur"])
        #expect(Self.values(url, "inputMode") == ["location"])
        #expect(Self.values(url, "city") == ["Portland, OR"])
        #expect(Self.values(url, "distance") == ["25"])
        #expect(Self.values(url, "Dunit") == ["m"])
        #expect(Self.values(url, "mode[]") == ["1"])
        #expect(Self.values(url, "status_id") == ["1"])
        #expect(Self.values(url, "band[]") == ["4", "16"])
    }

    @Test("only the band of the connected radio")
    func bands() {
        #expect(Self.values(RepeaterBookSearch.url(near: "x", module: .sa818VHF), "band[]") == ["4"])
        #expect(Self.values(RepeaterBookSearch.url(near: "x", module: .sa818UHF), "band[]") == ["16"])
    }

    @Test("an empty place is no search; a long one is cut to what the site takes")
    func length() {
        #expect(RepeaterBookSearch.url(near: " \n ", module: nil) == nil)
        let url = RepeaterBookSearch.url(near: String(repeating: "a", count: 10_000), module: nil)
        #expect(Self.values(url, "city").first?.count == 50)
    }

    @Test("what a place contains stays one value")
    func encoding() {
        let url = RepeaterBookSearch.url(near: "a&band[]=1+b#c", module: .sa818VHF)
        #expect(Self.values(url, "city") == ["a&band[]=1+b#c"])
        #expect(Self.values(url, "band[]") == ["4"])
        #expect(url?.absoluteString.contains("+") == false)  // the site reads "+" as a space
    }

    @Test("a position goes out rounded to a tenth of a degree")
    func position() {
        let url = RepeaterBookSearch.url(around: GeoPoint(latitude: 49.058_33, longitude: -72.029_17), module: nil)
        #expect(Self.values(url, "inputMode") == ["coords"])
        #expect(Self.values(url, "lat") == ["49.1"])
        #expect(Self.values(url, "long") == ["-72.0"])
        #expect(Self.values(url, "city").isEmpty)
    }

    @Test("a position just west of Greenwich has no minus zero")
    func minusZero() {
        let url = RepeaterBookSearch.url(around: GeoPoint(latitude: 51.5, longitude: -0.001), module: nil)
        #expect(Self.values(url, "long") == ["0.0"])
    }

    @Test(
        "a position that is none is no search",
        arguments: [
            (Double.nan, 0.0), (0.0, Double.nan), (0.0, 0.0), (-0.01, 0.02), (Double.infinity, 0.0), (90.1, 0.0),
            (0.0, 180.1), (1e300, 1e300),
        ]
    )
    func brokenPosition(latitude: Double, longitude: Double) {
        #expect(RepeaterBookSearch.url(around: GeoPoint(latitude: latitude, longitude: longitude), module: nil) == nil)
    }
}
