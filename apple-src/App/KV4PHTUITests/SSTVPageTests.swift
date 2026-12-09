import XCTest

/// The SSTV page shows the image under way and the images received, one large to share or delete, and it can be
/// switched off (ADR-0063).
@MainActor
final class SSTVPageTests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() async throws {
        connectToWindowServer()
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = XCUIApplication.demoArguments
        app.launch()
        #if os(macOS)
            app.closeAbout()
        #endif
        XCTAssertTrue(app.waitForStart(), "The app did not start")
    }

    func testThePageShowsTheImageUnderWayAndTheImagesReceived() {
        app.showPage("SSTV")
        let underWay = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH 'Receiving Robot 36 Color'")).firstMatch
        XCTAssertTrue(underWay.waitForExistence(timeout: 10), "No image under way")
        XCTAssertTrue(image("Martin 1").exists, "No Martin 1 image")
        XCTAssertTrue(image("PD 120").exists, "No PD 120 image")
    }

    func testAnImageOpensLargeAndCanBeDeleted() {
        app.showPage("SSTV")
        let martin = image("Martin 1")
        XCTAssertTrue(martin.waitForExistence(timeout: 10), "No Martin 1 image")
        martin.tapOrClick()
        XCTAssertTrue(app.staticTexts["Martin 1"].waitForExistence(timeout: 5), "The image did not open")
        let share = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Share'")).firstMatch
        XCTAssertTrue(share.exists, "No way to share the image")
        let deletes = app.buttons.matching(NSPredicate(format: "label == 'Delete'"))
        deletes.firstMatch.tapOrClick()
        // The question is an alert on a phone, and a sheet on the sheet on the Mac: its button is the second one.
        let confirm = deletes.element(boundBy: 1)
        XCTAssertTrue(confirm.waitForExistence(timeout: 5), "No question before deleting")
        confirm.tapOrClick()
        XCTAssertTrue(martin.waitForNonExistence(timeout: 5), "The image is still there")
        XCTAssertTrue(image("PD 120").exists, "The other image went too")
    }

    func testSendingOpensASheetThatWaitsForAPhoto() {
        app.showPage("SSTV")
        let send = app.buttons["sstv-send"]
        XCTAssertTrue(send.waitForExistence(timeout: 10), "No button to send an image")
        XCTAssertTrue(send.isEnabled, "Sending is blocked in the demo")
        send.tapOrClick()
        XCTAssertTrue(app.buttons["Choose from Photos…"].waitForExistence(timeout: 5), "The sheet did not open")
        XCTAssertFalse(app.buttons["Send"].isEnabled, "Send without a photo")
        let text = app.textFields["sstv-text"]
        text.tapOrClick()
        text.typeText("CQ")
        XCTAssertEqual(text.value as? String, "CQ")
        app.buttons["Cancel"].tapOrClick()
        XCTAssertTrue(send.waitForExistence(timeout: 5), "The sheet did not close")
    }

    func testSwitchingSSTVOffHidesItsPage() {
        XCTAssertTrue(sstvPage.waitForExistence(timeout: 30), "No SSTV page to begin with")
        app.openSettings()
        app.openSettingsPage("Pages")
        app.flip("toggle-SSTV")
        app.goBack()
        app.goBack()
        XCTAssertTrue(sstvPage.waitForNonExistence(timeout: 5), "The SSTV page is still there")
    }

    /// A received image in the gallery, by its mode.
    private func image(_ mode: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "SSTV image, \(mode),")).firstMatch
    }

    /// The page bar of a phone, or the switch beside the memories elsewhere; the switch in the settings is no button.
    private var sstvPage: XCUIElement {
        app.buttons.matching(NSPredicate(format: "identifier == 'page-SSTV' OR label == 'SSTV'")).firstMatch
    }
}
