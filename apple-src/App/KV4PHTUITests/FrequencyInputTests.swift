import XCTest

/// − and + go to the previous or next memory, and on a VFO step the frequency by the raster, as do ↑ and ↓ in the field
/// on the Mac (ADR-0064, ADR-0090).
@MainActor
final class FrequencyInputTests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() async throws {
        connectToWindowServer()
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = XCUIApplication.demoArguments
        app.launch()
    }

    func testStepsThroughMemoriesAndByTheRaster() throws {
        let field = app.textFields["frequency"].firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 60), "No frequency field")
        XCTAssertTrue(waitUntilEnabled(field), "The demo radio did not connect")
        #if os(macOS)
            app.closeAbout()
        #endif
        // On a memory, its name stands above the frequency, and up and down go to the memories beside it.
        // Its row begins with its kind; the Mac's list holds the row's text in an element around it.
        let row = "Frequency, Calling channel"
        let memory = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@ OR value CONTAINS %@", row, row)).firstMatch
        XCTAssertTrue(memory.waitForExistence(timeout: 5), "No memory to tune to")
        #if os(macOS)
            memory.click()
        #else
            memory.tap()
        #endif
        XCTAssertEqual(try waitForChange(of: field, to: 145.5), 145.5, accuracy: 0.000_01)
        let top = field.frame.minY
        app.buttons["frequency-up"].firstMatch.press()
        _ = try waitForChange(of: field, from: 145.5)
        app.buttons["frequency-down"].firstMatch.press()
        XCTAssertEqual(try waitForChange(of: field, to: 145.5), 145.5, accuracy: 0.000_01)
        let vfo = app.buttons["vfo-a"].firstMatch
        vfo.press()
        let selected = expectation(for: NSPredicate(format: "isSelected == true"), evaluatedWith: vfo)
        wait(for: [selected], timeout: 5)
        XCTAssertEqual(field.frame.minY, top, accuracy: 0.5, "The frequency moved as the name of the memory went")
        let start = try megahertz(field)
        #if os(macOS)
            field.click()
            field.typeKey(.rightArrow, modifierFlags: .command)
            field.typeKey(.upArrow, modifierFlags: [])
        #else
            app.buttons["frequency-up"].firstMatch.tap()
        #endif
        let up = try waitForChange(of: field, from: start)
        let step = up - start
        XCTAssertTrue(abs(step - 0.0125) < 0.000_01 || abs(step - 0.025) < 0.000_01, "A step of \(step) MHz")
        #if os(macOS)
            field.typeKey(.downArrow, modifierFlags: [])
        #else
            app.buttons["frequency-down"].firstMatch.tap()
        #endif
        XCTAssertEqual(try waitForChange(of: field, from: up), start, accuracy: 0.000_01)
    }

    private func megahertz(_ field: XCUIElement) throws -> Double {
        let text = (field.value as? String ?? "").replacing(",", with: ".")
        return try XCTUnwrap(Double(text), "The field shows \(text)")
    }

    private func waitForChange(of field: XCUIElement, from old: Double) throws -> Double {
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline {
            if let new = try? megahertz(field), abs(new - old) > 0.000_01 { return new }
            Thread.sleep(forTimeInterval: 0.2)
        }
        XCTFail("The frequency stayed at \(old) MHz")
        return old
    }

    private func waitForChange(of field: XCUIElement, to expected: Double) throws -> Double {
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline {
            if let new = try? megahertz(field), abs(new - expected) < 0.000_01 { return new }
            Thread.sleep(forTimeInterval: 0.2)
        }
        return try megahertz(field)
    }

    private func waitUntilEnabled(_ element: XCUIElement) -> Bool {
        let enabled = NSPredicate(format: "isEnabled == true")
        return XCTWaiter.wait(for: [expectation(for: enabled, evaluatedWith: element)], timeout: 60) == .completed
    }
}

extension XCUIElement {
    /// A tap on iPhone and iPad, a click on the Mac.
    fileprivate func press() {
        #if os(macOS)
            click()
        #else
            tap()
        #endif
    }
}
