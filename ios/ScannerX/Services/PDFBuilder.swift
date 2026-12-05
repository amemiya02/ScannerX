import CoreText
import UIKit

enum PageSize: String, CaseIterable, Identifiable, Sendable {
    case fit, a4, letter

    var id: String { rawValue }

    var title: String {
        switch self {
        case .fit: String(localized: "Auto")
        case .a4: "A4"
        case .letter: "Letter"
        }
    }

    /// 纵向尺寸（单位：pt）。`fit` 没有固定尺寸。
    var portraitSize: CGSize? {
        switch self {
        case .fit: nil
        case .a4: CGSize(width: 595.2, height: 841.8)
        case .letter: CGSize(width: 612, height: 792)
        }
    }
}

enum ExportQuality: String, CaseIterable, Identifiable, Sendable {
    case high, medium, low

    var id: String { rawValue }

    var title: String {
        switch self {
        case .high: String(localized: "Best")
        case .medium: String(localized: "Balanced")
        case .low: String(localized: "Compact")
        }
    }

    /// `nil` 表示直接使用已保存的页面图片，不再重新压缩。
    var recompression: (maxDimension: CGFloat, quality: CGFloat)? {
        switch self {
        case .high: nil
        case .medium: (2200, 0.6)
        case .low: (1500, 0.4)
        }
    }
}

struct PDFExportOptions: Sendable, Equatable {
    var pageSize: PageSize = .fit
    var quality: ExportQuality = .high
    var searchable = true
}

struct PDFPageInput: Sendable {
    var imageURL: URL
    var lines: [TextLine] = []
}

/// 把页面图片合成为 PDF，并可叠加一层不可见文字，使 PDF 可搜索、可选中复制。
enum PDFBuilder {
    static func build(pages: [PDFPageInput], options: PDFExportOptions, title: String? = nil, to output: URL) throws {
        let format = UIGraphicsPDFRendererFormat()
        format.documentInfo = [
            kCGPDFContextCreator as String: "ScannerX",
            kCGPDFContextTitle as String: title ?? "",
        ]
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: PageSize.a4.portraitSize!), format: format)
        var written = 0
        try renderer.writePDF(to: output) { context in
            for page in pages {
                autoreleasepool {
                    guard let image = loadImage(page.imageURL, quality: options.quality), image.size.width > 0, image.size.height > 0 else { return }
                    let layout = layout(imageSize: image.size, pageSize: options.pageSize)
                    context.beginPage(withBounds: layout.page, pageInfo: [:])
                    image.draw(in: layout.image)
                    if options.searchable {
                        drawTextLayer(page.lines, in: layout.image, context: context.cgContext)
                    }
                    written += 1
                }
            }
        }
        guard written > 0 else {
            try? FileManager.default.removeItem(at: output)
            throw PDFToolError.empty
        }
    }

    private static func loadImage(_ url: URL, quality: ExportQuality) -> UIImage? {
        guard let settings = quality.recompression else {
            // 由 JPEG 数据直接创建的图片会被原样嵌入 PDF，不会二次编码。
            return (try? Data(contentsOf: url)).flatMap { UIImage(data: $0) }
        }
        guard let source = ImageProcessor.load(url: url),
              let data = ImageProcessor.jpegData(ImageProcessor.limited(source, maxDimension: settings.maxDimension), quality: settings.quality)
        else { return nil }
        return UIImage(data: data)
    }

    static func layout(imageSize: CGSize, pageSize: PageSize) -> (page: CGRect, image: CGRect) {
        let isLandscape = imageSize.width > imageSize.height
        guard let portrait = pageSize.portraitSize else {
            // 自适应：长边对齐 A4 的长边，页面与图片等大。
            let longSide: CGFloat = 841.8
            let scale = longSide / max(imageSize.width, imageSize.height)
            let page = CGRect(x: 0, y: 0, width: (imageSize.width * scale).rounded(), height: (imageSize.height * scale).rounded())
            return (page, page)
        }
        let size = isLandscape ? CGSize(width: portrait.height, height: portrait.width) : portrait
        let page = CGRect(origin: .zero, size: size)
        let scale = min(size.width / imageSize.width, size.height / imageSize.height)
        let fitted = CGSize(width: imageSize.width * scale, height: imageSize.height * scale)
        let image = CGRect(x: (size.width - fitted.width) / 2, y: (size.height - fitted.height) / 2, width: fitted.width, height: fitted.height)
        return (page, image)
    }

    /// 用 Core Text 以“不可见”绘制模式把每行文字拉伸铺到它在图片上的位置。
    private static func drawTextLayer(_ lines: [TextLine], in imageRect: CGRect, context: CGContext) {
        guard !lines.isEmpty else { return }
        context.saveGState()
        context.setTextDrawingMode(.invisible)
        for line in lines {
            let rect = CGRect(
                x: imageRect.minX + line.box.minX * imageRect.width,
                y: imageRect.minY + line.box.minY * imageRect.height,
                width: line.box.width * imageRect.width,
                height: line.box.height * imageRect.height
            )
            guard rect.width > 1, rect.height > 1 else { continue }
            let font = UIFont.systemFont(ofSize: max(rect.height * 0.8, 1))
            let ctLine = CTLineCreateWithAttributedString(NSAttributedString(string: line.text, attributes: [.font: font]))
            var ascent: CGFloat = 0, descent: CGFloat = 0
            let width = CGFloat(CTLineGetTypographicBounds(ctLine, &ascent, &descent, nil))
            guard width > 0, ascent + descent > 0 else { continue }
            context.saveGState()
            // UIKit 的 PDF 上下文 y 轴向下；翻转成 Core Text 需要的 y 轴向上。
            context.translateBy(x: rect.minX, y: rect.maxY)
            context.scaleBy(x: rect.width / width, y: -rect.height / (ascent + descent))
            context.textMatrix = .identity
            context.textPosition = CGPoint(x: 0, y: descent)
            CTLineDraw(ctLine, context)
            context.restoreGState()
        }
        context.restoreGState()
    }
}
