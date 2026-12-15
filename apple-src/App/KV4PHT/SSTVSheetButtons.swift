import SwiftUI

extension View {
    /// The buttons of a template sheet (ADR-0083). On the Mac they stand in one row at the bottom: Cancel, Save as New
    /// Template, Save Changes and Send; a toolbar of a sheet there shows only one button on each side. On iPhone and
    /// iPad, Cancel and Send are in the bar at the top and the save buttons in a bar at the bottom. `saving` is `nil`
    /// where the sheet cannot keep templates.
    func sstvSheetButtons(
        saving: SSTVSaving?,
        @ViewBuilder cancel: () -> some View,
        @ViewBuilder send: () -> some View
    ) -> some View {
        #if os(macOS)
            let cancel = cancel()
            let send = send()
            return safeAreaInset(edge: .bottom, spacing: 0) {
                VStack(spacing: 0) {
                    Divider()
                    HStack {
                        Spacer()
                        cancel.keyboardShortcut(.cancelAction)
                        if let saving { saving.buttons }
                        send.keyboardShortcut(.defaultAction)
                    }
                    .padding(12)
                }
                .background(.bar)
            }
        #else
            let cancel = cancel()
            let send = send()
            return toolbar {
                ToolbarItem(placement: .cancellationAction) { cancel }
                if let saving {
                    ToolbarItemGroup(placement: .bottomBar) { saving.buttons }
                }
                ToolbarItem(placement: .confirmationAction) { send }
            }
        #endif
    }
}

/// What the save buttons of a template sheet need to know. Saving keeps the template and sends nothing.
@MainActor struct SSTVSaving {
    /// The sheet shows a stored template, whose changes can be kept.
    let isStored: Bool
    let hasChanges: Bool
    /// What is still needed to keep it, if anything.
    let missing: String?
    let save: @MainActor (_ asNew: Bool) -> Void

    @ViewBuilder var buttons: some View {
        Button("Save as New Template") { save(true) }
            .disabled(missing != nil)
            .help(missing ?? "Keep it as a new template.")
        if isStored {
            Button("Save Changes") { save(false) }
                .disabled(missing != nil || !hasChanges)
                .help(missing ?? (hasChanges ? "Keep the changes in this template." : "Nothing has changed."))
        }
    }
}
