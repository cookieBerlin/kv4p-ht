import Foundation
import Observation

/// Sends the images of a series one after the other (ADR-0083). It always ends: after the last image, by `stop()`, or
/// when one cannot go out.
@MainActor
@Observable
public final class SSTVSeriesRunner {
    public enum Phase: Equatable, Sendable {
        case sending
        /// So many seconds until the next image.
        case pausing(Int)
        /// For the frequency to become free.
        case waiting
    }

    public struct Run: Equatable, Sendable {
        fileprivate let id: UUID
        public let name: String
        /// The image it is at, from 1, or the next one while it pauses.
        public fileprivate(set) var number = 1
        public let count: Int
        public fileprivate(set) var phase = Phase.sending

        fileprivate init(name: String, count: Int) {
            id = UUID()
            self.name = name
            self.count = count
        }
    }

    /// What a run needs of the radio.
    struct Actions {
        /// Sends the template of this id; `true` if all of it went out.
        let send: (String) async -> Bool
        let isFree: () -> Bool
        /// The series can still go the way it started.
        let canGoOn: () -> Bool
    }

    /// In seconds: how long the frequency must be free, so that a pause between two overs is none.
    static let quiet = 3
    /// In seconds: how long it waits for that.
    static let longestWait = 300

    public private(set) var run: Run?
    /// Why the last series ended early.
    public private(set) var problem: String?
    /// Replaced by tests.
    var clock: any Clock<Duration> = ContinuousClock()

    /// Sends the templates `ids` in their order with `pause` seconds between them, and returns at the end.
    func start(_ name: String, ids: [String], pause: Int, actions: Actions) async {
        guard run == nil, !ids.isEmpty else { return }
        problem = nil
        let new = Run(name: name, count: ids.count)
        run = new
        for (index, id) in ids.enumerated() {
            if index > 0 {
                run?.number = index + 1
                guard await wait(pause, of: new, actions) else { return }
            }
            run?.phase = .sending
            let wasSent = await actions.send(id)
            guard run?.id == new.id else { return }
            guard wasSent else { return end("An image did not go out, so the series ended.") }
        }
        run = nil
    }

    func stop() {
        run = nil
    }

    /// Passes the pause and waits for a free frequency; `false` if the series has ended meanwhile.
    private func wait(_ pause: Int, of current: Run, _ actions: Actions) async -> Bool {
        var free = 0
        for second in 0..<(pause + Self.longestWait) {
            free = actions.isFree() ? free + 1 : 0
            if second >= pause, free > Self.quiet { return true }
            run?.phase = second < pause ? .pausing(pause - second) : .waiting
            try? await clock.sleep(for: .seconds(1))
            guard run?.id == current.id else { return false }
            guard actions.canGoOn() else {
                end("The connection changed, so the series ended.")
                return false
            }
        }
        end("The frequency was not free for 5 minutes, so the series ended.")
        return false
    }

    private func end(_ text: String) {
        run = nil
        problem = text
    }
}
