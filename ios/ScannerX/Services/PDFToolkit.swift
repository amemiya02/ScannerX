import PDFKit
import UIKit

enum PDFToolError: LocalizedError, Equatable {
    case cannotOpen(String)
    case locked(String)
    case wrongPassword
    case notEncrypted
    case invalidRange(String)
    case empty
    case writeFailed

    var errorDescription: String? {
        switch self {
        case .cannotOpen(let name): String(localized: "Couldn't open “\(name)”. It may not be a valid PDF.")
        case .locked(let name): String(localized: "“\(name)” is password-protected. Use Remove password first.")
        case .wrongPassword: String(localized: "Incorrect password.")
        case .notEncrypted: String(localized: "This PDF has no password.")
        case .invalidRange(let detail): String(localized: "Invalid page range: \(detail)")
        case .empty: String(localized: "No pages to process.")
        case .writeFailed: String(localized: "Couldn't write the file. Check available storage.")
        }
    }
}

enum CompressionLevel: String, CaseIterable, Identifiable, Sendable {
    case light, balanced, strong

    var id: String { rawValue }

    var title: String {
        switch self {
        case .light: String(localized: "Light")
        case .balanced: String(localized: "Balanced")
        case .strong: String(localized: "Strong")
        }
    }

    var detail: String {
        switch self {
        case .light: String(localized: "Optimizes embedded images only; text and vectors stay sharp")
        case .balanced: String(localized: "Converts pages to 150 DPI images; good for scans")
        case .strong: String(localized: "Converts pages to 100 DPI images; smallest file")
        }
    }

    var raster: (dpi: CGFloat, quality: CGFloat)? {
        switch self {
        case .light: nil
        case .balanced: (150, 0.55)
        case .strong: (100, 0.4)
        }
    }
}

struct Watermark: Sendable, Equatable {
    var text: String
    var opacity: Double = 0.15
    var fontSize: CGFloat = 34
    var tiled = true
}

/// 对一页的整理操作：来自原文档的第几页，以及额外顺时针旋转的角度。
struct PageEdit: Sendable, Hashable, Identifiable {
    let id = UUID()
    var sourceIndex: Int
    var rotation: Int = 0
}

/// 基于 PDFKit / Core Graphics 的 PDF 工具集。所有方法都是同步的，应在后台调用。
enum PDFToolkit {
    // MARK: 打开与信息

    static func open(_ url: URL, password: String? = nil) throws -> PDFDocument {
        guard let document = PDFDocument(url: url) else { throw PDFToolError.cannotOpen(url.lastPathComponent) }
        if document.isLocked {
            guard let password else { throw PDFToolError.locked(url.lastPathComponent) }
            guard document.unlock(withPassword: password) else { throw PDFToolError.wrongPassword }
        }
        guard document.pageCount > 0 else { throw PDFToolError.empty }
        return document
    }

    struct Info: Sendable, Equatable {
        var pageCount: Int
        var isLocked: Bool
    }

    static func info(_ url: URL) -> Info? {
        guard let document = PDFDocument(url: url) else { return nil }
        return Info(pageCount: document.isLocked ? 0 : document.pageCount, isLocked: document.isLocked)
    }

    /// 页面按自身旋转属性摆正后的显示尺寸（pt）。
    static func displaySize(of page: PDFPage) -> CGSize {
        let bounds = page.bounds(for: .mediaBox)
        return page.rotation % 180 == 0 ? bounds.size : CGSize(width: bounds.height, height: bounds.width)
    }

    private static func write(_ document: PDFDocument, to output: URL, options: [PDFDocumentWriteOption: Any] = [:]) throws {
        guard document.pageCount > 0 else { throw PDFToolError.empty }
        guard document.write(to: output, withOptions: options) else { throw PDFToolError.writeFailed }
    }

    private static func append(pagesOf source: PDFDocument, indexes: some Sequence<Int>, to target: PDFDocument) {
        for index in indexes {
            if let page = source.page(at: index)?.copy() as? PDFPage {
                target.insert(page, at: target.pageCount)
            }
        }
    }

    // MARK: 合并 / 拆分 / 整理

    static func merge(_ urls: [URL], to output: URL) throws {
        let sources = try urls.map { try open($0) }
        let merged = PDFDocument()
        for source in sources {
            append(pagesOf: source, indexes: 0..<source.pageCount, to: merged)
        }
        try write(merged, to: output)
    }

    static func extract(_ url: URL, pages: [Int], to output: URL) throws {
        let source = try open(url)
        let result = PDFDocument()
        append(pagesOf: source, indexes: pages.filter { $0 >= 0 && $0 < source.pageCount }, to: result)
        try write(result, to: output)
    }

