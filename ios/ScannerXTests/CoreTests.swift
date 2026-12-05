import CoreImage
import PDFKit
import Testing
import UIKit
@testable import ScannerX

// MARK: 测试素材

enum Fixture {
    static func directory() throws -> URL {
        let url = FileManager.default.temporaryDirectory.appending(path: "ScannerXTests-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    /// 生成一份带文字的 PDF，每页写着 “Page N marker”。
    static func pdf(pages: Int, name: String = "sample", size: CGSize = CGSize(width: 400, height: 600), in directory: URL) throws -> URL {
        let url = directory.appending(path: "\(name).pdf")
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: size))
        try renderer.writePDF(to: url) { context in
            for index in 1...pages {
                context.beginPage()
                ("Page \(index) marker \(name)" as NSString).draw(
                    at: CGPoint(x: 40, y: 60),
                    withAttributes: [.font: UIFont.systemFont(ofSize: 28)]
                )
            }
        }
        return url
    }

    /// 白底黑字的“纸张”图片。
    static func textImage(_ text: String, size: CGSize = CGSize(width: 1200, height: 800), in directory: URL, name: String = "page") throws -> URL {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let image = UIGraphicsImageRenderer(size: size, format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: size))
            (text as NSString).draw(
                in: CGRect(x: 80, y: 120, width: size.width - 160, height: size.height - 240),
                withAttributes: [.font: UIFont.systemFont(ofSize: 96, weight: .semibold), .foregroundColor: UIColor.black]
            )
        }
        let url = directory.appending(path: "\(name).jpg")
        try #require(image.jpegData(compressionQuality: 0.95)).write(to: url)
        return url
    }

    /// 读取渲染结果中某个归一化位置的 RGB（原点左上，0...1）。
    static func pixel(_ image: CIImage, x: CGFloat, y: CGFloat) -> (r: CGFloat, g: CGFloat, b: CGFloat) {
        let extent = image.extent
        var bytes = [UInt8](repeating: 0, count: 4)
        let point = CGRect(
            x: extent.minX + min(extent.width - 1, x * extent.width),
            y: extent.minY + min(extent.height - 1, (1 - y) * extent.height),
            width: 1, height: 1
        )
        ImageProcessor.context.render(image, toBitmap: &bytes, rowBytes: 4, bounds: point, format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
        return (CGFloat(bytes[0]) / 255, CGFloat(bytes[1]) / 255, CGFloat(bytes[2]) / 255)
    }

    static func solid(_ color: CIColor, _ rect: CGRect) -> CIImage {
        CIImage(color: color).cropped(to: rect)
    }
}

// MARK: 几何

struct QuadTests {
    @Test func fullQuadIsFullWithUnitArea() {
        #expect(Quad.full.isFull)
        #expect(abs(Quad.full.area - 1) < 1e-9)
        #expect(Quad.full.isConvex)
    }

    @Test func rotationMovesCornersClockwise() {
        // 左上角附近的一个小方块，顺时针转 90° 后应该出现在右上角附近。
        let quad = Quad(
            topLeft: CGPoint(x: 0.1, y: 0.1), topRight: CGPoint(x: 0.3, y: 0.1),
            bottomRight: CGPoint(x: 0.3, y: 0.2), bottomLeft: CGPoint(x: 0.1, y: 0.2)
        )
        let rotated = quad.rotatedClockwise()
        #expect(abs(rotated.topLeft.x - 0.8) < 1e-9 && abs(rotated.topLeft.y - 0.1) < 1e-9)
        #expect(abs(rotated.bottomRight.x - 0.9) < 1e-9 && abs(rotated.bottomRight.y - 0.3) < 1e-9)
        #expect(rotated.isConvex)
        #expect(abs(rotated.area - quad.area) < 1e-9)
    }

