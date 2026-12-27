import XCTest

/// The line of the frequency is an instrument: with the largest text, it still fits its column, from the first digit
/// to the step buttons.
@MainActor
final class FrequencyTextSizeTests: XCTestCase {
    func testTheFrequencyFitsWithTheLargestText() throws {
        #if os(macOS)
            throw XCTSkip("The Mac has no larger text for apps")
        #else
            let app = XCUIApplication()
            app.launchArguments =
                XCUIApplication.demoArguments + [
                    "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL",
                ]
            app.launch()
            let field = app.textFields["frequency"].firstMatch
            XCTAssertTrue(field.waitForExistence(timeout: 60), "No frequency field")
            let pushToTalk = app.buttons.matching(NSPredicate(format: "label == 'Push to talk'")).firstMatch
            XCTAssertTrue(pushToTalk.waitForExistence(timeout: 60), "No PTT while connected")
            let up = app.buttons["frequency-up"].firstMatch
            XCTAssertTrue(up.exists, "No button to step up")
            let indicator = app.descendants(matching: .any)["radio-indicator"].firstMatch
            XCTAssertTrue(indicator.exists, "No RX/TX indicator")
            // PTT spans the column within the same margins as the line of the frequency.
            let column = pushToTalk.frame.insetBy(dx: -1, dy: 0)
            XCTAssertGreaterThanOrEqual(field.frame.minX, column.minX, "The frequency is cut off on the left")
            XCTAssertLessThanOrEqual(up.frame.maxX, column.maxX, "The step buttons are cut off on the right")
            XCTAssertLessThanOrEqual(indicator.frame.maxX, column.maxX, "The indicators are cut off on the right")
        #endif
    }
}
