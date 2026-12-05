import Foundation

/// 页面图片在磁盘上的布局：
/// `Application Support/Pages/<文档ID>/<页面ID>-src.jpg` 为未裁剪的原图，
/// `<页面ID>.jpg` 为应用裁剪、旋转、滤镜后的成品。
enum PageStore {
    static let root: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return base.appending(path: "Pages", directoryHint: .isDirectory)
    }()

    static func directory(document: UUID) -> URL {
        root.appending(path: document.uuidString, directoryHint: .isDirectory)
    }

    static func sourceURL(document: UUID, page: UUID) -> URL {
        directory(document: document).appending(path: "\(page.uuidString)-src.jpg")
    }

    static func renderedURL(document: UUID, page: UUID) -> URL {
        directory(document: document).appending(path: "\(page.uuidString).jpg")
    }

    static func prepare(document: UUID) throws {
        try FileManager.default.createDirectory(at: directory(document: document), withIntermediateDirectories: true)
    }

    static func removePage(document: UUID, page: UUID) {
        try? FileManager.default.removeItem(at: sourceURL(document: document, page: page))
        try? FileManager.default.removeItem(at: renderedURL(document: document, page: page))
    }

    static func removeDocument(_ document: UUID) {
        try? FileManager.default.removeItem(at: directory(document: document))
    }

    static func totalSize() -> Int64 {
        guard let enumerator = FileManager.default.enumerator(at: root, includingPropertiesForKeys: [.fileSizeKey]) else { return 0 }
        var total: Int64 = 0
        for case let url as URL in enumerator {
            total += Int64((try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0)
        }
        return total
    }
}

/// 导出与工具箱产物使用的临时目录，每次任务一个独立子目录。
enum Workspace {
    static let root = FileManager.default.temporaryDirectory.appending(path: "Workspace", directoryHint: .isDirectory)

    static func makeDirectory() throws -> URL {
        let url = root.appending(path: UUID().uuidString, directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    /// 启动时清空上次运行遗留的临时文件。
    static func purge() {
        try? FileManager.default.removeItem(at: root)
    }

    static func sanitizedFileName(_ name: String) -> String {
        let invalid = CharacterSet(charactersIn: "/\\:?%*|\"<>\n\r")
        let cleaned = name.components(separatedBy: invalid).joined(separator: " ").trimmingCharacters(in: .whitespaces)
        return cleaned.isEmpty ? String(localized: "Document") : String(cleaned.prefix(80))
    }

    static func fileSize(_ url: URL) -> Int64 {
        // 不用 URL.resourceValues：它会缓存在 URL 实例上，文件被替换后读到旧值。
        let attributes = try? FileManager.default.attributesOfItem(atPath: url.path(percentEncoded: false))
        return (attributes?[.size] as? NSNumber)?.int64Value ?? 0
    }
}
