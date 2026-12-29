import Foundation
import Testing

@testable import KV4PRadio

@Suite("Links to the repository the app was built from")
struct ProjectLinksTests {
    static let links = ProjectLinks(source: "https://github.com/example/kv4p-ht")

    @Test("the links follow the given repository")
    func addresses() throws {
        let links = try #require(Self.links)
        #expect(links.source == "https://github.com/example/kv4p-ht")
        #expect(links.newIssue == "https://github.com/example/kv4p-ht/issues/new")
        #expect(
            FirmwareHelp.manualAddress(in: links)
                == "https://github.com/example/kv4p-ht/blob/main/docs/apple/manual.md#firmware-updates"
        )
        #expect(FirmwareHelp.manualURL(in: links)?.absoluteString == FirmwareHelp.manualAddress(in: links))
        #expect(FirmwareHelp.manualURL(in: nil) == nil)
    }

    @Test("a line end around the address is no part of it")
    func lineEnd() {
        #expect(ProjectLinks(source: "https://github.com/example/kv4p-ht\n") == Self.links)
    }

    @Test(
        "anything but https://host/owner/name gives no links",
        arguments: [
            nil, "", "github.com/example/kv4p-ht", "http://github.com/example/kv4p-ht",
            "https://user:secret\u{40}github.com/example/kv4p-ht", "https://github.com/example",
            "https://github.com/example/kv4p-ht/extra", "https://github.com/example/kv4p ht",
            "https://github.com/example/\"kv4p-ht", "https://github.com/a/b\nhttps://github.com/c/d",
        ]
    )
    func refused(address: String?) {
        #expect(ProjectLinks(source: address) == nil)
    }

    @Test("the build writes the address into a file of the app")
    func file() throws {
        let file = URL.temporaryDirectory.appending(path: "\(UUID().uuidString).txt")
        try "https://github.com/example/kv4p-ht\n".write(to: file, atomically: true, encoding: .utf8)
        defer { try? FileManager.default.removeItem(at: file) }
        #expect(ProjectLinks(file: file) == Self.links)
        #expect(ProjectLinks(file: nil) == nil)
        #expect(ProjectLinks(file: file.appendingPathExtension("missing")) == nil)
        #expect(ProjectLinks.fileName == "RepositoryURL.txt")
    }
}