    @Test(arguments: 0..<4) func rotationRoundTrips(turns: Int) {
        let quad = Quad(
            topLeft: CGPoint(x: 0.12, y: 0.08), topRight: CGPoint(x: 0.9, y: 0.15),
            bottomRight: CGPoint(x: 0.85, y: 0.95), bottomLeft: CGPoint(x: 0.05, y: 0.8)
        )
        let back = quad.rotated(quarterTurns: turns).rotated(quarterTurns: 4 - turns)
        for (a, b) in zip(quad.points, back.points) {
            #expect(abs(a.x - b.x) < 1e-9 && abs(a.y - b.y) < 1e-9)
        }
    }

    @Test func concaveQuadIsRejected() {
        let quad = Quad(
            topLeft: CGPoint(x: 0, y: 0), topRight: CGPoint(x: 1, y: 0),
            bottomRight: CGPoint(x: 0.2, y: 0.2), bottomLeft: CGPoint(x: 0, y: 1)
        )
        #expect(!quad.isConvex)
    }
}

// MARK: 图像处理

struct ImageProcessorTests {
    /// 400×200 的图：左上角一块红色，其余为白色。
    private var marked: CIImage {
        let white = Fixture.solid(.white, CGRect(x: 0, y: 0, width: 400, height: 200))
        let red = Fixture.solid(.red, CGRect(x: 0, y: 150, width: 100, height: 50))
        return red.composited(over: white)
    }

    @Test func rotationIsClockwise() {
        let rotated = ImageProcessor.rotated(marked, quarterTurns: 1)
        #expect(rotated.extent.size == CGSize(width: 200, height: 400))
        #expect(rotated.extent.origin == .zero)
        // 左上角的红块应转到右上角。
        let topRight = Fixture.pixel(rotated, x: 0.9, y: 0.05)
        #expect(topRight.r > 0.8 && topRight.g < 0.3)
        let topLeft = Fixture.pixel(rotated, x: 0.1, y: 0.05)
        #expect(topLeft.g > 0.8)
    }

    @Test func perspectiveCorrectionCropsToQuad() {
        // 只保留左上四分之一：结果应以红色为主，尺寸约为 200×100。
        let quad = Quad(
            topLeft: CGPoint(x: 0, y: 0), topRight: CGPoint(x: 0.5, y: 0),
            bottomRight: CGPoint(x: 0.5, y: 0.5), bottomLeft: CGPoint(x: 0, y: 0.5)
        )
        let output = ImageProcessor.render(marked, quad: quad, quarterTurns: 0, filter: .original)
        #expect(abs(output.extent.width - 200) <= 2 && abs(output.extent.height - 100) <= 2)
        let corner = Fixture.pixel(output, x: 0.1, y: 0.1)
        #expect(corner.r > 0.8 && corner.g < 0.3)
        let far = Fixture.pixel(output, x: 0.9, y: 0.9)
        #expect(far.g > 0.8)
    }

    @Test func divideHelperDividesNumeratorByDenominator() {
        let rect = CGRect(x: 0, y: 0, width: 8, height: 8)
        let numerator = Fixture.solid(CIColor(red: 0.2, green: 0.2, blue: 0.2), rect)
        let denominator = Fixture.solid(CIColor(red: 0.8, green: 0.8, blue: 0.8), rect)
        let result = Fixture.pixel(ImageProcessor.divide(numerator, by: denominator).cropped(to: rect), x: 0.5, y: 0.5)
        // 深 / 浅 必然小于 1；若方向反了结果会被截到 1。
        #expect(result.r < 0.9)
    }