    /// 每页拆成一个独立的 PDF。
    static func splitAll(_ url: URL, into directory: URL) throws -> [URL] {
        let source = try open(url)
        let base = url.deletingPathExtension().lastPathComponent
        let digits = max(2, String(source.pageCount).count)
        return try (0..<source.pageCount).map { index in
            let single = PDFDocument()
            append(pagesOf: source, indexes: [index], to: single)
            let number = String(index + 1).leftPadded(to: digits)
            let output = directory.appending(path: "\(base)-\(number).pdf")
            try write(single, to: output)
            return output
        }
    }

    static func reorganize(_ url: URL, edits: [PageEdit], to output: URL) throws {
        let source = try open(url)
        let result = PDFDocument()
        for edit in edits {
            guard let page = source.page(at: edit.sourceIndex)?.copy() as? PDFPage else { continue }
            page.rotation = (((page.rotation + edit.rotation) % 360) + 360) % 360
            result.insert(page, at: result.pageCount)
        }
        try write(result, to: output)
    }

    /// 解析形如 `1-3, 5, 8-` 的页码范围，返回从 0 开始、去重后保持书写顺序的页索引。
    static func parseRanges(_ text: String, pageCount: Int) throws -> [Int] {
        // 先把各种连接符统一成 "-" 并去掉两侧空白，这样 "1 - 3" 与 "1-3" 等价。
        let unified = text.replacing(/\s*[-~～–—]\s*/, with: "-")
        let separators = CharacterSet(charactersIn: ",，、;； \n")
        let tokens = unified.components(separatedBy: separators).filter { !$0.isEmpty }
        guard !tokens.isEmpty else { throw PDFToolError.invalidRange(String(localized: "Enter page numbers, e.g. 1-3, 5")) }
        var result: [Int] = []
        var seen = Set<Int>()
        for token in tokens {
            let parts = token.split(separator: "-", omittingEmptySubsequences: false).map(String.init)
            let lower: Int, upper: Int
            switch parts.count {
            case 1:
                guard let value = Int(parts[0]) else { throw PDFToolError.invalidRange(String(localized: "“\(token)” is not a page number")) }
                (lower, upper) = (value, value)
            case 2 where !(parts[0].isEmpty && parts[1].isEmpty):
                guard let start = parts[0].isEmpty ? 1 : Int(parts[0]),
                      let end = parts[1].isEmpty ? pageCount : Int(parts[1])
                else { throw PDFToolError.invalidRange(String(localized: "“\(token)” is not a page range")) }
                (lower, upper) = (start, end)
            default:
                throw PDFToolError.invalidRange(String(localized: "“\(token)” is not a page range"))
            }
            guard lower >= 1, upper <= pageCount, lower <= upper else {
                throw PDFToolError.invalidRange(String(localized: "“\(token)” is outside pages 1–\(pageCount)"))
            }
            for page in lower...upper where seen.insert(page).inserted {
                result.append(page - 1)
            }
        }
        return result
    }

    // MARK: 压缩

