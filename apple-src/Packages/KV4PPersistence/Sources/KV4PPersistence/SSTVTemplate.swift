import Foundation
import KV4PSSTV

/// An image prepared to be sent, or a series of them (ADR-0083).
public struct SSTVTemplate: Hashable, Identifiable, Sendable {
    public enum Content: Hashable, Sendable {
        case picture(Picture)
        case series(Series)
    }

    public struct Picture: Hashable, Sendable {
        public var mode: SSTVEncoder.Mode
        public var layout: SSTVLayout
        /// The photo, as `SSTVPicture.jpeg(of:)` makes it.
        public var image: Data

        public init(mode: SSTVEncoder.Mode, layout: SSTVLayout, image: Data) {
            self.mode = mode
            self.layout = layout
            self.image = image
        }
    }

    /// Other templates one after the other. It always ends. A field added later must be optional, as it is stored and
    /// synced.
    public struct Series: Codable, Hashable, Sendable {
        /// In seconds; the shortest lets the radio module cool down.
        public static let pauses = 30...600
        public static let rounds = 1...20

        /// The templates by their ids; one can stand more than once.
        public var steps: [String]
        /// In seconds, between two images.
        public var pause: Int
        public var rounds: Int

        public init(steps: [String] = [], pause: Int = 60, rounds: Int = 1) {
            self.steps = steps
            self.pause = pause
            self.rounds = rounds
        }
    }

    /// The same on every device.
    public var id: String
    public var name: String
    public var content: Content

    public init(id: String = UUID().uuidString, name: String, content: Content) {
        self.id = id
        self.name = name
        self.content = content
    }

    public var picture: Picture? {
        if case .picture(let picture) = content { picture } else { nil }
    }

    public var series: Series? {
        if case .series(let series) = content { series } else { nil }
    }
}

/// Where the templates are kept.
public protocol SSTVTemplateStoring: Sendable {
    /// Another device changed the templates.
    var changes: AsyncStream<Void> { get }
    /// In the order of the user.
    func all() async throws -> [SSTVTemplate]
    /// Replaces the template of the same id, or adds one at the end.
    func save(_ template: SSTVTemplate) async throws
    func delete(id: String) async throws
    /// Templates left out keep their order behind the others.
    func reorder(_ ids: [String]) async throws
}
