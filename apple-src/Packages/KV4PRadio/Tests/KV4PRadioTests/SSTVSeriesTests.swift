import Foundation
import KV4PPersistence
import KV4PSSTV
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// A series of SSTV images: its order, its pauses and its ends (ADR-0083).
@MainActor
@Suite("SSTV series")
struct SSTVSeriesTests {
    /// A runner whose sending and radio the test decides.
    @MainActor
    final class Setup {
        let clock = ManualClock()
        let runner = SSTVSeriesRunner()
        var sent: [String] = []
        var isFree = true
        var canGoOn = true
        var sends = true

        init() { runner.clock = clock }

        func start(_ ids: [String], pause: Int = 30) -> Task<Void, Never> {
            let actions = SSTVSeriesRunner.Actions(
                send: {
                    self.sent.append($0)
                    return self.sends
                },
                isFree: { self.isFree },
                canGoOn: { self.canGoOn }
            )
            return Task { await runner.start("Evening", ids: ids, pause: pause, actions: actions) }
        }

        func pass(_ seconds: Int) async {
            for _ in 0..<seconds {
                await clock.waitForSleepers(1)
                clock.advance(by: .seconds(1))
            }
        }
    }

    @Test("the images go out in their order with the pause between them, and then it ends")
    func order() async {
        let setup = Setup()
        let task = setup.start(["a", "b", "a"])
        #expect(await eventually { setup.runner.run?.phase == .pausing(30) })
        #expect(setup.sent == ["a"])
        #expect(setup.runner.run?.name == "Evening")
        #expect(setup.runner.run?.number == 2 && setup.runner.run?.count == 3)
        await setup.pass(29)
        #expect(await eventually { setup.runner.run?.phase == .pausing(1) })
        #expect(setup.sent == ["a"])
        await setup.pass(1)
        #expect(await eventually { setup.sent == ["a", "b"] })
        await setup.pass(30)
        await task.value
        #expect(setup.sent == ["a", "b", "a"])
        #expect(setup.runner.run == nil && setup.runner.problem == nil)
    }

    @Test("a busy frequency is waited for, and must stay free for a moment")
    func busy() async {
        let setup = Setup()
        let task = setup.start(["a", "b"])
        #expect(await eventually { setup.runner.run?.phase == .pausing(30) })
        setup.isFree = false
        await setup.pass(40)
        #expect(await eventually { setup.runner.run?.phase == .waiting })
        await setup.clock.waitForSleepers(1)  // it has looked at the frequency for the last time
        setup.isFree = true
        await setup.pass(2)
        #expect(setup.sent == ["a"])
        await setup.pass(2)
        await task.value
        #expect(setup.sent == ["a", "b"])
    }

    @Test("it gives up when the frequency does not become free")
    func neverFree() async {
        let setup = Setup()
        setup.isFree = false
        let task = setup.start(["a", "b"])
        await setup.pass(330)
        await task.value
        #expect(setup.sent == ["a"] && setup.runner.run == nil)
        #expect(setup.runner.problem == "The frequency was not free for 5 minutes, so the series ended.")
    }

    @Test("stop ends it in the pause; another one can start at once and is left alone")
    func stops() async {
        let setup = Setup()
        let first = setup.start(["a", "b"])
        #expect(await eventually { setup.runner.run?.phase == .pausing(30) })
        let refused = setup.start(["x"])
        await refused.value
        setup.runner.stop()
        #expect(setup.runner.run == nil)
        let second = setup.start(["c", "d"])
        #expect(await eventually { setup.sent == ["a", "c"] })
        #expect(await eventually { setup.clock.sleeperCount == 2 })
        setup.clock.advance(by: .seconds(1))
        await first.value
        #expect(setup.runner.run?.count == 2 && setup.runner.problem == nil)
        setup.runner.stop()
        await setup.pass(1)
        await second.value
        #expect(setup.sent == ["a", "c"])
    }

