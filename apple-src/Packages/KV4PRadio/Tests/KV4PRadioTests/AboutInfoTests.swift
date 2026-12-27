import Testing

@testable import KV4PRadio

/// The About window: version, build and the licences of what the app contains.
@Suite("About")
struct AboutInfoTests {
    @Test("version and build come from the bundle")
    func version() {
        let about = AboutInfo(info: ["CFBundleShortVersionString": "0.1", "CFBundleVersion": "7"])
        #expect(about.version == "Version 0.1 (7)")
        #expect(AboutInfo(info: [:]).version == "Version unknown")
        #expect(AboutInfo(info: ["CFBundleShortVersionString": "0.1"]).version == "Version 0.1")
    }

    @Test("a release build also shows its commit")
    func commit() {
        let info = ["CFBundleShortVersionString": "2.0.0", "CFBundleVersion": "20261102.1200", "KV4PCommit": "abc1234"]
        #expect(AboutInfo(info: info).version == "Version 2.0.0 (20261102.1200, abc1234)")
        #expect(
            AboutInfo(info: ["CFBundleShortVersionString": "2.0.0", "CFBundleVersion": "7", "KV4PCommit": ""]).version
                == "Version 2.0.0 (7)"
        )
        #expect(
            AboutInfo(info: ["CFBundleShortVersionString": "2.0.0", "KV4PCommit": "abc1234"]).version
                == "Version 2.0.0 (abc1234)"
        )
    }

    @Test("the data the app uses names its source and licence")
    func dataSources() {
        let sources = AboutInfo.dataSources
        #expect(sources.map(\.licence) == ["CC BY-SA 4.0", "CC BY-SA 2.0"])
        #expect(sources.allSatisfy { $0.address.hasPrefix("https://github.com/") })
        #expect(Set(sources.map(\.id)).count == sources.count)
    }

    @Test("the About window names the app, the radio it is for and its developer")
    func developer() {
        #expect(AboutInfo.appName == "Pocket Ham")
        #expect(AboutInfo.developer == "DB3AC Angelo Cuccato")
        #expect(AboutInfo.byline == "An app for the kv4p HT by DB3AC Angelo Cuccato")
    }

    @Test("the app's licence names where its source code is, when the build knows it")
    func sourceCode() {
        let links = ProjectLinks(source: "https://github.com/example/kv4p-ht")
        #expect(
            AboutInfo(info: [:], links: links).components.first?.note
                == "© 2026 DB3AC Angelo Cuccato · Source code: https://github.com/example/kv4p-ht"
        )
        #expect(AboutInfo(info: [:]).components.first?.note == "© 2026 DB3AC Angelo Cuccato")
    }

    @Test("the components name their licences; bundled licence texts are named once")
    func components() {
        let components = AboutInfo(info: [:]).components
        #expect(components.first?.name == "Pocket Ham")
        #expect(components.first?.licence == .gpl3)
        #expect(components.contains { $0.name == "Codec2 1.2.0" && $0.licence == .lgpl21 })
        #expect(components.contains { $0.name.hasPrefix("esptool flasher stub") && $0.licence == .gpl2OrLater })
        #expect(Set(components.map(\.id)).count == components.count)
        #expect(AboutInfo.Licence.gpl3.textFile == "LICENSE")
        #expect(AboutInfo.Licence.lgpl21.textFile == "COPYING-codec2")
        #expect(AboutInfo.Licence.gpl2OrLater.textFile == "LICENSE")  // GPL-2.0 or later, used under GPL-3.0
        #expect(AboutInfo.Licence.allCases.allSatisfy { !$0.title.isEmpty })
    }
}