    @Test func monochromeFlattensUnevenLighting() {
        // 纸张左亮右暗（模拟阴影），中间有一条深色“笔画”。
        let rect = CGRect(x: 0, y: 0, width: 600, height: 400)
        let gradient = CIFilter(name: "CILinearGradient", parameters: [
            "inputPoint0": CIVector(x: 0, y: 0), "inputPoint1": CIVector(x: 600, y: 0),
            "inputColor0": CIColor(red: 0.95, green: 0.95, blue: 0.92), "inputColor1": CIColor(red: 0.45, green: 0.45, blue: 0.43),
        ])!.outputImage!.cropped(to: rect)
        let stroke = Fixture.solid(CIColor(red: 0.08, green: 0.08, blue: 0.08), CGRect(x: 100, y: 198, width: 400, height: 4))
        let output = ImageProcessor.apply(.mono, to: stroke.composited(over: gradient))
        #expect(output.extent == rect)
        let bright = Fixture.pixel(output, x: 0.1, y: 0.2)
        let shadowed = Fixture.pixel(output, x: 0.9, y: 0.2)
        #expect(bright.r > 0.95)
        #expect(shadowed.r > 0.95, "阴影中的纸张也应被推到白色")
        let ink = Fixture.pixel(output, x: 0.5, y: 0.5)
        #expect(ink.r < 0.2, "笔画应保持为黑色")
    }

    @Test(arguments: PageFilter.allCases) func everyFilterKeepsExtentAndEncodes(filter: PageFilter) throws {
        let output = ImageProcessor.apply(filter, to: marked)
        #expect(output.extent == marked.extent)
        let data = try #require(ImageProcessor.jpegData(output, quality: 0.8))
        let decoded = try #require(UIImage(data: data))
        #expect(decoded.size == CGSize(width: 400, height: 200))
    }

    @Test func limitedDownscalesLongestSide() {
        let big = Fixture.solid(.white, CGRect(x: 0, y: 0, width: 4000, height: 2000))
        let limited = ImageProcessor.limited(big, maxDimension: 1000)
        #expect(abs(limited.extent.width - 1000) <= 1 && abs(limited.extent.height - 500) <= 1)
        #expect(ImageProcessor.limited(marked, maxDimension: 1000).extent == marked.extent)
    }
}

// MARK: PDF 工具

struct PDFToolkitTests {
    @Test func parsesPageRanges() throws {
        #expect(try PDFToolkit.parseRanges("1-3, 5", pageCount: 10) == [0, 1, 2, 4])
        #expect(try PDFToolkit.parseRanges("8-", pageCount: 10) == [7, 8, 9])
        #expect(try PDFToolkit.parseRanges("-2，4、4", pageCount: 10) == [0, 1, 3])
        #expect(try PDFToolkit.parseRanges("3 1", pageCount: 3) == [2, 0])
        #expect(try PDFToolkit.parseRanges("1 - 3", pageCount: 40) == [0, 1, 2], "连接符两侧的空格不应改变含义")
        #expect(try PDFToolkit.parseRanges("2 ～ 3 , 7 -", pageCount: 8) == [1, 2, 6, 7])
        #expect(throws: PDFToolError.self) { try PDFToolkit.parseRanges("-", pageCount: 3) }
        #expect(throws: PDFToolError.self) { try PDFToolkit.parseRanges("", pageCount: 3) }
        #expect(throws: PDFToolError.self) { try PDFToolkit.parseRanges("0-2", pageCount: 3) }
        #expect(throws: PDFToolError.self) { try PDFToolkit.parseRanges("2-9", pageCount: 3) }
        #expect(throws: PDFToolError.self) { try PDFToolkit.parseRanges("3-1", pageCount: 3) }
        #expect(throws: PDFToolError.self) { try PDFToolkit.parseRanges("a", pageCount: 3) }
    }

    @Test func mergeKeepsOrderAndText() throws {
        let dir = try Fixture.directory()
        let a = try Fixture.pdf(pages: 2, name: "alpha", in: dir)
        let b = try Fixture.pdf(pages: 3, name: "beta", in: dir)
        let output = dir.appending(path: "merged.pdf")
        try PDFToolkit.merge([a, b], to: output)
        let merged = try #require(PDFDocument(url: output))
        #expect(merged.pageCount == 5)
        #expect(merged.page(at: 0)?.string?.contains("Page 1 marker alpha") == true)
        #expect(merged.page(at: 4)?.string?.contains("Page 3 marker beta") == true)
    }

