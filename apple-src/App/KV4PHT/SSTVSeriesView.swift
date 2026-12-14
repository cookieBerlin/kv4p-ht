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
            Menu("Add Image", systemImage: "plus") {
                ForEach(pictures) { template in
                    Button(template.name) { series.steps.append(template.id) }
                }
            }
            .disabled(pictures.isEmpty)
            .accessibilityIdentifier("sstv-series-add")
        } header: {
            Text("Images").foregroundStyle(Color.strongSecondary)
        } footer: {
            Text(
                pictures.isEmpty
                    ? "A series sends templates: make one first."
                    : "A change of a template also applies here."
            )
            .foregroundStyle(Color.strongSecondary)
        }
    }

    private func step(_ index: Int, _ template: SSTVTemplate?) -> some View {
        HStack {
            if let template {
                SSTVTemplateThumbnail(model: model, template: template).frame(width: 60, height: 48)
                VStack(alignment: .leading) {
                    Text(template.name)
                    Text(template.detail).font(.caption).foregroundStyle(Color.strongSecondary)
                }
            } else {
                Text("Deleted template, left out").foregroundStyle(Color.strongSecondary)
            }
            Spacer()
            Menu("Change Image \(index + 1)", systemImage: "ellipsis.circle") {
                if index > 0 {
                    Button("Move Up", systemImage: "arrow.up") { series.steps.swapAt(index, index - 1) }
                }
                if index < series.steps.count - 1 {
                    Button("Move Down", systemImage: "arrow.down") { series.steps.swapAt(index, index + 1) }
                }
                Button("Remove", systemImage: "minus.circle", role: .destructive) { series.steps.remove(at: index) }
            }
            .labelStyle(.iconOnly)
            .fixedSize()
        }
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

    private var nameSection: some View {
        Section {
            TextField("Name", text: $name, prompt: Text("Such as Evening"))
                .accessibilityIdentifier("sstv-series-name")
            Button("Save", systemImage: "square.and.arrow.down") { save() }
                .disabled(trimmedName.isEmpty || series.steps.isEmpty || !hasChanges)
            if let problem = model.sstvTemplates.problem {
                Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(Color.strongSecondary)
            }
        } header: {
            Text("Template").foregroundStyle(Color.strongSecondary)
        }
    }

    /// The sheet stays open if the series could not be kept, so that nothing is lost.
    private func save() {
        let template = SSTVTemplate(id: original.id, name: trimmedName, content: .series(series))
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
