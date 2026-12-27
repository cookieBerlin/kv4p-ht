import KV4PAPRS
import KV4PPersistence
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// No automatic APRS transmissions on repeater channels (ADR-0088).
@MainActor
@Suite("APRS on repeater channels")
struct RepeaterAPRSTests {
    typealias Setup = RadioViewModelAPRSTests.Messaging

    private static let repeater = ChannelMemory(id: 1, name: "R", frequency: 145.6, offset: .down, offsetKHz: 600)

    private func connected() async -> Setup {
        let setup = Setup()
        await setup.connect()
        setup.model.callsign = "N0CALL"
        return setup
    }

    private func tuneRepeater(_ setup: Setup) async {
        await setup.model.tune(to: Self.repeater)
        #expect(
            await RadioViewModelTests.eventually(setup.model) {
                $0.snapshot.isInSync && $0.snapshot.desired.freqTx == 145.0
            }
        )
    }

    /// A while in which something would have gone out, if it was due.
    private func settle() async {
        try? await Task.sleep(for: .milliseconds(60))
    }

    @Test("a message is neither acknowledged nor repeated, also not later")
    func dropped() async throws {
        let setup = await connected()
        setup.model.isDigipeatingEnabled = true
        await tuneRepeater(setup)
        try await setup.hear("N1CALL>APRS,WIDE1-1::N0CALL   :hello{7")
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.aprsEvents.count == 1 })
        setup.advance(by: 1_000)
        await settle()
        #expect(await setup.sent.isEmpty)
        setup.model.frequencyText = "145.5"
        await setup.model.applyFrequency()
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.snapshot.isInSync })
        setup.advance(by: 60_000)
        await settle()
        #expect(await setup.sent.isEmpty)
    }

    @Test("what the user writes still goes out, with its retries")
    func userMessages() async throws {
        let setup = await connected()
        await tuneRepeater(setup)
        setup.model.sendAPRSMessage(to: "N1CALL", text: "hi")
        #expect(await eventually { await setup.sent.count == 1 })
        setup.advance(by: 15_000)
        #expect(await eventually { await setup.sent.count == 2 })
    }

    @Test("an acknowledgement that waits is dropped once a repeater is tuned")
    func tunedToRepeater() async throws {
        let setup = await connected()
        try await setup.hear("N1CALL>APRS::N0CALL   :hello{7")
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.aprsEvents.count == 1 })
        await tuneRepeater(setup)
        setup.advance(by: 1_000)
        await settle()
        #expect(await setup.sent.isEmpty)
    }

    @Test("an acknowledgement does not follow to another channel, such as the one heard before")
    func otherChannel() async throws {
        let setup = await connected()
        try await setup.hear("N1CALL>APRS::N0CALL   :hello{7")
        #expect(await RadioViewModelTests.eventually(setup.model) { $0.aprsEvents.count == 1 })
        setup.model.frequencyText = "145.5"
        await setup.model.applyFrequency()
        #expect(
            await RadioViewModelTests.eventually(setup.model) {
                $0.snapshot.isInSync && $0.snapshot.desired.freqTx == 145.5
            }
        )
        setup.advance(by: 1_000)
        await settle()
        #expect(await setup.sent.isEmpty)
    }

    @Test("the APRS indicator says that automatic replies pause")
    func indicator() async {
        let setup = await connected()
        #expect(setup.model.aprsIndicatorText == setup.model.aprsIndicator?.spoken)
        await tuneRepeater(setup)
        #expect(
            setup.model.aprsIndicatorText
                == "APRS beacon and digipeater off. Automatic replies pause on repeater channels."
        )
        setup.model.isAPRSEnabled = false
        #expect(setup.model.aprsIndicatorText == nil)
    }
}