    @Test func extractAndSplit() throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 5, in: dir)
        let output = dir.appending(path: "extract.pdf")
        try PDFToolkit.extract(source, pages: [4, 0], to: output)
        let extracted = try #require(PDFDocument(url: output))
        #expect(extracted.pageCount == 2)
        #expect(extracted.page(at: 0)?.string?.contains("Page 5") == true)
        #expect(extracted.page(at: 1)?.string?.contains("Page 1") == true)

        let parts = try PDFToolkit.splitAll(source, into: try Fixture.directory())
        #expect(parts.count == 5)
        #expect(parts.map(\.lastPathComponent) == ["sample-01.pdf", "sample-02.pdf", "sample-03.pdf", "sample-04.pdf", "sample-05.pdf"])
        #expect(PDFDocument(url: parts[2])?.page(at: 0)?.string?.contains("Page 3") == true)
    }

    @Test func reorganizeReordersDeletesAndRotates() throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 3, in: dir)
        let output = dir.appending(path: "organized.pdf")
        try PDFToolkit.reorganize(source, edits: [PageEdit(sourceIndex: 2, rotation: 90), PageEdit(sourceIndex: 0, rotation: -90)], to: output)
        let result = try #require(PDFDocument(url: output))
        #expect(result.pageCount == 2)
        #expect(result.page(at: 0)?.string?.contains("Page 3") == true)
        #expect(result.page(at: 0)?.rotation == 90)
        #expect(result.page(at: 1)?.rotation == 270)
        #expect(PDFToolkit.displaySize(of: try #require(result.page(at: 0))) == CGSize(width: 600, height: 400))
    }

    @Test func encryptThenDecryptRoundTrips() throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 2, in: dir)
        let locked = dir.appending(path: "locked.pdf")
        try PDFToolkit.encrypt(source, password: "s3cret", to: locked)

        let probe = try #require(PDFDocument(url: locked))
        #expect(probe.isEncrypted && probe.isLocked)
        #expect(PDFToolkit.info(locked) == PDFToolkit.Info(pageCount: 0, isLocked: true))
        #expect(throws: PDFToolError.locked("locked.pdf")) { try PDFToolkit.open(locked) }
        #expect(throws: PDFToolError.wrongPassword) { try PDFToolkit.open(locked, password: "nope") }

        let unlocked = dir.appending(path: "unlocked.pdf")
        try PDFToolkit.decrypt(locked, password: "s3cret", to: unlocked)
        let result = try #require(PDFDocument(url: unlocked))
        #expect(!result.isEncrypted && !result.isLocked)
        #expect(result.pageCount == 2)
        #expect(result.page(at: 1)?.string?.contains("Page 2") == true)
        #expect(throws: PDFToolError.notEncrypted) { try PDFToolkit.decrypt(source, password: "x", to: dir.appending(path: "x.pdf")) }
    }

    @Test func watermarkKeepsPagesAndAddsText() throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 2, in: dir)
        let output = dir.appending(path: "marked.pdf")
        try PDFToolkit.watermark(source, watermark: Watermark(text: "CONFIDENTIAL", tiled: false), to: output)
        let result = try #require(PDFDocument(url: output))
        #expect(result.pageCount == 2)
        let page = try #require(result.page(at: 0))
        #expect(page.bounds(for: .mediaBox).size == CGSize(width: 400, height: 600))
        #expect(page.string?.contains("Page 1 marker") == true, "原有文字应保持可搜索")
        #expect(page.string?.contains("CONFIDENTIAL") == true)
    }

    @Test func rasterCompressionKeepsGeometry() throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 3, in: dir)
        for level in CompressionLevel.allCases {
            let output = dir.appending(path: "compressed-\(level.rawValue).pdf")
            try PDFToolkit.compress(source, level: level, to: output)
            let result = try #require(PDFDocument(url: output))
            #expect(result.pageCount == 3)
            #expect(result.page(at: 0)?.bounds(for: .mediaBox).size == CGSize(width: 400, height: 600))
            #expect(Workspace.fileSize(output) <= Workspace.fileSize(source), "压缩结果不应比原文件大")
        }
    }

    @Test func compressionShrinksImageHeavyPDF() throws {
        let dir = try Fixture.directory()
        // 用高分辨率噪点图构造一个“扫描件”PDF。
        let noise = CIFilter(name: "CIRandomGenerator")!.outputImage!.cropped(to: CGRect(x: 0, y: 0, width: 2400, height: 3200))
        let imageURL = dir.appending(path: "noise.jpg")
        try ImageProcessor.writeJPEG(noise, to: imageURL, quality: 0.95)
        let source = dir.appending(path: "scan.pdf")
        try PDFBuilder.build(pages: [PDFPageInput(imageURL: imageURL)], options: PDFExportOptions(), to: source)
        let output = dir.appending(path: "small.pdf")
        try PDFToolkit.compress(source, level: .strong, to: output)
        #expect(Workspace.fileSize(output) < Workspace.fileSize(source) / 2)
    }

    @Test func rasterizeHonoursRotation() throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 1, in: dir)
        let rotated = dir.appending(path: "rotated.pdf")
        try PDFToolkit.reorganize(source, edits: [PageEdit(sourceIndex: 0, rotation: 90)], to: rotated)
        let images = try PDFToolkit.rasterize(rotated, dpi: 72, into: try Fixture.directory())
        #expect(images.count == 1)
        let image = try #require(UIImage(contentsOfFile: images[0].path))
        #expect(image.size == CGSize(width: 600, height: 400))
        // 文字原本在左上角，顺时针旋转 90° 后应位于右上角。
        let ci = try #require(ImageProcessor.load(url: images[0]))
        func darkness(_ x0: CGFloat, _ x1: CGFloat, _ y0: CGFloat, _ y1: CGFloat) -> Int {
            var count = 0
            for xi in 0..<20 { for yi in 0..<20 {
                let p = Fixture.pixel(ci, x: x0 + (x1 - x0) * CGFloat(xi) / 20, y: y0 + (y1 - y0) * CGFloat(yi) / 20)
                if p.r < 0.5 { count += 1 }
            } }
            return count
        }
        #expect(darkness(0.75, 0.95, 0.05, 0.8) > 0, "右上区域应有文字")
        #expect(darkness(0.05, 0.4, 0.3, 0.95) == 0, "左下区域应为空白")
    }

    @Test func extractTextReadsTextLayer() async throws {
        let dir = try Fixture.directory()
        let source = try Fixture.pdf(pages: 2, in: dir)
        let text = try await PDFToolkit.extractText(source)
        #expect(text.contains("Page 1 marker") && text.contains("Page 2 marker"))
    }
}

