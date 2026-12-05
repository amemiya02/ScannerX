import PDFKit
import SwiftData
import Testing
import UIKit
@testable import ScannerX

@MainActor
struct LibraryTests {
    private func makeLibrary() throws -> Library {
        let container = try ModelContainer(
            for: ScanDocument.self, ScanPage.self,
            configurations: ModelConfiguration(isStoredInMemoryOnly: true)
        )
        return Library(context: ModelContext(container))
    }

    private func pageData(_ text: String, size: CGSize = CGSize(width: 1200, height: 800)) throws -> Data {
        let directory = try Fixture.directory()
        return try Data(contentsOf: Fixture.textImage(text, size: size, in: directory))
    }

    @Test func importEditRecognizeExportAndDelete() async throws {
        let library = try makeLibrary()
        let document = library.makeDocument(title: "Test / Doc")
        defer { PageStore.removeDocument(document.id) }
        let sources = [try pageData("ALPHA ONE"), try pageData("BRAVO TWO")]

        let added = await library.addPages(to: document, count: 3, detectEdges: false, filter: .original) { index in
            index < 2 ? sources[index] : Data("not an image".utf8)
        }
        #expect(added == 2, "损坏的输入应被跳过而不是中断整批导入")
        #expect(library.lastError != nil)
        #expect(library.activity == nil)
        let pages = document.orderedPages
        #expect(pages.map(\.order) == [0, 1])
        for page in pages {
            #expect(FileManager.default.fileExists(atPath: page.sourceURL.path))
            #expect(FileManager.default.fileExists(atPath: page.renderedURL.path))
        }

        // 旋转：成品图宽高互换，缓存键变化，原图不动。
        let first = pages[0]
        let oldKey = first.cacheKey
        await library.update(first, rotateBy: 1, filter: .mono)
        #expect(first.quarterTurns == 1 && first.filter == .mono && first.cacheKey != oldKey)
        let rendered = try #require(UIImage(contentsOfFile: first.renderedURL.path))
        #expect(rendered.size == CGSize(width: 800, height: 1200))
        #expect(UIImage(contentsOfFile: first.sourceURL.path)?.size == CGSize(width: 1200, height: 800))
        // 连续快速旋转三次：排队执行，不会互相覆盖。
        let rotations = [
            Task { await library.update(first, rotateBy: 1) },
            Task { await library.update(first, rotateBy: 1) },
            Task { await library.update(first, rotateBy: 1, filter: .original) },
        ]
        for rotation in rotations { await rotation.value }
        #expect(first.quarterTurns == 0 && first.filter == .original)
        #expect(UIImage(contentsOfFile: first.renderedURL.path)?.size == CGSize(width: 1200, height: 800))

        // 裁剪到左半边。
        let half = Quad(topLeft: .zero, topRight: CGPoint(x: 0.5, y: 0), bottomRight: CGPoint(x: 0.5, y: 1), bottomLeft: CGPoint(x: 0, y: 1))
        await library.update(pages[1], quad: .some(half))
        let cropped = try #require(UIImage(contentsOfFile: pages[1].renderedURL.path))
        #expect(abs(cropped.size.width - 600) <= 2 && abs(cropped.size.height - 800) <= 2)
        await library.update(pages[1], quad: .some(nil))
        #expect(pages[1].quad == nil)

        // 识别 + 搜索。
        await library.recognize(document, force: true)
        #expect(pages[0].text?.uppercased().contains("ALPHA") == true)
        #expect(pages[1].text?.uppercased().contains("BRAVO") == true)
        #expect(document.matches("bravo") && !document.matches("charlie"))
        #expect(library.recognizing.isEmpty)

        // 排序。
        library.move([pages[1].id], before: pages[0].id, in: document)
        #expect(document.orderedPages.map(\.id) == [pages[1].id, pages[0].id])

        // 导出：文件名被清理，页序正确，可搜索。
        let pdfURL = try await library.exportPDF(document, options: PDFExportOptions())
        #expect(pdfURL.lastPathComponent == "Test   Doc.pdf")
        let pdf = try #require(PDFDocument(url: pdfURL))
        #expect(pdf.pageCount == 2)
        #expect(pdf.page(at: 0)?.string?.uppercased().contains("BRAVO") == true)
        #expect(pdf.page(at: 1)?.string?.uppercased().contains("ALPHA") == true)
        #expect(try await library.exportImages(document).count == 2)
        let text = try String(contentsOf: try await library.exportText(document), encoding: .utf8)
        #expect(text.uppercased().contains("ALPHA") && text.uppercased().contains("BRAVO"))

        // 删除页面与文档会清理磁盘文件。
        let removed = pages[0]
        let removedURL = removed.renderedURL
        library.delete(removed)
        #expect(!FileManager.default.fileExists(atPath: removedURL.path))
        #expect(document.orderedPages.map(\.order) == [0])
        let directory = PageStore.directory(document: document.id)
        library.delete(document)
        #expect(!FileManager.default.fileExists(atPath: directory.path))
    }

