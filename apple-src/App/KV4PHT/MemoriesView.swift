import KV4PPersistence
import KV4PProtocol
import KV4PRadio
import SwiftUI

/// The memory list: group filter, tune on click, scan, add, edit and delete.
struct MemoriesView: View {
    @Bindable var model: RadioViewModel
    @State private var editing: ChannelMemory?
    @State private var deleting: [ChannelMemory]?
    @Environment(\.dynamicTypeSize) private var textSize
    #if os(iOS)
        @Environment(\.horizontalSizeClass) private var sizeClass
        @Environment(\.verticalBarEdge) private var barEdge
    #endif

    /// On the short outer screen of a foldable iPhone, the controls scroll with the memories: with the accessibility
    /// text sizes they leave no room between the header and PTT. With every text size, so that they stay the same
    /// elements while it changes, which the accessibility audit checks.
    private var scrollsWithList: Bool {
        #if os(iOS)
            sizeClass == .compact && barEdge != nil
        #else
            false
        #endif
    }

    /// The note is short with the other text sizes, and stays in sight below the list.
    private var noteScrollsWithList: Bool { scrollsWithList && textSize.isAccessibilitySize }

    var body: some View {
        VStack(spacing: 0) {
            if !scrollsWithList { controls }
            list
            if !noteScrollsWithList { hiddenNote }
        }
        .sheet(item: $editing) { memory in
            NavigationStack {
                MemoryForm(model: model, memory: memory) { saved in
                    Task { await model.save(saved) }
                }
            }
        }
        .confirmsDeletion(of: $deleting, model: model)
    }

    @ViewBuilder private var hiddenNote: some View {
        if let hidden = model.hiddenMemoriesText {
            Text(hidden)
                .font(.footnote)
                .fixedSize(horizontal: false, vertical: true)
                .foregroundStyle(Color.strongSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal)
                .padding(.vertical, 8)
        }
    }

    /// A row of the list that is no memory.
    private func plainRow(_ content: some View) -> some View {
        Section {
            content
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
                .selectionDisabled()
        }
    }

    /// The group shown and what acts on the memories, above the list; in two rows with the accessibility text sizes.
    private var controls: some View {
        Group {
            if textSize.isAccessibilitySize {
                VStack(alignment: .leading) {
                    groupChoice
                    HStack {
                        Spacer()
                        actions
                    }
                }
            } else {
                HStack {
                    groupChoice
                    Spacer()
                    actions
                }
            }
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }

    private var groupChoice: some View {
        HStack {
            Text("Group")
            Picker("Group", selection: $model.selectedGroup) {
                Text("All").tag(String?.none)
                ForEach(model.groupChoices, id: \.self) { Text($0).tag(String?.some($0)) }
            }
            .labelsHidden()
            .fixedSize()
            // In a row of the list, the choice would be a grey that is hard to read.
            .tint(scrollsWithList ? Color.strongAccent : nil)
        }
    }

    @ViewBuilder private var actions: some View {
        Button(model.isScanning ? "Stop scan" : "Scan") {
            Task { await model.toggleScan() }
        }
        .capsuleButton(isActive: model.isScanning)
        .disabled(!model.isReady || model.visibleMemories.isEmpty)
        .help(ControlHelp.scan)
        Button("Add memory", systemImage: "plus") {
            editing = model.draftMemory(group: model.selectedGroup ?? "")
        }
        .labelStyle(.iconOnly)
        .capsuleButton()
    }

    private var list: some View {
        List(selection: Binding(get: { model.activeMemoryId }, set: { id in tune(id) })) {
            if scrollsWithList { plainRow(controls) }
            Section {
                ForEach(model.visibleMemories) { memory in
                    HStack {
                        HStack {
                            MemoryKindSymbol(kind: memory.kind)
                            VStack(alignment: .leading) {
                                Text(memory.name)
                                Text(model.shown(memory.frequency) + " MHz").font(.caption)
                                    .foregroundStyle(Color.strongSecondary)
                                if !memory.comment.isEmpty, !textSize.isAccessibilitySize {
                                    Text(memory.comment).font(.caption).lineLimit(1)
                                        .foregroundStyle(Color.strongSecondary)
                                }
                            }
                        }
                        // One element to tap and to read, with the kind and the active one marked.
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(model.spokenRow(memory, withComment: !textSize.isAccessibilitySize))
                        .accessibilityAddTraits(.isStaticText)
                        .accessibilityAddTraits(memory.id == model.activeMemoryId ? .isSelected : [])
                        Spacer()
                        #if os(iOS)
                            // iOS lists select only in edit mode: a tap tunes, a checkmark marks the active memory.
                            if memory.id == model.activeMemoryId {
                                Image(systemName: "checkmark").foregroundStyle(.tint)
                            }
                        #endif
                        Menu {
                            actions(memory)
                        } label: {
                            Image(systemName: "ellipsis.circle")
                                .font(.title2)
                                .frame(minWidth: 44, minHeight: 44)
                                .contentShape(.rect)
                        }
                        .menuIndicator(.hidden)
                        .buttonStyle(.borderless)
                        .accessibilityLabel("Actions for \(memory.name)")
                    }
                    .tag(memory.id)
                    #if os(iOS)
                        .contentShape(.rect)
                        .onTapGesture { tune(memory.id) }
                    #endif
                    .contextMenu { actions(memory) }
                    .swipeActions {
                        Button("Delete", role: .destructive) { deleting = [memory] }
                        Button("Edit…") { editing = memory }
                    }
                }
            }
            if noteScrollsWithList, model.hiddenMemoriesText != nil { plainRow(hiddenNote) }
        }
        .macName("Memories")
    }

    @ViewBuilder private func actions(_ memory: ChannelMemory) -> some View {
        Button("Edit…") { editing = memory }
        Button("Delete", role: .destructive) { deleting = [memory] }
    }

    private func tune(_ id: Int32?) {
        guard let memory = model.memories.first(where: { $0.id == id }) else { return }
        Task { await model.tune(to: memory) }
    }
}
