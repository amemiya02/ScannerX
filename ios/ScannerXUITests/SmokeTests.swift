import XCTest

/// 端到端冒烟测试：用示例数据启动应用，真实点击走通主要流程。
@MainActor
final class SmokeTests: XCTestCase {
    private let timeout: TimeInterval = 90

    private func launch(_ arguments: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-seedSamples", "-AppleLanguages", "(en)", "-AppleLocale", "en_US"] + arguments
        app.launch()
        return app
    }

    private func screenshot(_ app: XCUIApplication, _ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// 按无障碍标签查找元素，不限定控件类型。
    private func element(_ app: XCUIApplication, _ label: String, prefix: Bool = false) -> XCUIElement {
        let predicate = prefix ? NSPredicate(format: "label BEGINSWITH %@", label) : NSPredicate(format: "label == %@", label)
        return app.descendants(matching: .any).matching(predicate).firstMatch
    }

    /// 等待元素出现；失败时把当前界面层级打到日志里便于排查。
    @discardableResult
    private func require(_ app: XCUIApplication, _ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) -> XCUIElement {
        if !element.waitForExistence(timeout: timeout) {
            print("UI HIERARCHY >>>\n\(app.debugDescription)\n<<< UI HIERARCHY")
            XCTFail("Element did not appear: \(element)", file: file, line: line)
        }
        return element
    }

    override func setUp() {
        continueAfterFailure = false
    }

    func testBrowseEditAndReadPage() {
        let app = launch()
        let card = app.buttons.containing(.staticText, identifier: "Lease agreement").firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: timeout))
        card.tap()

        let firstPage = require(app, element(app, "Page 1"))
        XCTAssertTrue(element(app, "Page 3").exists)
        firstPage.tap()

        XCTAssertTrue(app.staticTexts["1 / 3"].waitForExistence(timeout: timeout))
        app.buttons["Filters"].tap()
        let mono = app.buttons["Black & white"]
        XCTAssertTrue(mono.waitForExistence(timeout: timeout))
        mono.tap()
        XCTAssertTrue(mono.wait(for: \.isSelected, toEqual: true, timeout: timeout), "选择滤镜后应重新渲染并标记为选中")
        screenshot(app, "page-filter")

        app.buttons["Rotate"].tap()
        app.buttons["Text"].tap()
        XCTAssertTrue(app.staticTexts["Recognized text"].waitForExistence(timeout: timeout))
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "Residential Lease")).firstMatch.waitForExistence(timeout: timeout))
        app.buttons["Close"].tap()

        app.buttons["Crop"].tap()
        XCTAssertTrue(app.staticTexts["Adjust edges"].waitForExistence(timeout: timeout))
        let corner = element(app, "Bottom-right corner")
        if corner.waitForExistence(timeout: 10) {
            corner.press(forDuration: 0.2, thenDragTo: app.staticTexts["Adjust edges"])
        }
        screenshot(app, "crop")
        app.buttons["Done"].tap()
        XCTAssertTrue(app.staticTexts["1 / 3"].waitForExistence(timeout: timeout))
    }

    func testSearchMatchesRecognizedText() {
        let app = launch()
        let field = app.searchFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: timeout))
        field.tap()
        field.typeText("Subtotal")
        XCTAssertTrue(app.staticTexts["Q4 Invoice 2026-1187"].waitForExistence(timeout: timeout))
        XCTAssertFalse(app.staticTexts["Health checkup"].exists, "搜索应按页面文字过滤掉不相关的文档")
    }

    func testCompressDocumentFromLibrary() {
        let app = launch(["-screen", "tool-compress"])
        let picker = app.buttons["Choose a PDF"]
        XCTAssertTrue(picker.waitForExistence(timeout: timeout))
        picker.tap()
        app.buttons["Choose from library"].tap()
        let document = app.buttons.containing(.staticText, identifier: "Lease agreement").firstMatch
        XCTAssertTrue(document.waitForExistence(timeout: timeout))
        document.tap()

        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH %@", "3 pages")).firstMatch.waitForExistence(timeout: timeout))
        require(app, element(app, "Strong", prefix: true)).tap()
        app.buttons["Compress"].tap()
        XCTAssertTrue(app.staticTexts["Done"].waitForExistence(timeout: timeout))
        XCTAssertTrue(app.buttons["Save to library"].exists)
        screenshot(app, "compress-result")
    }

    func testReorderPagesByDragging() {
        let app = launch(["-screen", "document"])
        let first = require(app, element(app, "Page 1")), third = element(app, "Page 3")
        first.press(forDuration: 1.2, thenDragTo: third)
        // 拖拽后三页都应仍然存在，且应用没有崩溃。
        require(app, element(app, "Page 1"))
        XCTAssertTrue(element(app, "Page 3").exists)
        screenshot(app, "after-reorder")
    }
}
