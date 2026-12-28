import KV4PRadio
import SwiftUI

@main
struct KV4PHTApp: App {
    @State private var model = Composition.makeViewModel()

    var body: some Scene {
        WindowGroup {
            RootView(model: model)
                .defaultAppStorage(Composition.viewDefaults)
                .preferredColorScheme(demoColorScheme)
        }
        #if os(macOS)
            .defaultSize(width: 900, height: 720)
            .commands {
                CommandGroup(replacing: .appInfo) { AboutCommand() }
                CommandMenu("Radio") { RadioCommands(model: model) }
            }
        #endif
        #if os(macOS)
            Settings { SettingsView(model: model).preferredColorScheme(demoColorScheme) }
            Window("About \(AboutInfo.appName)", id: AboutCommand.window) {
                AboutView().preferredColorScheme(demoColorScheme)
            }
            .windowResizability(.contentSize)
        #endif
    }

    /// Light or dark in the demo mode, for the screenshots; the system's otherwise.
    private var demoColorScheme: ColorScheme? {
        switch Composition.demoAppearance {
        case "light": .light
        case "dark": .dark
        default: nil
        }
    }
}

#if os(macOS)
    /// The connection, the VFOs, up and down, and the keys that transmit, which the menu names so that they can be found (ADR-0075).
    private struct RadioCommands: View {
        let model: RadioViewModel

        var body: some View {
            Button(model.connectionAction.title) { Task { await model.runConnectionAction() } }
                .keyboardShortcut("k")
                .disabled(model.connectionAction == .connect && !model.canStartConnection)
            Divider()
            ForEach(VFO.allCases, id: \.self) { vfo in
                Button(vfo.name) { Task { await model.selectVFO(vfo) } }
                    .keyboardShortcut(vfo == .a ? "1" : "2")
                    .disabled(!model.canSelectVFO)
            }
            Button(model.upLabel) { Task { await model.stepUpDown(1) } }
                .keyboardShortcut(.upArrow, modifiers: [.command, .option])
                .disabled(!model.canStepUpDown)
            Button(model.downLabel) { Task { await model.stepUpDown(-1) } }
                .keyboardShortcut(.downArrow, modifiers: [.command, .option])
                .disabled(!model.canStepUpDown)
            Divider()
            // A menu cannot tell when a key is let go; the window takes these keys itself.
            Button("Push to Talk: Hold Space") {}.disabled(true)
            Button("Access Tone: Hold ⌥ Space") {}.disabled(true)
        }
    }

    /// "About Pocket Ham" in the app menu opens the About window instead of the standard panel.
    private struct AboutCommand: View {
        static let window = "about"
        @Environment(\.openWindow) private var openWindow

        var body: some View {
            Button("About \(AboutInfo.appName)") { openWindow(id: Self.window) }
        }
    }
#endif
