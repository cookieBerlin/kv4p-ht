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
        XCTAssertTrue(scrolledTo(image("Martin 1")), "No Martin 1 image")
        XCTAssertTrue(scrolledTo(image("PD 120")), "No PD 120 image")
    }

    /// The images received stand below the templates.
    private func scrolledTo(_ element: XCUIElement) -> Bool {
        // Hittable is not enough: in the small window of a CI Mac a tile can hang over the foot of the window, and a
        // click at its middle then lands on the window's edge.
        _ = element.waitForExistence(timeout: 5)
        for _ in 0..<6 where !inSight(element) { scrollPage(down: true) }
        return element.waitForExistence(timeout: 5)
    }

    /// A swipe on iPhone and iPad; the wheel on the Mac, where the application has no frame of its own to swipe in.
    private func scrollPage(down: Bool) {
        #if os(macOS)
            app.scrollViews.containing(NSPredicate(format: "identifier IN {'sstv-send', 'sstv-stop'}")).firstMatch
                .scroll(byDeltaX: 0, deltaY: down ? -300 : 300)
        #else
            if down { app.swipeUp() } else { app.swipeDown() }
        #endif
    }

    func testAnImageOpensLargeAndCanBeDeleted() {
        app.showPage("SSTV")
        let martin = image("Martin 1")
        XCTAssertTrue(scrolledTo(martin), "No Martin 1 image")
        martin.tapOrClick()
        XCTAssertTrue(app.staticTexts["Martin 1"].waitForExistence(timeout: 5), "The image did not open")
        let share = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Share'")).firstMatch
        XCTAssertTrue(share.exists, "No way to share the image")
        let deletes = app.buttons.matching(NSPredicate(format: "label == 'Delete'"))
        deletes.firstMatch.tapOrClick()
        #if os(macOS)
            // The question is a sheet on the sheet: its button is the second one.
            let confirm = deletes.element(boundBy: 1)
        #else
            // An alert; its button, as it may still come in when found among the others.
            let confirm = app.alerts.buttons["Delete"]
        #endif
        XCTAssertTrue(confirm.waitForExistence(timeout: 5), "No question before deleting")
        confirm.tapOrClick()
        XCTAssertTrue(martin.waitForNonExistence(timeout: 5), "The image is still there")
        XCTAssertTrue(image("PD 120").exists, "The other image went too")
    }

    func testSendingOpensASheetThatWaitsForAPhoto() {
        app.showPage("SSTV")
        let send = app.buttons["sstv-send"]
        XCTAssertTrue(send.waitForExistence(timeout: 10), "No button to send an image")
        send.tapOrClick()
        XCTAssertTrue(app.buttons["Choose from Photos…"].waitForExistence(timeout: 5), "The sheet did not open")
        XCTAssertFalse(app.buttons["Send"].isEnabled, "Send without a photo")
        app.buttons["Cancel"].tapOrClick()
        XCTAssertTrue(send.waitForExistence(timeout: 5), "The sheet did not close")
    }

    func testATemplateOpensReadyToSendTakesMoreTextsAndAsksBeforeChangesAreLost() {
        app.showPage("SSTV")
        let template = app.buttons["Template CQ, Robot 36 Color"]
        XCTAssertTrue(scrolledTo(template), "No template")
        template.tapOrClick()
        let canvas = app.descendants(matching: .any)["sstv-canvas"]
        XCTAssertTrue(canvas.waitForExistence(timeout: 5), "The template did not open")
        XCTAssertEqual(canvas.value as? String, "N0CALL and CQ SSTV")
        XCTAssertTrue(app.buttons["Send"].isEnabled, "The template cannot be sent")
        let text = app.textFields.matching(identifier: "sstv-text").firstMatch
        // The sheet may still be coming in, and its text not yet hittable.
        _ = text.waitForHittable(timeout: 3)
        for _ in 0..<5 where !inSight(text) { scrollSheet(down: true) }
        text.tapOrClick()
        // A tap in the last motion of the scrolling can land on the text below.
        if !hasFocus(text) { text.tapOrClick() }
        text.typeText("X")
        let texts = app.textFields.matching(identifier: "sstv-text")
        let add = app.buttons["sstv-add-text"]
        for _ in 0..<3 where !inSight(add) { scrollSheet(down: false) }
        add.tapOrClick()
        // The new text stands below the others, perhaps out of sight.
        let added = texts.element(boundBy: 2)
        for _ in 0..<3 where !added.waitForExistence(timeout: 2) { scrollSheet(down: true) }
        XCTAssertTrue(added.exists, "No text was added")
        let delete = app.buttons.matching(identifier: "sstv-delete-text").firstMatch
        for _ in 0..<3 where !texts.firstMatch.waitForExistence(timeout: 1) || !inSight(delete) {
            scrollSheet(down: false)
        }
        XCTAssertEqual(texts.firstMatch.value as? String, "{call}X", "Not the first text")
        delete.tapOrClick()
        XCTAssertTrue(texts.element(boundBy: 2).waitForNonExistence(timeout: 5), "The text was not deleted")
        for _ in 0..<3 where !inSight(canvas) { scrollSheet(down: false) }
        XCTAssertEqual(canvas.value as? String, "CQ SSTV", "The wrong text was deleted")
        // The bar of a phone can stay empty for a moment after the scrolling.
        let cancel = app.buttons["Cancel"]
        XCTAssertTrue(cancel.waitForExistence(timeout: 5), "No Cancel")
        cancel.tapOrClick()
        let discard = app.buttons["Discard Changes"]
        XCTAssertTrue(discard.waitForExistence(timeout: 5), "The changes went without a question")
        discard.tapOrClick()
        XCTAssertTrue(template.waitForExistence(timeout: 5), "The sheet did not close")
    }

    func testATemplateOpensFromItsMenuAndGivesItsPhotoBack() {
        app.showPage("SSTV")
        let template = app.buttons["Template CQ, Robot 36 Color"]
        XCTAssertTrue(scrolledTo(template), "No template")
        #if os(macOS)
            template.rightClick()
            let edit = app.menuItems["Edit"]
        #else
            template.press(forDuration: 1)
            let edit = app.buttons["Edit"]
        #endif
        XCTAssertTrue(edit.waitForExistence(timeout: 5), "No way to edit the template")
        edit.tapOrClick()
        let canvas = app.descendants(matching: .any)["sstv-canvas"]
        XCTAssertTrue(canvas.waitForExistence(timeout: 5), "The template did not open")
        #if os(macOS)
            canvas.rightClick()
            let export = app.menuItems["Export Photo…"]
        #else
            canvas.press(forDuration: 1)
            let export = app.buttons["Share Photo…"]
        #endif
        XCTAssertTrue(export.waitForExistence(timeout: 5), "No way to get the photo back")
    }

    func testASeriesCanBeReorderedRunsAndCanBeStopped() {
        app.showPage("SSTV")
        let series = app.buttons["Template Evening, Series, 2 images"]
        XCTAssertTrue(scrolledTo(series), "No series")
        series.tapOrClick()
        let send = app.buttons["Send Series"]
        XCTAssertTrue(send.waitForExistence(timeout: 5), "The series did not open")
        let first = app.staticTexts["sstv-series-step-1"]
        XCTAssertEqual(text(of: first), "CQ", "The series does not start with CQ")
        let down = app.buttons["Move Image 1 Down"]
        // The sheet may still be coming in.
        XCTAssertTrue(down.waitForHittable(timeout: 5), "No way to move an image")
        down.tapOrClick()
        XCTAssertEqual(text(of: first), "Report", "The order did not change")
        send.tapOrClick()
        let stop = app.buttons["sstv-stop"]
        // Stop stands at the head of the page, the series at its foot: a tap that scrolls by itself may miss on a slow
        // runner.
        _ = stop.waitForExistence(timeout: 5)
        for _ in 0..<5 where !inSight(stop) { scrollPage(down: false) }
        XCTAssertTrue(stop.exists, "The series does not run")
        XCTAssertTrue(app.staticTexts["Series Evening: image 1 of 4"].exists, "The page does not say where it is")
        stop.tapOrClick()
        XCTAssertTrue(app.buttons["sstv-send"].waitForExistence(timeout: 5), "The series goes on")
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

    /// The words of a text: its label on iPhone and iPad, its value on the Mac.
    private func text(of element: XCUIElement) -> String {
        element.label.isEmpty ? element.value as? String ?? "" : element.label
    }

    private func hasFocus(_ element: XCUIElement) -> Bool {
        (element.value(forKey: "hasKeyboardFocus") as? Bool) ?? false
    }

    /// Wholly on the screen, or in the window on the Mac: an element scrolled out of it may still count as hittable.
    private func inSight(_ element: XCUIElement) -> Bool {
        #if os(macOS)
            let screen = app.windows.firstMatch.frame
        #else
            // An iPad's first window need not be the one on the screen.
            let screen = app.frame
        #endif
        return element.exists && element.isHittable && screen.contains(element.frame)
    }

    /// Scrolls the sheet of an image by a drag beside the image: a swipe in the middle would land on the image and move
    /// the photo.
    private func scrollSheet(down: Bool) {
        #if os(macOS)
            // The application has no frame of its own on the Mac to drag in; the wheel scrolls the sheet.
            app.sheets.firstMatch.scrollViews.firstMatch.scroll(byDeltaX: 0, deltaY: down ? -200 : 200)
        #else
            // In the list of the sheet, not of the screen: on an iPad the sheet is a smaller window in the middle, and a
            // drag from low on the screen starts below it. The list's left margin is beside the image.
            let list = app.collectionViews.containing(.any, identifier: "sstv-canvas").firstMatch
            let origin = list.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0))
            let low = origin.withOffset(CGVector(dx: 8, dy: list.frame.height * 0.8))
            let high = origin.withOffset(CGVector(dx: 8, dy: list.frame.height * 0.3))
            if down {
                low.press(forDuration: 0.1, thenDragTo: high)
            } else {
                high.press(forDuration: 0.1, thenDragTo: low)
            }
        #endif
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
