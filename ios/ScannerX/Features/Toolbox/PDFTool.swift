import SwiftUI

enum PDFTool: String, CaseIterable, Identifiable, Hashable, Sendable {
    case merge, split, organize, compress
    case encrypt, decrypt
    case toImages, fromImages, extractText, watermark

    var id: String { rawValue }

    enum Group: String, CaseIterable, Identifiable {
        case arrange, protect, convert
        var id: String { rawValue }

        var title: String {
            switch self {
            case .arrange: String(localized: "Organize")
            case .protect: String(localized: "Protect")
            case .convert: String(localized: "Convert & mark up")
            }
        }

        var tint: Color {
            switch self {
            case .arrange: .accentColor
            case .protect: .orange
            case .convert: .teal
            }
        }

        var tools: [PDFTool] { PDFTool.allCases.filter { $0.group == self } }
    }

    var group: Group {
        switch self {
        case .merge, .split, .organize, .compress: .arrange
        case .encrypt, .decrypt: .protect
        case .toImages, .fromImages, .extractText, .watermark: .convert
        }
    }

    var title: String {
        switch self {
        case .merge: String(localized: "Merge PDFs")
        case .split: String(localized: "Split & extract")
        case .organize: String(localized: "Organize pages")
        case .compress: String(localized: "Compress")
        case .encrypt: String(localized: "Add password")
        case .decrypt: String(localized: "Remove password")
        case .watermark: String(localized: "Add watermark")
        case .toImages: String(localized: "PDF to images")
        case .fromImages: String(localized: "Images to PDF")
        case .extractText: String(localized: "Extract text")
        }
    }

    var subtitle: String {
        switch self {
        case .merge: String(localized: "Combine files into one")
        case .split: String(localized: "Extract or split pages")
        case .organize: String(localized: "Reorder, rotate, delete")
        case .compress: String(localized: "Reduce file size")
        case .encrypt: String(localized: "Require a password to open")
        case .decrypt: String(localized: "Remove a known password")
        case .watermark: String(localized: "Stamp text on every page")
        case .toImages: String(localized: "Export each page as JPEG")
        case .fromImages: String(localized: "Turn photos into one PDF")
        case .extractText: String(localized: "OCR for scanned pages")
        }
    }

    var symbol: String {
        switch self {
        case .merge: "square.on.square"
        case .split: "scissors"
        case .organize: "rectangle.grid.2x2"
        case .compress: "arrow.down.right.and.arrow.up.left"
        case .encrypt: "lock"
        case .decrypt: "lock.open"
        case .watermark: "character.textbox"
        case .toImages: "photo.on.rectangle"
        case .fromImages: "doc.richtext"
        case .extractText: "text.viewfinder"
        }
    }

    var actionTitle: String {
        switch self {
        case .merge: String(localized: "Merge")
        case .split: String(localized: "Split")
        case .organize: String(localized: "Save")
        case .compress: String(localized: "Compress")
        case .encrypt: String(localized: "Encrypt")
        case .decrypt: String(localized: "Remove password")
        case .watermark: String(localized: "Add watermark")
        case .toImages: String(localized: "Export images")
        case .fromImages: String(localized: "Create PDF")
        case .extractText: String(localized: "Extract text")
        }
    }

    var acceptsMultiplePDFs: Bool { self == .merge }
    var usesImages: Bool { self == .fromImages }
}

struct ToolInput: Identifiable, Hashable, Sendable {
    let id = UUID()
    var url: URL
    var name: String
    var pageCount: Int
    var isLocked: Bool
    var size: Int64

    init?(url: URL) {
        guard let info = PDFToolkit.info(url) else { return nil }
        self.url = url
        self.name = url.deletingPathExtension().lastPathComponent
        self.pageCount = info.pageCount
        self.isLocked = info.isLocked
        self.size = Workspace.fileSize(url)
    }
}

struct ToolOutcome: Identifiable, Hashable, Sendable {
    let id = UUID()
    var tool: PDFTool
    var urls: [URL]
    var text: String?
    var note: String?
}

/// 一次工具运行所需的全部参数（值类型，可安全地交给后台任务）。
struct ToolJob: Sendable {
    var tool: PDFTool
    var inputs: [ToolInput] = []
    var images: [URL] = []
    var splitEachPage = false
    var rangeText = ""
    var edits: [PageEdit] = []
    var level: CompressionLevel = .balanced
    var password = ""
    var watermark = Watermark(text: "")
    var pageSize: PageSize = .fit
    var quality: ExportQuality = .high