// MARK: PDF 生成

struct PDFBuilderTests {
    @Test func layoutFitsImageInsidePage() {
        let fit = PDFBuilder.layout(imageSize: CGSize(width: 1000, height: 2000), pageSize: .fit)
        #expect(fit.page == fit.image)
        #expect(abs(fit.page.height - 841.8) < 1 && abs(fit.page.width - 421) < 1)

        let a4 = PDFBuilder.layout(imageSize: CGSize(width: 2000, height: 1000), pageSize: .a4)
        #expect(a4.page.width > a4.page.height, "横向图片应使用横向纸张")
        #expect(a4.page.contains(a4.image.insetBy(dx: 0.01, dy: 0.01)))
        #expect(abs(a4.image.width / a4.image.height - 2) < 0.01)
    }

    @Test func searchablePDFContainsInvisibleText() throws {
        let dir = try Fixture.directory()
        let blank = dir.appending(path: "blank.jpg")
        try ImageProcessor.writeJPEG(Fixture.solid(.white, CGRect(x: 0, y: 0, width: 1000, height: 1400)), to: blank, quality: 0.9)
        let lines = [
            TextLine(text: "Invoice 2026 total", box: CGRect(x: 0.1, y: 0.1, width: 0.6, height: 0.04)),
            TextLine(text: "发票合计金额", box: CGRect(x: 0.1, y: 0.2, width: 0.4, height: 0.04)),
        ]
        let output = dir.appending(path: "searchable.pdf")
        try PDFBuilder.build(pages: [PDFPageInput(imageURL: blank, lines: lines)], options: PDFExportOptions(), title: "T", to: output)

        let document = try #require(PDFDocument(url: output))
        #expect(document.pageCount == 1)
        let page = try #require(document.page(at: 0))
        #expect(page.string?.contains("Invoice 2026 total") == true)
        #expect(page.string?.contains("发票合计金额") == true)
        #expect(!document.findString("合计", withOptions: []).isEmpty)

        // 文字层必须不可见：整页渲染出来应仍是纯白。
        let rendered = PDFToolkit.render(page, dpi: 72)
        let ci = try #require(CIImage(image: rendered))
        for y in stride(from: 0.08, through: 0.26, by: 0.01) {
            for x in stride(from: 0.1, through: 0.7, by: 0.02) {
                #expect(Fixture.pixel(ci, x: x, y: y).r > 0.97)
            }
        }
    }