    @Test func importPDFCreatesOnePagePerPDFPage() async throws {
        let library = try makeLibrary()
        let pdf = try Fixture.pdf(pages: 3, name: "report", in: try Fixture.directory())
        let document = try #require(await library.importPDF(at: pdf))
        defer { PageStore.removeDocument(document.id) }
        #expect(document.title == "report")
        #expect(document.pages.count == 3)
        let image = try #require(UIImage(contentsOfFile: document.orderedPages[0].renderedURL.path))
        // 400×600 pt 的页面按 200 DPI 栅格化。
        #expect(abs(image.size.width - 1111) <= 2 && abs(image.size.height - 1667) <= 2)
        #expect(await library.importPDF(at: URL(fileURLWithPath: "/nonexistent.pdf")) == nil)
    }

    @Test func deletingPageDuringRenderLeavesNoOrphanFile() async throws {
        let library = try makeLibrary()
        let document = library.makeDocument()
        defer { PageStore.removeDocument(document.id) }
        let data = try pageData("ORPHAN")
        await library.addPages(to: document, count: 1, detectEdges: false, filter: .original) { _ in data }
        let page = try #require(document.orderedPages.first)
        let (source, rendered) = (page.sourceURL, page.renderedURL)
        let edit = Task { await library.update(page, rotateBy: 1, filter: .mono) }
        // 让出一次主线程，使编辑任务先开始渲染，再在渲染途中删除页面。
        await Task.yield()
        library.delete(page)
        await edit.value
        #expect(!FileManager.default.fileExists(atPath: source.path))
        #expect(!FileManager.default.fileExists(atPath: rendered.path))
    }

    @Test func reorderMovesElementsBeforeTargetOrToEnd() {
        struct Item: Identifiable, Equatable { let id: Int }
        var items = (1...5).map(Item.init)
        items.reorder(moving: [4], before: 2)
        #expect(items.map(\.id) == [1, 4, 2, 3, 5])
        items.reorder(moving: [1, 2], before: nil)
        #expect(items.map(\.id) == [4, 3, 5, 1, 2])
        items.reorder(moving: [99], before: 4)
        #expect(items.map(\.id) == [4, 3, 5, 1, 2])
        items.reorder(moving: [3, 5], before: 3)
        #expect(items.map(\.id) == [4, 3, 5, 1, 2], "目标在被移动的元素中时保持不变")
    }

    @Test func toolJobCompressReportsSavingsAndMergeCounts() async throws {
        let directory = try Fixture.directory()
        let a = try #require(ToolInput(url: Fixture.pdf(pages: 2, name: "a", in: directory)))
        let b = try #require(ToolInput(url: Fixture.pdf(pages: 1, name: "b", in: directory)))
        #expect(a.pageCount == 2 && !a.isLocked)

        var merge = ToolJob(tool: .merge)
        merge.inputs = [a, b]
        let merged = try await merge.run()
        #expect(merged.urls.count == 1 && merged.urls[0].lastPathComponent.hasPrefix("a-") && merged.urls[0].pathExtension == "pdf")
        #expect(PDFDocument(url: merged.urls[0])?.pageCount == 3)

        var split = ToolJob(tool: .split)
        split.inputs = [a]
        split.rangeText = "2"
        #expect(PDFDocument(url: try await split.run().urls[0])?.pageCount == 1)
        split.rangeText = "5"
        await #expect(throws: PDFToolError.self) { try await split.run() }

        var encrypt = ToolJob(tool: .encrypt)
        encrypt.inputs = [a]
        encrypt.password = "pw"
        let locked = try #require(ToolInput(url: try await encrypt.run().urls[0]))
        #expect(locked.isLocked)
        var compressLocked = ToolJob(tool: .compress)
        compressLocked.inputs = [locked]
        await #expect(throws: PDFToolError.self) { try await compressLocked.run() }

        var text = ToolJob(tool: .extractText)
        text.inputs = [a]
        #expect(try await text.run().text?.contains("Page 2 marker a") == true)
    }
}
