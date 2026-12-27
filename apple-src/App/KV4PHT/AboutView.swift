import KV4PRadio
import SwiftUI

/// The About window: version, build, the firmware the app ships and the licences.
struct AboutView: View {
    private let about = AboutInfo(info: Bundle.main.infoDictionary ?? [:], links: .ofThisApp)
    @State private var shown: LicenceFile?
    @State private var isShowingWhatsNew = false

    var body: some View {
        Form {
            Section {
                VStack(spacing: 6) {
                    Image(systemName: "dot.radiowaves.left.and.right").font(.system(size: 40))
                    Text(AboutInfo.appName).font(.title)
                    Text(AboutInfo.byline).foregroundStyle(Color.strongSecondary)
                    Text(about.version)
                    if let links = ProjectLinks.ofThisApp, let url = URL(string: links.source) {
                        Link("Source code", destination: url)
                    }
                }
                .frame(maxWidth: .infinity)
                Button("What's New") { isShowingWhatsNew = true }
                    .accessibilityIdentifier("about-whats-new")
                    .frame(maxWidth: .infinity)
            }
            Section {
                ForEach(AboutInfo.dataSources) { source in
                    if let url = URL(string: source.address) {
                        Link(destination: url) {
                            LabeledContent(source.name) {
                                Text(source.licence).foregroundStyle(Color.strongSecondary)
                            }
                        }
                    }
                }
            } header: {
                Text("Data").foregroundStyle(Color.strongSecondary)
            }
            Section {
                ForEach(about.components) { component in
                    LabeledContent {
                        Button(component.licence.title) { shown = LicenceFile(name: component.licence.textFile) }
                            .buttonStyle(.borderless)
                    } label: {
                        Text(component.name)
                        Text(component.note).foregroundStyle(Color.strongSecondary)
                    }
                }
            } header: {
                Text("Licences").foregroundStyle(Color.strongSecondary)
            }
        }
        .formStyle(.grouped)
        #if os(macOS)
            .frame(minWidth: 480, minHeight: 560)
        #else
            .navigationTitle("About")
        #endif
        .sheet(item: $shown) { LicenceText(file: $0) }
        .sheet(isPresented: $isShowingWhatsNew) { WhatsNewView() }
    }
}

/// A licence text in the app bundle.
private struct LicenceFile: Identifiable {
    let name: String
    var id: String { name }
}

private struct LicenceText: View {
    let file: LicenceFile
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .trailing) {
            ScrollView {
                Text(text).font(.system(.caption, design: .monospaced)).textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            Button("Done") { dismiss() }.keyboardShortcut(.defaultAction)
        }
        .padding()
        #if os(macOS)
            .frame(minWidth: 600, minHeight: 500)
        #endif
    }

    private var text: String {
        Bundle.main.url(forResource: file.name, withExtension: nil)
            .flatMap { try? String(contentsOf: $0, encoding: .utf8) } ?? "The licence text is missing."
    }
}

extension ProjectLinks {
    /// The repository this app was built from, which the build writes into its resources (ADR-0089).
    static let ofThisApp = ProjectLinks(file: Bundle.main.url(forResource: fileName, withExtension: nil))
}
