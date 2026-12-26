import Foundation
import KV4PAudio
import KV4PPersistence
import KV4PSSTV
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// SSTV in the view model (ADR-0063): its settings, the received audio and the notifications.
@MainActor
@Suite("Radio view model SSTV")
struct RadioViewModelSSTVTests {
    @MainActor
    final class Setup {
        let store: MemorySettingsStore
        let permissions = FakePermissions()
        let gallery = SSTVReceptionTests.FakeGallery()
        let notifier = SSTVReceptionTests.FakeNotifier()
        let sink = Box<any RXAudioSink>()
        let model: RadioViewModel

        init(_ settings: AppSettings = AppSettings(), notifies: Bool = true) {
            store = MemorySettingsStore(settings)
            let sink = sink
            model = RadioViewModel(
                makeController: { _, rxAudio in
                    sink.value = rxAudio
                    let clock = ManualClock()
                    let transport = SimulatorTransport(simulator: RadioSimulator(scenario: .ble), clock: clock)
                    return RadioController(transport: transport, clock: clock, rxAudio: rxAudio)
                },
                serialDevices: { [] },
                settings: store,
                sstvGallery: gallery,
                sstvNotifier: notifies ? notifier : nil,
                permissions: permissions,
                now: { 1_800_000_000_000 }
            )
        }
    }

    static let image = SSTVReceptionTests.image

    @Test("the settings of SSTV are restored and saved")
    func settings() {
        var stored = AppSettings()
        stored.isSSTVEnabled = false
        stored.notifiesAboutSSTVImages = false
        stored.sstvRetentionDays = 7
        let setup = Setup(stored)
        #expect(!setup.model.sstv.isEnabled && !setup.model.sstv.notifies && setup.model.sstv.retentionDays == 7)
        #expect(!setup.model.sstv.receiver.isEnabled)
        setup.model.sstv.isEnabled = true
        setup.model.sstv.retentionDays = 0
        #expect(setup.store.settings.isSSTVEnabled && setup.store.settings.sstvRetentionDays == 0)
        #expect(AppSettings(data: try? setup.model.settings.encoded()).isSSTVEnabled)
    }

    @Test("the radio's audio reaches the SSTV receiver as well as the player")
    func receivesAudio() async {
        let setup = Setup()
        setup.model.selectedConnection = .simulator
        await setup.model.connect()
        #expect(setup.sink.value is RXAudioTee)
    }

    @Test("a complete image in the background brings a notification with the frequency, once received")
    func notifies() async {
        let setup = Setup()
        setup.model.isAppActive = false
        #expect(!setup.model.sstv.isAppActive())
        setup.model.sstv.handle(.completed(Self.image))
        #expect(setup.notifier.notices.map(\.text) == ["Martin 1"])
        #expect(setup.model.sstv.items.count == 1)
    }

    @Test("connecting and switching notifications on ask for the permission, where the app can notify")
    func asksForNotifications() async {
        var stored = AppSettings()
        stored.notifiesAboutMessages = false
        let setup = Setup(stored)
        setup.model.selectedConnection = .simulator
        await setup.model.connect()
        #expect(setup.permissions.requested == [.notifications])
        setup.model.sstv.notifies = false
        setup.model.sstv.notifies = true
        #expect(setup.permissions.requested == [.notifications, .notifications])
        let without = Setup(stored, notifies: false)
        without.model.selectedConnection = .simulator
        await without.model.connect()
        without.model.sstv.notifies = true
        #expect(without.permissions.requested.isEmpty)
    }

    @Test("a tap on the notification asks for the SSTV page")
    func showsPage() {
        let setup = Setup()
        setup.model.showSSTV()
        #expect(setup.model.sstvRequestCount == 1)
    }
}
