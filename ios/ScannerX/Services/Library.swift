import Foundation
import Observation
import SwiftData
import SwiftUI

/// 文档库的唯一写入口：负责导入、编辑、识别与导出，并把耗时工作放到后台。
@MainActor
@Observable
final class Library {
    struct Activity: Equatable {
        var title: String
        var completed = 0
        var total = 0
    }

    let context: ModelContext
    /// 非空时界面显示全局进度浮层。
    var activity: Activity?
    private var ocrTasks: [UUID: Task<Void, Never>] = [:]
    private var editTasks: [UUID: Task<Void, Never>] = [:]
    /// 正在识别文字的页面。
    var recognizing: Set<UUID> { Set(ocrTasks.keys) }
    var lastError: String?

    init(context: ModelContext) {
        self.context = context
    }

    // MARK: 创建与导入

    static func defaultTitle(date: Date = .now) -> String {
        String(localized: "Scan \(date.formatted(.dateTime.month().day().hour().minute()))")
    }

    func makeDocument(title: String? = nil) -> ScanDocument {
        let document = ScanDocument(title: title ?? Self.defaultTitle())
        context.insert(document)
        return document
    }

    /// 依次读取 `count` 张图片并追加为页面。返回成功添加的页数。
    @discardableResult
    func addPages(
        to document: ScanDocument,
        count: Int,
        detectEdges: Bool,
        filter: PageFilter,
        activityTitle: String = String(localized: "Processing"),
        load: @MainActor (Int) async throws -> Data?
    ) async -> Int {
        guard count > 0 else { return 0 }
        activity = Activity(title: activityTitle, completed: 0, total: count)
        defer { activity = nil }
        let documentID = document.id
        var order = (document.pages.map(\.order).max() ?? -1) + 1
        var added = 0
        for index in 0..<count {
            do {
                if let data = try await load(index) {
                    let ingested = try await PagePipeline.ingest(data, document: documentID, detectEdges: detectEdges, filter: filter)
                    let page = ScanPage(id: ingested.id, documentID: documentID, order: order, filter: filter, quad: ingested.quad)
                    page.document = document
                    context.insert(page)
                    order += 1
                    added += 1
                }
            } catch {
                lastError = error.localizedDescription
            }
            activity?.completed = index + 1
        }
        if added > 0 {
            document.updatedAt = .now
            try? context.save()
        }
        return added
    }

    /// 把 PDF 的每一页栅格化后导入为一个新文档。
    func importPDF(at url: URL) async -> ScanDocument? {
        activity = Activity(title: String(localized: "Reading PDF"))
        let scratch: URL
        let images: [URL]
        do {
            scratch = try Workspace.makeDirectory()
            images = try await Task.detached { try PDFToolkit.rasterize(url, dpi: 200, quality: 0.9, into: scratch) }.value
        } catch {
            activity = nil
            lastError = error.localizedDescription
            return nil
        }
        defer { try? FileManager.default.removeItem(at: scratch) }
        let document = makeDocument(title: url.deletingPathExtension().lastPathComponent)
        let added = await addPages(to: document, count: images.count, detectEdges: false, filter: .original, activityTitle: String(localized: "Importing PDF")) { index in
            try await FileImport.read(images[index])
        }
        guard added > 0 else {
            delete(document)
            return nil
        }
        return document
    }

    // MARK: 编辑

    /// 修改页面的裁剪、旋转（相对当前再顺时针转 `rotateBy` 个 90°）或滤镜并重新渲染。
    /// 同一页的修改按调用顺序排队执行，每次都基于上一次完成后的最新状态计算。
    func update(_ page: ScanPage, quad: Quad?? = nil, rotateBy: Int = 0, filter: PageFilter? = nil) async {
        guard !page.isDeleted, page.modelContext != nil else { return }
        let pageID = page.id
        let previous = editTasks[pageID]
        let task = Task {
            await previous?.value
            await applyUpdate(page, quad: quad, rotateBy: rotateBy, filter: filter)
        }
        editTasks[pageID] = task
        await task.value
        if editTasks[pageID] == task {
            editTasks[pageID] = nil
        }
    }

    private func applyUpdate(_ page: ScanPage, quad: Quad??, rotateBy: Int, filter: PageFilter?) async {
        guard !page.isDeleted, page.modelContext != nil else { return }
        let oldQuad = page.quad
        let newQuad = quad ?? oldQuad
        let newTurns = (((page.quarterTurns + rotateBy) % 4) + 4) % 4
        let newFilter = filter ?? page.filter
        let quadChanged = switch (oldQuad, newQuad) {
        case (nil, nil): false
        case (let old?, let new?): !old.isClose(to: new)
        default: true
        }
        let geometryChanged = quadChanged || newTurns != page.quarterTurns
        guard geometryChanged || newFilter != page.filter else { return }
        let (documentID, pageID) = (page.documentID, page.id)
        do {
            try await Task.detached(priority: .userInitiated) {
                try PagePipeline.render(document: documentID, page: pageID, quad: newQuad, quarterTurns: newTurns, filter: newFilter)
            }.value
        } catch {
            lastError = error.localizedDescription
            return
        }
        guard !page.isDeleted, page.modelContext != nil else {
            // 渲染期间页面被删除：把刚写出的成品图一并清掉。
            PageStore.removePage(document: documentID, page: pageID)
            return
        }
        page.quad = newQuad
        page.quarterTurns = newTurns
        page.filter = newFilter
        page.revision += 1
        if geometryChanged {
            // 文字位置已变化，旧的识别结果作废。
            page.text = nil
            page.linesData = nil
        }
        page.document?.updatedAt = .now
        try? context.save()
        if geometryChanged, UserDefaults.standard.object(forKey: SettingsKey.autoOCR) as? Bool ?? true {
            Task { await recognize([page]) }
        }
    }