    @Test func nonSearchableOmitsTextAndLowerQualityIsSmaller() throws {
        let dir = try Fixture.directory()
        let noise = CIFilter(name: "CIRandomGenerator")!.outputImage!.cropped(to: CGRect(x: 0, y: 0, width: 2400, height: 3200))
        let imageURL = dir.appending(path: "noise.jpg")
        try ImageProcessor.writeJPEG(noise, to: imageURL, quality: 0.9)
        let page = PDFPageInput(imageURL: imageURL, lines: [TextLine(text: "hidden", box: CGRect(x: 0.1, y: 0.1, width: 0.3, height: 0.05))])

        let high = dir.appending(path: "high.pdf"), low = dir.appending(path: "low.pdf")
        try PDFBuilder.build(pages: [page], options: PDFExportOptions(quality: .high, searchable: false), to: high)
        try PDFBuilder.build(pages: [page], options: PDFExportOptions(quality: .low, searchable: false), to: low)
        #expect(PDFDocument(url: high)?.page(at: 0)?.string?.contains("hidden") != true)
        #expect(Workspace.fileSize(low) < Workspace.fileSize(high) / 2)
        // 原画质：JPEG 应被原样嵌入，PDF 不应明显大于图片本身。
        #expect(Workspace.fileSize(high) < Workspace.fileSize(imageURL) + 20_000)
    }

    @Test func buildingWithNoReadablePagesThrows() throws {
        let dir = try Fixture.directory()
        #expect(throws: PDFToolError.empty) {
            try PDFBuilder.build(pages: [PDFPageInput(imageURL: dir.appending(path: "missing.jpg"))], options: PDFExportOptions(), to: dir.appending(path: "x.pdf"))
        }
    }
}

// MARK: OCR

struct TextRecognizerTests {
    @Test func recognizesPrintedText() async throws {
        let dir = try Fixture.directory()
        let image = try Fixture.textImage("HELLO SCANNER", in: dir)
        let lines = try await TextRecognizer.recognize(imageAt: image)
        let text = lines.map(\.text).joined(separator: " ").uppercased()
        #expect(text.contains("HELLO"))
        let first = try #require(lines.first)
        // 文字画在图片上半部分，识别框应落在上半部分且在单位范围内。
        #expect(first.box.minY >= 0 && first.box.maxY <= 0.6 && first.box.minX >= 0 && first.box.maxX <= 1)
    }
}
