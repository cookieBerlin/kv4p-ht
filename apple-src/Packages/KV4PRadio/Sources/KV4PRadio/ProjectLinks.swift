import Foundation

/// The repository the app was built from, and the pages there that the app opens (ADR-0089). The build writes its
/// address into the app (`tools/repository-url.sh`); an app without it offers no links to the project.
public struct ProjectLinks: Equatable, Sendable {
    /// The file among the app's resources that holds the address.
    public static let fileName = "RepositoryURL.txt"

    /// Where the source code of this app is published.
    public let source: String

    /// Where problem reports are opened.
    public var newIssue: String { source + "/issues/new" }

    /// Nil unless `source` is `https://host/owner/name`.
    public init?(source: String?) {
        let address = source?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let repository = /https:\/\/[A-Za-z0-9.\-]+\/[A-Za-z0-9_\-]+\/[A-Za-z0-9._\-]+/
        guard address.wholeMatch(of: repository) != nil else { return nil }
        self.source = address
    }

    /// Reads the file the build wrote.
    public init?(file: URL?) {
        self.init(source: file.flatMap { try? String(contentsOf: $0, encoding: .utf8) })
    }
}