    func move(_ ids: [UUID], before target: UUID?, in document: ScanDocument) {
        var pages = document.orderedPages
        pages.reorder(moving: ids, before: target)
        for (index, page) in pages.enumerated() where page.order != index {
            page.order = index
        }
        document.updatedAt = .now
        try? context.save()
    }

    func delete(_ page: ScanPage) {
        let document = page.document
        PageStore.removePage(document: page.documentID, page: page.id)
        context.delete(page)
        if let document {
            for (index, remaining) in document.orderedPages.filter({ $0.id != page.id }).enumerated() {
                remaining.order = index
            }
            document.updatedAt = .now
        }
        try? context.save()
    }

    func delete(_ document: ScanDocument) {
        PageStore.removeDocument(document.id)
        context.delete(document)
        try? context.save()
    }

    // MARK: 文字识别

    func recognize(_ document: ScanDocument, force: Bool = false) async {
        await recognize(document.orderedPages, force: force)
    }

    /// 识别尚无文字的页面（`force` 时全部重新识别）。同一页同一时刻只会有一个识别任务，
    /// 重复调用会等待在途任务结束，因此返回时结果一定已经写回。
    func recognize(_ pages: [ScanPage], force: Bool = false) async {
        for page in pages {
            // 已删除的模型不能再读取任何属性。
            guard !page.isDeleted, page.modelContext != nil else { continue }
            var mustRun = force
            // 第二轮用于处理“识别期间页面又被编辑，结果作废”的情况。
            for _ in 0..<2 {
                let pageID = page.id
                while let running = ocrTasks[pageID] {
                    await running.value
                    guard !page.isDeleted, page.modelContext != nil else { break }
                }
                guard !page.isDeleted, page.modelContext != nil, mustRun || page.text == nil else { break }
                mustRun = false
                let (documentID, revision) = (page.documentID, page.revision)
                let task = Task {
                    let lines = try? await PagePipeline.recognizeText(document: documentID, page: pageID)
                    ocrTasks[pageID] = nil
                    guard !page.isDeleted, page.modelContext != nil, page.revision == revision else { return }
                    // 识别失败时记为“没有文字”，避免界面一直停在识别中。
                    page.lines = lines ?? []
                    page.text = (lines ?? []).map(\.text).joined(separator: "\n")
                }
                ocrTasks[pageID] = task
                await task.value
            }
        }
        try? context.save()
    }

    // MARK: 导出

    func exportPDF(_ document: ScanDocument, options: PDFExportOptions) async throws -> URL {
        if options.searchable {
            await recognize(document)
        }
        let inputs = document.orderedPages.map { PDFPageInput(imageURL: $0.renderedURL, lines: $0.lines) }
        let title = document.title
        let output = try Workspace.makeDirectory().appending(path: Workspace.sanitizedFileName(title) + ".pdf")
        try await Task.detached(priority: .userInitiated) {
            try PDFBuilder.build(pages: inputs, options: options, title: title, to: output)
        }.value
        return output
    }

    func exportImages(_ document: ScanDocument) async throws -> [URL] {
        let pages = document.orderedPages.map(\.renderedURL)
        let base = Workspace.sanitizedFileName(document.title)
        let directory = try Workspace.makeDirectory()
        return try await Task.detached {
            let digits = max(2, String(pages.count).count)
            return try pages.enumerated().map { index, url in
                let output = directory.appending(path: "\(base)-\(String(index + 1).leftPadded(to: digits)).jpg")
                try FileManager.default.copyItem(at: url, to: output)
                return output
            }
        }.value
    }

    func exportText(_ document: ScanDocument) async throws -> URL {
        await recognize(document)
        let output = try Workspace.makeDirectory().appending(path: Workspace.sanitizedFileName(document.title) + ".txt")
        try document.fullText.write(to: output, atomically: true, encoding: .utf8)
        return output
    }
}

extension Array where Element: Identifiable {
    /// 把 `ids` 对应的元素（保持原有相对顺序）移到 `target` 之前；`target` 为空时移到末尾。
    mutating func reorder(moving ids: [Element.ID], before target: Element.ID?) {
        // 目标本身也在被移动的元素里时，位置不变。
        if let target, ids.contains(target) { return }
        let moving = filter { ids.contains($0.id) }
        guard !moving.isEmpty else { return }
        removeAll { ids.contains($0.id) }
        let index = target.flatMap { id in firstIndex { $0.id == id } } ?? count
        insert(contentsOf: moving, at: index)
    }
}

enum SettingsKey {
    static let autoOCR = "autoOCR"
    static let photoFilter = "photoFilter"
    static let exportQuality = "exportQuality"
    static let exportPageSize = "exportPageSize"
    static let exportSearchable = "exportSearchable"
    static let librarySort = "librarySort"
    static let autoUpdateCheck = "autoUpdateCheck"
    static let lastUpdateCheck = "lastUpdateCheck"
    static let skippedVersion = "skippedVersion"
}
