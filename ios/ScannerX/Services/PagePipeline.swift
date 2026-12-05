import CoreImage
import Foundation

/// 把输入图片落盘成页面文件，以及在编辑后重新生成成品图。全部在后台执行。
enum PagePipeline {
    struct Ingested: Sendable {
        let id: UUID
        let quad: Quad?
    }

    static let maxSourceDimension: CGFloat = 4096

    static func ingest(_ data: Data, document: UUID, detectEdges: Bool, filter: PageFilter) async throws -> Ingested {
        guard let image = ImageProcessor.load(data: data) else { throw ProcessingError.unreadableImage }
        let id = UUID()
        try PageStore.prepare(document: document)
        let sourceURL = PageStore.sourceURL(document: document, page: id)
        try ImageProcessor.writeJPEG(ImageProcessor.limited(image, maxDimension: maxSourceDimension), to: sourceURL, quality: 0.9)
        let quad = detectEdges ? await DocumentDetector.detect(imageAt: sourceURL) : nil
        do {
            try render(document: document, page: id, quad: quad, quarterTurns: 0, filter: filter)
        } catch {
            // 失败时不留下没有对应页面记录的孤儿文件。
            PageStore.removePage(document: document, page: id)
            throw error
        }
        return Ingested(id: id, quad: quad)
    }

    static func render(document: UUID, page: UUID, quad: Quad?, quarterTurns: Int, filter: PageFilter) throws {
        let sourceURL = PageStore.sourceURL(document: document, page: page)
        let renderedURL = PageStore.renderedURL(document: document, page: page)
        let isIdentity = (quad == nil || quad!.isFull) && quarterTurns % 4 == 0 && filter == .original
        if isIdentity {
            // 没有任何编辑时直接复制，避免二次有损压缩。
            let data = try Data(contentsOf: sourceURL)
            try data.write(to: renderedURL, options: .atomic)
            return
        }
        guard let source = ImageProcessor.load(url: sourceURL) else { throw ProcessingError.unreadableImage }
        let output = ImageProcessor.render(source, quad: quad, quarterTurns: quarterTurns, filter: filter)
        try ImageProcessor.writeJPEG(output, to: renderedURL, quality: 0.85)
    }

    static func recognizeText(document: UUID, page: UUID) async throws -> [TextLine] {
        try await TextRecognizer.recognize(imageAt: PageStore.renderedURL(document: document, page: page))
    }
}