    @Test("an image that does not go out or another connection ends it and says why")
    func fails() async {
        let setup = Setup()
        setup.sends = false
        await setup.start(["a", "b"]).value
        #expect(setup.runner.problem == "An image did not go out, so the series ended.")
        setup.sends = true
        let task = setup.start(["a", "b"])
        #expect(await eventually { setup.runner.run?.phase == .pausing(30) })
        #expect(setup.runner.problem == nil)
        setup.canGoOn = false
        await setup.pass(1)
        await task.value
        #expect(setup.runner.problem == "The connection changed, so the series ended.")
        await setup.start([]).value
        #expect(setup.runner.run == nil)
    }

    // MARK: In the view model

    private static func picture(_ id: String, mode: SSTVEncoder.Mode = .robot36) -> SSTVTemplate? {
        var draft = RadioViewModelSSTVSendTests.draft
        draft.templateId = id
        draft.name = id
        draft.mode = mode
        draft.layout.captions.append(SSTVCaption(text: "{locator}"))
        return draft.template
    }

    @Test("a series plays its templates, without those deleted, and knows how long it takes")
    func plays() async throws {
        let setup = RadioViewModelSSTVAcousticsTests.Setup()
        let model = setup.model
        let clock = ManualClock()
        model.sstvSeries.clock = clock
        for id in ["a", "b"] { await model.sstvTemplates.save(try #require(Self.picture(id))) }
        let series = SSTVTemplate.Series(steps: ["a", "gone", "b"], pause: 1, rounds: 2)
        #expect(model.sstvImages(of: series).map(\.id) == ["a", "b", "a", "b"])
        #expect(abs(model.sstvSeconds(of: series) - 4 * SSTVEncoder(mode: .robot36).seconds - 3) < 0.01)

        let task = Task { await model.sendSSTV(series, named: "S", over: .speaker) }
        #expect(await eventually { setup.output.isPlaying })
        #expect(!model.canSendSSTV)
        _ = setup.output.pull(8000)
        // At least 30 s, whatever the series says.
        #expect(await eventually { model.sstvSeries.run?.phase == .pausing(30) })
        #expect(!model.canSendSSTV)
        await model.sendSSTV(series, named: "T", over: .speaker)
        for _ in 0..<30 {
            await clock.waitForSleepers(1)
            clock.advance(by: .seconds(1))
        }
        #expect(await eventually { setup.output.isPlaying })
        await model.stopSSTV()
        await task.value
        #expect(model.sstvSeries.run == nil && model.sstvSeries.problem == nil && model.canSendSSTV)
    }

    @Test("the frequency is free while nothing is received or sent; an open squelch cannot tell")
    func free() async {
        let setup = RadioViewModelOtherAudioTests.Setup()
        let model = setup.model
        await setup.connected()
        #expect(model.sstvRoute == .radio && model.isFreeForSSTV)
        await setup.signal()
        #expect(!model.isFreeForSSTV)
        model.squelch = 0
        #expect(await RadioViewModelTests.eventually(model) { $0.squelch == 0 && $0.isFreeForSSTV })
        await model.pressPTT()
        #expect(!model.isFreeForSSTV)
        await model.releasePTT()
    }

    @Test("a template deleted meanwhile ends the series; switching the page off does too")
    func ends() async throws {
        let setup = RadioViewModelSSTVAcousticsTests.Setup()
        let model = setup.model
        let template = try #require(Self.picture("a"))
        await model.sstvTemplates.save(template)
        let clock = ManualClock()
        model.sstvSeries.clock = clock
        let series = SSTVTemplate.Series(steps: ["a", "a"])
        let task = Task { await model.sendSSTV(series, named: "S", over: .speaker) }
        #expect(await eventually { setup.output.isPlaying })
        await model.sstvTemplates.delete(template)
        _ = setup.output.pull(8000)
        for _ in 0..<60 {
            await clock.waitForSleepers(1)
            clock.advance(by: .seconds(1))
        }
        await task.value
        #expect(model.sstvSeries.problem == "An image did not go out, so the series ended.")

        await model.sstvTemplates.save(template)
        let next = Task { await model.sendSSTV(series, named: "S", over: .speaker) }
        #expect(await eventually { setup.output.isPlaying })
        model.sstv.isEnabled = false
        await next.value
        #expect(model.sstvSeries.run == nil && !setup.output.isPlaying)
    }
}
