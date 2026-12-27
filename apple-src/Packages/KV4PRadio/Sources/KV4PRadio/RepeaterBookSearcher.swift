import Foundation
import Observation

/// The search of the import screen: one at a time, so that no second page opens later (ADR-0091).
@MainActor
@Observable
public final class RepeaterBookSearcher {
    public var place = ""
    public private(set) var isLocationUnknown = false
    public var isLocating: Bool { locating != nil }
    private(set) var locating: Task<Void, Never>?

    public init() {}

    /// Opens the search around `place`, if it names one, and gives up a search from here.
    public func searchPlace(of model: RadioViewModel, open: (URL) -> Void) {
        guard let url = model.repeaterBookSearch(near: place) else { return }
        stop()
        isLocationUnknown = false
        open(url)
    }

    /// Opens the search around the device, once its location is known.
    public func searchHere(of model: RadioViewModel, open: @escaping @MainActor (URL) -> Void) {
        stop()
        isLocationUnknown = false
        locating = Task {
            let url = await model.repeaterBookSearchHere()
            guard !Task.isCancelled else { return }
            locating = nil
            if let url {
                open(url)
            } else {
                isLocationUnknown = true
            }
        }
    }

    public func stop() {
        locating?.cancel()
        locating = nil
    }
}