    static func compress(_ url: URL, level: CompressionLevel, to output: URL) throws {
        let source = try open(url)
        if let raster = level.raster {
            let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842))
            var written = 0
            try renderer.writePDF(to: output) { context in
                for index in 0..<source.pageCount {
                    autoreleasepool {
                        guard let page = source.page(at: index) else { return }
                        let bounds = CGRect(origin: .zero, size: displaySize(of: page))
                        guard let data = render(page, dpi: raster.dpi).jpegData(compressionQuality: raster.quality),
                              let image = UIImage(data: data)
                        else { return }
                        context.beginPage(withBounds: bounds, pageInfo: [:])
                        image.draw(in: bounds)
                        written += 1
                    }
                }
            }
            guard written == source.pageCount else {
                try? FileManager.default.removeItem(at: output)
                throw PDFToolError.writeFailed
            }
        } else {
            try write(source, to: output, options: [.saveImagesAsJPEGOption: true, .optimizeImagesForScreenOption: true])
        }
        // 压缩后反而变大（例如本来就是纯文字 PDF）时，保留原文件。
        if Workspace.fileSize(output) >= Workspace.fileSize(url) {
            try? FileManager.default.removeItem(at: output)
            try FileManager.default.copyItem(at: url, to: output)
        }
    }

    // MARK: 加密 / 解密

    static func encrypt(_ url: URL, password: String, to output: URL) throws {
        let source = try open(url)
        try write(source, to: output, options: [.userPasswordOption: password, .ownerPasswordOption: password])
    }

    static func decrypt(_ url: URL, password: String, to output: URL) throws {
        guard let probe = PDFDocument(url: url) else { throw PDFToolError.cannotOpen(url.lastPathComponent) }
        guard probe.isEncrypted else { throw PDFToolError.notEncrypted }
        let source = try open(url, password: password)
        // 把页面拷贝进一个全新的文档，输出即不再带任何密码。
        let result = PDFDocument()
        append(pagesOf: source, indexes: 0..<source.pageCount, to: result)
        try write(result, to: output)
    }

    // MARK: 水印

    static func watermark(_ url: URL, watermark: Watermark, to output: URL) throws {
        let source = try open(url)
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842))
        try renderer.writePDF(to: output) { context in
            for index in 0..<source.pageCount {
                guard let page = source.page(at: index) else { continue }
                let size = displaySize(of: page)
                context.beginPage(withBounds: CGRect(origin: .zero, size: size), pageInfo: [:])
                let cg = context.cgContext
                // 原页面以矢量方式重绘，文字仍可选中搜索。
                cg.saveGState()
                cg.translateBy(x: 0, y: size.height)
                cg.scaleBy(x: 1, y: -1)
                page.draw(with: .mediaBox, to: cg)
                cg.restoreGState()
                draw(watermark, in: size, context: cg)
            }
        }
    }

    private static func draw(_ watermark: Watermark, in size: CGSize, context: CGContext) {
        let scale = min(size.width, size.height) / 595
        let fontSize = watermark.fontSize * scale * (watermark.tiled ? 1 : 2.2)
        let text = NSAttributedString(string: watermark.text, attributes: [
            .font: UIFont.systemFont(ofSize: fontSize, weight: .semibold),
            .foregroundColor: UIColor(white: 0.35, alpha: watermark.opacity),
        ])
        let textSize = text.size()
        guard textSize.width > 0 else { return }
        context.saveGState()
        context.translateBy(x: size.width / 2, y: size.height / 2)
        context.rotate(by: -.pi / 6)
        if watermark.tiled {
            let reach = hypot(size.width, size.height) / 2
            let stepX = textSize.width + fontSize * 2.5
            let stepY = fontSize * 4.5
            var row = 0
            var y = -reach
            while y < reach {
                var x = -reach - (row.isMultiple(of: 2) ? 0 : stepX / 2)
                while x < reach {
                    text.draw(at: CGPoint(x: x, y: y))
                    x += stepX
                }
                y += stepY
                row += 1
            }
        } else {
            text.draw(at: CGPoint(x: -textSize.width / 2, y: -textSize.height / 2))
        }
        context.restoreGState()
    }

    // MARK: 栅格化

    static func render(_ page: PDFPage, dpi: CGFloat, maxPixel: CGFloat = 5000) -> UIImage {
        let size = displaySize(of: page)
        let scale = min(dpi / 72, maxPixel / max(size.width, size.height, 1))
        let pixelSize = CGSize(width: max(1, (size.width * scale).rounded()), height: max(1, (size.height * scale).rounded()))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: pixelSize, format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: pixelSize))
            let cg = context.cgContext
            cg.translateBy(x: 0, y: pixelSize.height)
            cg.scaleBy(x: pixelSize.width / size.width, y: -pixelSize.height / size.height)
            page.draw(with: .mediaBox, to: cg)
        }
    }

    /// 把每一页导出为 JPEG。
    static func rasterize(_ url: URL, dpi: CGFloat, quality: CGFloat = 0.85, into directory: URL) throws -> [URL] {
        let source = try open(url)
        let base = url.deletingPathExtension().lastPathComponent
        let digits = max(2, String(source.pageCount).count)
        var outputs: [URL] = []
        for index in 0..<source.pageCount {
            try autoreleasepool {
                guard let page = source.page(at: index),
                      let data = render(page, dpi: dpi).jpegData(compressionQuality: quality)
                else { return }
                let output = directory.appending(path: "\(base)-\(String(index + 1).leftPadded(to: digits)).jpg")
                try data.write(to: output, options: .atomic)
                outputs.append(output)
            }
        }
        guard !outputs.isEmpty else { throw PDFToolError.empty }
        return outputs
    }

    static func thumbnail(of url: URL, pageIndex: Int, maxPixel: CGFloat) -> UIImage? {
        guard let document = PDFDocument(url: url), !document.isLocked, let page = document.page(at: pageIndex) else { return nil }
        return render(page, dpi: 72 * 4, maxPixel: maxPixel)
    }

    // MARK: 文字

    /// 提取文字；没有文字层的页面（扫描件）自动改用 OCR。
    static func extractText(_ url: URL) async throws -> String {
        let source = try open(url)
        let scratch = try Workspace.makeDirectory()
        defer { try? FileManager.default.removeItem(at: scratch) }
        var sections: [String] = []
        for index in 0..<source.pageCount {
            guard let page = source.page(at: index) else { continue }
            var text = (page.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            if text.isEmpty, let data = render(page, dpi: 200, maxPixel: 3200).jpegData(compressionQuality: 0.9) {
                let imageURL = scratch.appending(path: "\(index).jpg")
                try data.write(to: imageURL)
                text = try await TextRecognizer.recognize(imageAt: imageURL).map(\.text).joined(separator: "\n")
            }
            if !text.isEmpty { sections.append(text) }
        }
        return sections.joined(separator: "\n\n")
    }
}

extension String {
    func leftPadded(to length: Int, with character: Character = "0") -> String {
        count >= length ? self : String(repeating: character, count: length - count) + self
    }
}
