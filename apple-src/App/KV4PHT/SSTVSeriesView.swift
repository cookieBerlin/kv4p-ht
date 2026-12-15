import KV4PPersistence
import KV4PRadio
import SwiftUI

/// A series of SSTV templates (ADR-0083): which, in what order, how often and with what pause.
struct SSTVSeriesView: View {
    let model: RadioViewModel
    private let original: SSTVTemplate
    @State private var name: String
    @State private var series: SSTVTemplate.Series
    @State private var isConfirmingDiscard = false
    @Environment(\.dismiss) private var dismiss

    /// `template` is a series, also a new one that is not stored yet.
    init(model: RadioViewModel, template: SSTVTemplate) {
        self.model = model
        original = template
        _name = State(initialValue: template.name)
        _series = State(initialValue: template.series ?? .init())
    }

    private var hasChanges: Bool { name != original.name || series != original.series }
    private var trimmedName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var pictures: [SSTVTemplate] { model.sstvTemplates.items.filter { $0.picture != nil } }

    var body: some View {
        // The button sends where it says, or not at all if the connection changes as it is pressed.
        let route = model.sstvRoute
        NavigationStack {
            Form {
                imageSection
                timingSection(route: route)
                nameSection
            }
            .formStyle(.grouped)
            .navigationTitle("SSTV Series")
            #if os(iOS)
                .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        if hasChanges { isConfirmingDiscard = true } else { dismiss() }
                    }
                    .confirmationDialog("Discard the changes?", isPresented: $isConfirmingDiscard) {
                        Button("Discard Changes", role: .destructive) { dismiss() }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(route == .speaker ? "Play Series" : "Send Series") {
                        let (series, name) = (series, trimmedName.isEmpty ? "SSTV" : trimmedName)
                        Task { await model.sendSSTV(series, named: name, over: route) }
                        dismiss()
                    }
                    .disabled(!model.canSendSSTV || model.sstvImages(of: series).isEmpty)
                }
            }
        }
        .interactiveDismissDisabled(hasChanges)
        #if os(macOS)
            .frame(minWidth: 460, minHeight: 520)
        #endif
    }

    private var imageSection: some View {
        Section {
            ForEach(Array(series.steps.enumerated()), id: \.offset) { index, id in
                step(index, pictures.first { $0.id == id })
            }
            .onMove { series.steps.move(fromOffsets: $0, toOffset: $1) }
        } header: {
            HStack {
                Text("Images").foregroundStyle(Color.strongSecondary)
                Spacer()
                Menu("Add Image", systemImage: "plus.circle.fill") {
                    ForEach(pictures) { template in
                        Button(template.name) { series.steps.append(template.id) }
                    }
                }
                .labelStyle(.iconOnly)
                .font(.title3)
                .menuIndicator(.hidden)
                .fixedSize()
                .disabled(pictures.isEmpty)
                .help(pictures.isEmpty ? "A series sends templates: make one first." : "Add an image")
                .accessibilityIdentifier("sstv-series-add")
            }
        } footer: {
            Text(
                pictures.isEmpty
                    ? "A series sends templates: make one first."
                    : "Drag an image or use the arrows to change the order. A change of a template also applies here."
            )
            .foregroundStyle(Color.strongSecondary)
        }
    }

    private func step(_ index: Int, _ template: SSTVTemplate?) -> some View {
        HStack {
            Button("Remove Image \(index + 1)", systemImage: "minus.circle.fill", role: .destructive) {
                series.steps.remove(at: index)
            }
            .labelStyle(.iconOnly)
            .foregroundStyle(.red)
            .font(.title3)
            .buttonStyle(.borderless)
            .help("Remove this image from the series")
            if let template {
                SSTVTemplateThumbnail(model: model, template: template).frame(width: 60, height: 48)
                VStack(alignment: .leading) {
                    Text(template.name).accessibilityIdentifier("sstv-series-step-\(index + 1)")
                    Text(template.detail).font(.caption).foregroundStyle(Color.strongSecondary)
                }
            } else {
                Text("Deleted template, left out").foregroundStyle(Color.strongSecondary)
            }
            Spacer()
            Button("Move Image \(index + 1) Up", systemImage: "arrow.up") { series.steps.swapAt(index, index - 1) }
                .disabled(index == 0)
                .help("Send earlier")
            Button("Move Image \(index + 1) Down", systemImage: "arrow.down") { series.steps.swapAt(index, index + 1) }
                .disabled(index == series.steps.count - 1)
                .help("Send later")
        }
        .labelStyle(.iconOnly)
        .buttonStyle(.borderless)
    }

    private func timingSection(route: SSTVRoute) -> some View {
        Section {
            Stepper("Pause: \(series.pause) s", value: $series.pause, in: SSTVTemplate.Series.pauses, step: 10)
            Stepper("Rounds: \(series.rounds)", value: $series.rounds, in: SSTVTemplate.Series.rounds)
            let duration = Duration.seconds(model.sstvSeconds(of: series))
            LabeledContent("Duration", value: duration.formatted(.units(allowed: [.hours, .minutes, .seconds])))
        } footer: {
            VStack(alignment: .leading, spacing: 4) {
                Text(
                    "The pause lets the radio cool down. After it, the next image waits until the frequency is free. "
                        + "Stay with the radio while a series runs."
                )
                if route == .speaker {
                    Text("No radio is connected, so the images are played as sound. Keep the app open meanwhile.")
                } else if let blocked = model.sstvSendBlockedText {
                    Text(blocked)
                }
            }
            .foregroundStyle(Color.strongSecondary)
        }
    }

    private var isStored: Bool { model.sstvTemplates.items.contains { $0.id == original.id } }

    /// What is still needed to keep the series, if anything.
    private var missing: String? {
        if series.steps.isEmpty {
            "Add an image to keep the series as a template."
        } else if trimmedName.isEmpty {
            "Give the series a name to keep it as a template."
        } else {
            nil
        }
    }

    private var nameSection: some View {
        Section {
            TextField("Name", text: $name, prompt: Text("Such as Evening"))
                .accessibilityIdentifier("sstv-series-name")
            if isStored {
                Button("Save Changes", systemImage: "square.and.arrow.down") { save() }
                    .disabled(missing != nil || !hasChanges)
            }
            Button("Save as New Template", systemImage: "plus.square.on.square") { save(asNew: true) }
                .disabled(missing != nil)
            if let problem = model.sstvTemplates.problem {
                Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
            }
        } header: {
            Text("Template").foregroundStyle(Color.strongSecondary)
        } footer: {
            Text(missing ?? "A template is kept to be sent later. Sending does not change it.")
                .foregroundStyle(Color.strongSecondary)
        }
    }

    /// The sheet stays open if the series could not be kept, so that nothing is lost.
    private func save(asNew isNew: Bool = false) {
        let template = SSTVTemplate(
            id: isNew ? UUID().uuidString : original.id,
            name: trimmedName,
            content: .series(series)
        )
        Task {
            if await model.sstvTemplates.save(template) { dismiss() }
        }
    }
}

/// The series that is being sent, or why the last one ended early.
struct SSTVSeriesStatus: View {
    let model: RadioViewModel

    var body: some View {
        if let run = model.sstvSeries.run {
            VStack(alignment: .leading, spacing: 6) {
                Label("Series \(run.name): image \(run.number) of \(run.count)", systemImage: "square.stack")
                switch run.phase {
                case .sending: EmptyView()
                case .pausing(let seconds): Text("Next image in \(seconds) s").foregroundStyle(Color.strongSecondary)
                case .waiting: Text("Waiting for a free frequency").foregroundStyle(Color.strongSecondary)
                }
                // While an image goes out, its own button ends the series too.
                if model.sstvOutgoing == nil {
                    Button("Stop Series", systemImage: "stop.fill", role: .destructive) {
                        Task { await model.stopSSTV() }
                    }
                    .buttonStyle(.borderedProminent)
                    .accessibilityIdentifier("sstv-stop-series")
                }
            }
        } else if let problem = model.sstvSeries.problem {
            Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
        }
    }
}
