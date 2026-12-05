import Foundation
import SwiftData

@Model
final class ScanDocument {
    @Attribute(.unique) var id: UUID
    var title: String
    var createdAt: Date
    var updatedAt: Date
    @Relationship(deleteRule: .cascade, inverse: \ScanPage.document)
    var pages: [ScanPage] = []

    init(title: String) {
        self.id = UUID()
        self.title = title
        self.createdAt = .now
        self.updatedAt = .now
    }

    var orderedPages: [ScanPage] { pages.sorted { $0.order < $1.order } }

    var fullText: String {
        orderedPages.compactMap(\.text).filter { !$0.isEmpty }.joined(separator: "\n\n")
    }

    func matches(_ query: String) -> Bool {
        title.localizedStandardContains(query) || pages.contains { $0.text?.localizedStandardContains(query) == true }
    }
}

@Model
final class ScanPage {
    @Attribute(.unique) var id: UUID
    /// 冗余保存所属文档 ID，用于定位磁盘上的图片文件。
    var documentID: UUID
    var order: Int
    var filterRaw: String
    /// 顺时针旋转的 90° 次数。
    var quarterTurns: Int
    var quadData: Data?
    /// OCR 结果；`nil` 表示尚未识别，空字符串表示识别过但没有文字。
    var text: String?
    var linesData: Data?
    /// 每次重新渲染后自增，用于让缩略图缓存失效。
    var revision: Int
    var document: ScanDocument?

    init(id: UUID, documentID: UUID, order: Int, filter: PageFilter, quad: Quad?) {
        self.id = id
        self.documentID = documentID
        self.order = order
        self.filterRaw = filter.rawValue
        self.quarterTurns = 0
        self.quadData = quad.flatMap { try? JSONEncoder().encode($0) }
        self.revision = 0
    }

    var filter: PageFilter {
        get { PageFilter(rawValue: filterRaw) ?? .original }
        set { filterRaw = newValue.rawValue }
    }

    var quad: Quad? {
        get { quadData.flatMap { try? JSONDecoder().decode(Quad.self, from: $0) } }
        set { quadData = newValue.flatMap { try? JSONEncoder().encode($0) } }
    }

    var lines: [TextLine] {
        get { linesData.flatMap { try? JSONDecoder().decode([TextLine].self, from: $0) } ?? [] }
        set { linesData = try? JSONEncoder().encode(newValue) }
    }

    var sourceURL: URL { PageStore.sourceURL(document: documentID, page: id) }
    var renderedURL: URL { PageStore.renderedURL(document: documentID, page: id) }
    var cacheKey: String { "\(id.uuidString)-\(revision)" }
}
