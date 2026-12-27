import Foundation
import KV4PSimulator
import KV4PTestSupport
import Testing

@testable import KV4PRadio

/// The RepeaterBook search of the import screen (ADR-0091).
@MainActor
@Suite("Radio view model: RepeaterBook search")
struct RadioViewModelRepeaterSearchTests {
    private func model(location: FakeLocation?, scenario: Scenario = .ble) -> RadioViewModel {
        RadioViewModel(
            makeController: { _, rxAudio in
                let clock = ManualClock()
                let transport = SimulatorTransport(simulator: RadioSimulator(scenario: scenario), clock: clock)
                return RadioController(transport: transport, clock: clock, rxAudio: rxAudio)
            },
            serialDevices: { [] },
            location: location
        )
    }

    @Test("a UHF radio searches its band, by place and from here")
    func module() async {
        var scenario = Scenario.ble
        scenario.moduleType = .sa818UHF
        let model = model(location: FakeLocation(), scenario: scenario)
        await model.connect()
        #expect(await RadioViewModelTests.eventually(model) { $0.isReady })
        #expect(model.repeaterBookSearch(near: "Here") == RepeaterBookSearch.url(near: "Here", module: .sa818UHF))
        let url = await model.repeaterBookSearchHere()
        let here = GeoPoint(latitude: 49.058_33, longitude: -72.029_17)
        #expect(url == RepeaterBookSearch.url(around: here, module: .sa818UHF))
    }

    @Test("without a location there is no search from here")
    func unknownLocation() async {
        let location = FakeLocation()
        location.set(nil)
        #expect(await model(location: location).repeaterBookSearchHere() == nil)
        #expect(await model(location: nil).repeaterBookSearchHere() == nil)
    }
}
