import KV4PAPRS
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// What the simulator makes up stays out of APRS-IS.
@MainActor
@Suite("Simulator and APRS-IS")
struct SimulatorInternetTests {
    private func connected(to connection: RadioViewModel.Connection) async -> RadioViewModelInternetTests.Setup {
        let setup = RadioViewModelInternetTests.Setup()
        setup.model.selectedConnection = connection
        setup.model.callsign = "N0CALL"
        setup.model.isIGateEnabled = true
        setup.model.isInternetFeedEnabled = true
        await setup.model.connect()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReady })
        setup.model.frequencyText = "144.8"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.canTransmit && $0.snapshot.isInSync })
        return setup
    }

    private func hear(_ setup: RadioViewModelInternetTests.Setup, _ text: String) async throws {
        let packet = try APRSParser.parse(tnc2: "N1CALL>APRS,WIDE1-1::N2CALL   :\(text)")
        await setup.simulator.value?.hear(try packet.ax25Frame())
        #expect(
            await RadioViewModelTests.eventually(setup.model) { model in
                model.aprsEvents.contains { $0.body == text }
            }
        )
    }

    @Test("nothing heard or written with the simulator goes to APRS-IS; the feed stays")
    func nothingOut() async throws {
        let setup = await connected(to: .simulator)
        try await hear(setup, "made up")
        setup.model.sendAPRSMessage(to: "N1CALL", text: "practice")
        #expect(setup.link.sent.isEmpty)
        #expect(setup.link.settings.last?.isTransmitEnabled == false)
        #expect(setup.link.settings.last?.isReceiveEnabled == true)
    }

    @Test("a message of the simulator that still waits is not sent with a real radio")
    func nothingLater() async throws {
        let setup = await connected(to: .simulator)
        setup.model.sendAPRSMessage(to: "N1CALL", text: "practice")
        await setup.model.disconnect()
        setup.model.selectedConnection = .bluetooth
        #expect(setup.link.settings.last?.isTransmitEnabled == true)
        #expect(setup.model.aprsEvents.first { $0.body == "practice" }?.deliveryState == .failed)
        await setup.model.connect()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.isReady })
        try await hear(setup, "real")
        #expect(setup.link.sent.map(\.line) == ["N1CALL>APRS,WIDE1-1,qAO,N0CALL::N2CALL   :real"])
    }
}
