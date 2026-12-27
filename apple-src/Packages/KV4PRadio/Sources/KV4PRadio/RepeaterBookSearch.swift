import Foundation
import KV4PProtocol

/// RepeaterBook's public search by radius, opened in the browser with what the app knows filled in. The app asks
/// RepeaterBook for nothing itself: its API is for approved applications only (ADR-0091).
public enum RepeaterBookSearch {
    /// Android's radius (`RepeaterBookApiClient.SEARCH_RADIUS_KM`).
    public static let radiusMiles = 25
    /// What the site's field takes.
    private static let longestPlace = 50

    /// The search around a city or grid square; `nil` for an empty one. `module` of the connected radio.
    public static func url(near place: String, module: RFModuleType?) -> URL? {
        let place = String(place.trimmingCharacters(in: .whitespacesAndNewlines).prefix(longestPlace))
        guard !place.isEmpty else { return nil }
        return url([("inputMode", "location"), ("city", place)], module: module)
    }

    /// The search around a position, rounded to a tenth of a degree (about 10 km); `nil` for no position on Earth.
    public static func url(around point: GeoPoint, module: RFModuleType?) -> URL? {
        // `false` for "nan".
        guard abs(point.latitude) <= 90, abs(point.longitude) <= 180 else { return nil }
        let (latitude, longitude) = (coarse(point.latitude), coarse(point.longitude))
        // 0/0 is what a device without a fix gives.
        guard latitude != "0.0" || longitude != "0.0" else { return nil }
        return url([("inputMode", "coords"), ("lat", latitude), ("long", longitude)], module: module)
    }

    private static func coarse(_ degrees: Double) -> String {
        let text = String(format: "%.1f", locale: Locale(identifier: "en_US_POSIX"), degrees)
        return text == "-0.0" ? "0.0" : text
    }

    /// FM repeaters that are on the air, as Android lists them. The site cannot leave out closed ones.
    private static func url(_ origin: [(String, String)], module: RFModuleType?) -> URL? {
        let modules = module.map { [$0] } ?? RFModuleType.allCases
        let bands = modules.map { ("band[]", $0 == .sa818UHF ? "16" : "4") }
        let parameters =
            [("service", "amateur")] + origin + [("distance", "\(radiusMiles)"), ("Dunit", "m")] + bands
            + [("mode[]", "1"), ("status_id", "1")]
        var components = URLComponents()
        components.scheme = "https"
        components.host = "www.repeaterbook.com"
        components.path = "/search/radius_result.php"
        components.queryItems = parameters.map { URLQueryItem(name: $0.0, value: $0.1) }
        components.percentEncodedQuery = components.percentEncodedQuery?.replacing("+", with: "%2B")
        return components.url
    }
}
