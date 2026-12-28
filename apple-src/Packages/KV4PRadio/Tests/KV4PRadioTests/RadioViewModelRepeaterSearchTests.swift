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

    @Test("a search by place gives up the search from here, so that no second page opens")
    func onePage() async {
        let model = model(location: FakeLocation())
        let search = RepeaterBookSearcher()
        var opened: [URL] = []
        search.searchHere(of: model) { opened.append($0) }
        let fromHere = search.locating
        #expect(search.isLocating)
        search.searchPlace(of: model) { opened.append($0) }  // no place yet: nothing to do
        #expect(search.isLocating && opened.isEmpty)
        search.place = "Here"
        search.searchPlace(of: model) { opened.append($0) }
        #expect(!search.isLocating)
        await fromHere?.value
        #expect(opened == [model.repeaterBookSearch(near: "Here")].compactMap(\.self))
    }

    @Test("the search from here opens one page, or says that the location is unknown")
    func fromHere() async {
        let location = FakeLocation()
        let model = model(location: location)
        let search = RepeaterBookSearcher()
        var opened: [URL] = []
        search.searchHere(of: model) { opened.append($0) }
        await search.locating?.value
        #expect(opened.count == 1 && !search.isLocating && !search.isLocationUnknown)
        location.set(nil)
        search.searchHere(of: model) { opened.append($0) }
        await search.locating?.value
        #expect(opened.count == 1 && search.isLocationUnknown)
        search.searchHere(of: model) { opened.append($0) }
        #expect(!search.isLocationUnknown)
        search.stop()
        #expect(!search.isLocating)
    }
}
