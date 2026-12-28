import KV4PAudio
import KV4PRadio
import SwiftUI
import UniformTypeIdentifiers

/// The assistant that adds repeaters from a list exported in the browser: file, what it would add, target group.
struct RepeaterImportView: View {
    let model: RadioViewModel
    let list: RepeaterList
    @State private var isChoosingFile = false
    @State private var fileName: String?
    @State private var csv: String?
    @State private var inGroup = true
    @State private var group = ""
    /// Numbers the chosen files, so that the group field starts anew with the name of each.
    @State private var fileNumber = 0
    @State private var cannotRead = false
    @State private var setsAccessTone = true
    @State private var accessTone = ImportAccessTone.standard
    @State private var search = RepeaterBookSearcher()
    @Environment(\.dismiss) private var dismiss

    private var targetGroup: String { inGroup ? group.trimmingCharacters(in: .whitespaces) : "" }
    private var preview: RepeaterImportPreview? {
        csv.flatMap { model.importPreview($0, of: list, group: targetGroup, accessTone: chosenAccessTone) }
    }
    private var chosenAccessTone: ImportAccessTone? { list == .darc && setsAccessTone ? accessTone : nil }
    private var canImport: Bool {
        guard let preview, !preview.memories.isEmpty || !preview.completed.isEmpty else { return false }
        return !inGroup || !targetGroup.isEmpty
    }

    var body: some View {
        Form {
            if list == .repeaterBook {
                RepeaterBookSearchSection(model: model, search: search)
            }
            Section {
                Text(instructions)
                if list == .darc {
                    Text("[Open the DARC repeater lists](https://relaislisten.darc.de)")
                }
                Button("Choose file…", systemImage: "doc") { isChoosingFile = true }
                if let fileName {
                    LabeledContent("File") { Text(fileName).foregroundStyle(Color.strongSecondary) }
                }
                if cannotRead {
                    Text("This file cannot be read.").foregroundStyle(Color.strongRed)
                }
            } header: {
                Text("CSV file").foregroundStyle(Color.strongSecondary)
            }
            if csv != nil {
                Section {
                    if let preview {
                        Toggle("Add to a group", isOn: $inGroup)
                        if inGroup {
                            GroupField(groups: model.groups, group: $group, allowsNone: false).id(fileNumber)
                        }
                        if list == .darc {
                            accessToneChoice
                        }
                        Text(preview.summary)
                    } else {
                        Text(list.notThisList).foregroundStyle(Color.strongRed)
                    }
                } header: {
                    Text("Result").foregroundStyle(Color.strongSecondary)
                }
            }
        }
        .formStyle(.grouped)
        #if os(macOS)
            .frame(minWidth: 460, minHeight: 360)
        #endif
        .navigationTitle(title)
        .onDisappear { search.stop() }
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button("Cancel") { dismiss() }.accessibilityIdentifier("import-cancel")
            }
            // Only with a file: the system greys a disabled button too faintly to read (ADR-0062).
            if csv != nil {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Import") {
                        let csv = csv ?? ""
                        let group = targetGroup
                        let list = list
                        let accessTone = chosenAccessTone
                        Task { await model.importRepeaters(csv, of: list, group: group, accessTone: accessTone) }
                        dismiss()
                    }
                    .disabled(!canImport)
                }
            }
        }
        .fileImporter(isPresented: $isChoosingFile, allowedContentTypes: [.commaSeparatedText, .plainText]) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            csv = (try? Data(contentsOf: url)).map(RepeaterImport.text)
            cannotRead = csv == nil
            fileName = url.lastPathComponent
            group = url.deletingPathExtension().lastPathComponent
            fileNumber += 1
        }
    }

    /// The access tone of the new repeaters, as most German ones need one.
    @ViewBuilder private var accessToneChoice: some View {
        Toggle("Set the access tone", isOn: $setsAccessTone)
        if setsAccessTone {
            Picker("Access tone", selection: $accessTone.hz) {
                ForEach(AccessTone.frequencies, id: \.self) { Text("\($0) Hz") }
            }
            Picker("Tone length", selection: $accessTone.lengthMs) {
                ForEach(AccessTone.lengthsMs, id: \.self) { Text(AccessTone.lengthLabel($0)) }
            }
        }
    }

    private var title: LocalizedStringKey {
        switch list {
        case .repeaterBook: "Import from RepeaterBook"
        case .darc: "Import from DARC"
        }
    }

    private var instructions: LocalizedStringKey {
        switch list {
        case .repeaterBook:
            "On RepeaterBook, sign in, select the open repeaters, export them as a CSV file and choose it here."
        case .darc:
            "Download the CSV export of a repeater list from the DARC repeater lists in your browser, then choose the file."
        }
    }
}

/// The search on RepeaterBook's own page, which opens in the browser (ADR-0091).
private struct RepeaterBookSearchSection: View {
    let model: RadioViewModel
    @Bindable var search: RepeaterBookSearcher
    @Environment(\.openURL) private var openURL

    var body: some View {
        Section {
            Text("RepeaterBook opens in your browser with the FM repeaters on the air within 25 miles (40 km).")
            TextField("City or grid square", text: $search.place)
                .autocorrectionDisabled()
                .submitLabel(.search)
                .onSubmit { searchPlace() }
            Button("Search this place", systemImage: "magnifyingglass") { searchPlace() }
                .disabled(model.repeaterBookSearch(near: search.place) == nil)
            if search.isLocating {
                Button("Stop finding my location", systemImage: "xmark.circle") { search.stop() }
            } else if model.canBeacon {
                Button("Search near me", systemImage: "location") {
                    search.searchHere(of: model) { openURL($0) }
                }
            }
            if model.isDenied(.location) {
                PermissionNotice(permission: .location)
            } else if search.isLocationUnknown {
                Text("Your location is unknown.").foregroundStyle(Color.strongRed)
            }
            if let website = URL(string: "https://www.repeaterbook.com") {
                Link(destination: website) {
                    Text("Data courtesy of RepeaterBook.com.")
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(.rect)
                }
            }
        } header: {
            Text("Find repeaters").foregroundStyle(Color.strongSecondary)
        } footer: {
            Text("Nothing is sent until you search. “Search near me” sends your position, rounded to about 10 km.")
                .foregroundStyle(Color.strongSecondary)
        }
    }

    private func searchPlace() {
        search.searchPlace(of: model) { openURL($0) }
    }
}