    func run() async throws -> ToolOutcome {
        let directory = try Workspace.makeDirectory()
        let first = inputs.first
        func output(_ suffix: String) -> URL {
            directory.appending(path: "\(first?.name ?? String(localized: "Document"))-\(suffix).pdf")
        }
        func requireInput() throws -> ToolInput {
            guard let first else { throw PDFToolError.empty }
            return first
        }

        switch tool {
        case .merge:
            let url = output(String(localized: "merged"))
            try PDFToolkit.merge(inputs.map(\.url), to: url)
            return ToolOutcome(tool: tool, urls: [url], note: String(localized: "Merged \(inputs.count) files into \(PDFToolkit.info(url)?.pageCount ?? 0) pages"))
        case .split:
            let input = try requireInput()
            if splitEachPage {
                let urls = try PDFToolkit.splitAll(input.url, into: directory)
                return ToolOutcome(tool: tool, urls: urls, note: String(localized: "Split into \(urls.count) files"))
            }
            let pages = try PDFToolkit.parseRanges(rangeText, pageCount: PDFToolkit.open(input.url).pageCount)
            let url = output(String(localized: "extracted"))
            try PDFToolkit.extract(input.url, pages: pages, to: url)
            return ToolOutcome(tool: tool, urls: [url], note: String(localized: "Extracted \(pages.count) pages"))
        case .organize:
            let input = try requireInput()
            let url = output(String(localized: "organized"))
            try PDFToolkit.reorganize(input.url, edits: edits, to: url)
            return ToolOutcome(tool: tool, urls: [url], note: String(localized: "\(edits.count) pages"))
        case .compress:
            let input = try requireInput()
            let url = output(String(localized: "compressed"))
            try PDFToolkit.compress(input.url, level: level, to: url)
            let after = Workspace.fileSize(url)
            let note: String
            if after < input.size, input.size > 0 {
                let percent = Int((Double(input.size - after) / Double(input.size) * 100).rounded())
                note = String(localized: "\(input.size.formatted(.byteCount(style: .file))) → \(after.formatted(.byteCount(style: .file))), \(percent)% smaller")
            } else {
                note = String(localized: "This file is already compact and can't be made smaller")
            }
            return ToolOutcome(tool: tool, urls: [url], note: note)
        case .encrypt:
            let input = try requireInput()
            let url = output(String(localized: "encrypted"))
            try PDFToolkit.encrypt(input.url, password: password, to: url)
            return ToolOutcome(tool: tool, urls: [url], note: String(localized: "Password set. Keep it somewhere safe."))
        case .decrypt:
            let input = try requireInput()
            let url = output(String(localized: "decrypted"))
            try PDFToolkit.decrypt(input.url, password: password, to: url)
            return ToolOutcome(tool: tool, urls: [url], note: String(localized: "Password removed"))
        case .watermark:
            let input = try requireInput()
            let url = output(String(localized: "watermarked"))
            try PDFToolkit.watermark(input.url, watermark: watermark, to: url)
            return ToolOutcome(tool: tool, urls: [url], note: nil)
        case .toImages:
            let input = try requireInput()
            let urls = try PDFToolkit.rasterize(input.url, dpi: quality == .high ? 300 : quality == .medium ? 200 : 120, into: directory)
            return ToolOutcome(tool: tool, urls: urls, note: String(localized: "Exported \(urls.count) images"))
        case .fromImages:
            let url = directory.appending(path: String(localized: "Combined images") + ".pdf")
            try PDFBuilder.build(pages: images.map { PDFPageInput(imageURL: $0) }, options: PDFExportOptions(pageSize: pageSize, quality: quality, searchable: false), to: url)
            return ToolOutcome(tool: tool, urls: [url], note: String(localized: "\(images.count) pages"))
        case .extractText:
            let input = try requireInput()
            let text = try await PDFToolkit.extractText(input.url)
            let url = directory.appending(path: "\(input.name).txt")
            try text.write(to: url, atomically: true, encoding: .utf8)
            return ToolOutcome(tool: tool, urls: [url], text: text, note: text.isEmpty ? String(localized: "No text found") : String(localized: "\(text.count) characters"))
        }
    }
}
