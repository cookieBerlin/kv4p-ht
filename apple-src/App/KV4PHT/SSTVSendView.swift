import KV4PRadio
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

/// Sending an SSTV image (ADR-0063, roadmap 6.2b): a photo from the library, on iPhone and iPad also from the camera
/// and on the Mac also from a file, in a mode, with the callsign and a line of text. Without a radio, the image is
/// played as sound (ADR-0082). Sending closes the sheet; the SSTV page shows the progress and stops it.
struct SSTVSendView: View {
    @Bindable var model: RadioViewModel
    @Environment(\.dismiss) private var dismiss
    @State private var photo: PhotosPickerItem?
    @State private var isChoosingFile = false
    @State private var isTakingPhoto = false
    @State private var cannotRead = false

    var body: some View {
        // The button sends where it says, or not at all if the connection changes as it is pressed.
        let route = model.sstvRoute
        NavigationStack {
            Form {
                Section {
                    preview
                    PhotosPicker(selection: $photo, matching: .images) {
                        Label("Choose from Photos…", systemImage: "photo.on.rectangle")
                    }
                    #if os(iOS)
                        if UIImagePickerController.isSourceTypeAvailable(.camera) {
                            Button("Take Photo…", systemImage: "camera") { isTakingPhoto = true }
                        }
                    #else
                        Button("Choose File…", systemImage: "folder") { isChoosingFile = true }
                    #endif
                    if cannotRead {
                        Label("This file is not an image that can be read.", systemImage: "exclamationmark.triangle")
                            .foregroundStyle(Color.strongSecondary)
                    }
                } header: {
                    Text("Image").foregroundStyle(Color.strongSecondary)
                } footer: {
                    Text("The image is cropped to the mode.")
                        .foregroundStyle(Color.strongSecondary)
                }
                Section {
                    if !model.callsign.isEmpty {
                        Toggle("Write my callsign", isOn: $model.sstvWritesCallsign)
                    }
                    Picker("Mode", selection: $model.sstvMode) {
                        ForEach(SSTVEncoder.Mode.allCases, id: \.self) { Text($0.label) }
                    }
                    TextField("Text", text: $model.sstvText, prompt: Text("Optional, such as CQ or a report"))
                        .accessibilityIdentifier("sstv-text")
                } footer: {
                    if route == .speaker {
                        Text(
                            "No radio is connected, so the image is played as sound, for a device nearby to receive. "
                                + "Turn the volume up."
                        )
                        .foregroundStyle(Color.strongSecondary)
                    } else if let blocked = model.sstvSendBlockedText {
                        Text(blocked).foregroundStyle(Color.strongSecondary)
                    } else if !model.sstvWritesCallsign {
                        Text("Send your callsign with every image: turn this off only if the image shows it already.")
                            .foregroundStyle(Color.strongSecondary)
                    }
                }
            }
            .formStyle(.grouped)
            .navigationTitle("Send SSTV Image")
            #if os(iOS)
                .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(route == .speaker ? "Play" : "Send") {
                        Task { await model.sendSSTV(over: route) }
                        dismiss()
                    }
                    .disabled(!model.canSendSSTV || model.sstvSource == nil)
                }
            }
        }
        #if os(macOS)
            .frame(minWidth: 460, minHeight: 560)
        #endif
        .task(id: photo) {
            guard let photo, let data = try? await photo.loadTransferable(type: Data.self) else { return }
            read(data)
        }
        .fileImporter(isPresented: $isChoosingFile, allowedContentTypes: [.image]) { result in
            guard case .success(let url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            read(try? Data(contentsOf: url))
        }
        #if os(iOS)
            .fullScreenCover(isPresented: $isTakingPhoto) {
                CameraPicker { read($0) }.ignoresSafeArea()
            }
        #endif
    }

    @ViewBuilder private var preview: some View {
        if let image = model.sstvPicture?.cgImage {
            Image(decorative: image, scale: 1)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(maxWidth: .infinity)
                .accessibilityLabel("The image to send")
        } else {
            ContentUnavailableView(
                "No image chosen",
                systemImage: "photo",
                description: Text("Choose a photo to send as an SSTV image.").foregroundStyle(Color.strongSecondary)
            )
        }
    }

    private func read(_ data: Data?) {
        let image = data.flatMap { SSTVPicture.image(from: $0) }
        cannotRead = image == nil
        if let image { model.sstvSource = image }
    }
}

extension SSTVEncoder.Mode {
    /// The name and how long it takes, such as "Martin 1, 114 s".
    var label: String { "\(name), \(Self.seconds[self, default: 0]) s" }

    private static let seconds = Dictionary(
        uniqueKeysWithValues: allCases.map { ($0, Int(SSTVEncoder(mode: $0).seconds.rounded())) }
    )
}

#if os(iOS)
    /// The system's camera; hands over the photo as JPEG, which keeps how it is to be turned.
    private struct CameraPicker: UIViewControllerRepresentable {
        let taken: (Data?) -> Void
        @Environment(\.dismiss) private var dismiss

        func makeUIViewController(context: Context) -> UIImagePickerController {
            let picker = UIImagePickerController()
            picker.sourceType = .camera
            picker.delegate = context.coordinator
            return picker
        }

        func updateUIViewController(_ picker: UIImagePickerController, context: Context) {}

        func makeCoordinator() -> Coordinator { Coordinator(self) }

        final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
            let parent: CameraPicker

            init(_ parent: CameraPicker) { self.parent = parent }

            func imagePickerController(
                _ picker: UIImagePickerController,
                didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
            ) {
                let image = info[.originalImage] as? UIImage
                parent.taken(image?.jpegData(compressionQuality: 0.9))
                parent.dismiss()
            }

            func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
                parent.dismiss()
            }
        }
    }
#endif
