import CoreImage
import CoreImage.CIFilterBuiltins
import ImageIO
import UIKit

/// 基于 Core Image 的页面图像处理：透视矫正、旋转、滤镜、编码。
enum ImageProcessor {
    static let context = CIContext(options: [.cacheIntermediates: false])
    private static let sRGB = CGColorSpace(name: CGColorSpace.sRGB)!

    // MARK: 读取

    static func load(data: Data) -> CIImage? {
        CIImage(data: data, options: [.applyOrientationProperty: true]).map(normalized)
    }

    static func load(url: URL) -> CIImage? {
        CIImage(contentsOf: url, options: [.applyOrientationProperty: true]).map(normalized)
    }

    /// 把图像范围的原点移回 (0, 0)。
    static func normalized(_ image: CIImage) -> CIImage {
        let origin = image.extent.origin
        guard origin != .zero else { return image }
        return image.transformed(by: CGAffineTransform(translationX: -origin.x, y: -origin.y))
    }

    /// 最长边超过 `maxDimension` 时等比缩小。
    static func limited(_ image: CIImage, maxDimension: CGFloat) -> CIImage {
        let longest = max(image.extent.width, image.extent.height)
        guard longest > maxDimension else { return image }
        let filter = CIFilter.lanczosScaleTransform()
        filter.inputImage = image
        filter.scale = Float(maxDimension / longest)
        filter.aspectRatio = 1
        guard let output = filter.outputImage else { return image }
        return normalized(output.cropped(to: output.extent.integral))
    }

    // MARK: 渲染管线

    static func render(_ source: CIImage, quad: Quad?, quarterTurns: Int, filter: PageFilter) -> CIImage {
        var image = normalized(source)
        if let quad, !quad.isFull {
            image = perspectiveCorrected(image, quad: quad)
        }
        image = rotated(image, quarterTurns: quarterTurns)
        return apply(filter, to: image)
    }

    static func perspectiveCorrected(_ image: CIImage, quad: Quad) -> CIImage {
        let extent = image.extent
        // Quad 的原点在左上，Core Image 的原点在左下。
        func point(_ p: CGPoint) -> CGPoint {
            CGPoint(x: p.x * extent.width, y: (1 - p.y) * extent.height)
        }
        let filter = CIFilter.perspectiveCorrection()
        filter.inputImage = image
        filter.topLeft = point(quad.topLeft)
        filter.topRight = point(quad.topRight)
        filter.bottomRight = point(quad.bottomRight)
        filter.bottomLeft = point(quad.bottomLeft)
        guard let output = filter.outputImage, !output.extent.isEmpty, !output.extent.isInfinite else { return image }
        return normalized(output)
    }

    static func rotated(_ image: CIImage, quarterTurns: Int) -> CIImage {
        switch ((quarterTurns % 4) + 4) % 4 {
        case 1: normalized(image.oriented(.right))
        case 2: normalized(image.oriented(.down))
        case 3: normalized(image.oriented(.left))
        default: image
        }
    }

    static func apply(_ filter: PageFilter, to image: CIImage) -> CIImage {
        switch filter {
        case .original: image
        case .enhance: enhanced(image)
        case .grayscale: desaturated(enhanced(image))
        case .mono: monochrome(image)
        }
    }

    /// 系统内置的文档增强：提亮纸张、去除阴影、加深字迹。
    private static func enhanced(_ image: CIImage) -> CIImage {
        let filter = CIFilter.documentEnhancer()
        filter.inputImage = image
        filter.amount = 1
        return filter.outputImage?.cropped(to: image.extent) ?? image
    }

    private static func desaturated(_ image: CIImage) -> CIImage {
        let filter = CIFilter.colorControls()
        filter.inputImage = image
        filter.saturation = 0
        return filter.outputImage ?? image
    }

    /// 自适应黑白：先估计纸张背景亮度并除掉（消除光照不均与阴影），再拉伸色阶。
    private static func monochrome(_ image: CIImage) -> CIImage {
        let extent = image.extent
        let gray = desaturated(image)
        let longest = max(extent.width, extent.height)

        // 背景估计：最大值形态学滤波抹掉深色笔画，再模糊得到平滑的光照图。
        let dilate = CIFilter.morphologyMaximum()
        dilate.inputImage = gray.clampedToExtent()
        dilate.radius = Float(max(3, longest / 180))
        let background = (dilate.outputImage ?? gray)
            .applyingGaussianBlur(sigma: max(4, longest / 120))
            .cropped(to: extent)

        let flattened = divide(gray, by: background).cropped(to: extent)

        // 色阶：0.55 以下压到黑，0.9 以上推到白，中间保留抗锯齿过渡。
        let low: CGFloat = 0.55, high: CGFloat = 0.9
        let scale = 1 / (high - low)
        let levels = CIFilter.colorMatrix()
        levels.inputImage = flattened
        levels.rVector = CIVector(x: scale, y: 0, z: 0, w: 0)
        levels.gVector = CIVector(x: 0, y: scale, z: 0, w: 0)
        levels.bVector = CIVector(x: 0, y: 0, z: scale, w: 0)
        levels.aVector = CIVector(x: 0, y: 0, z: 0, w: 1)
        levels.biasVector = CIVector(x: -low * scale, y: -low * scale, z: -low * scale, w: 0)

        let clamp = CIFilter.colorClamp()
        clamp.inputImage = levels.outputImage
        clamp.minComponents = CIVector(x: 0, y: 0, z: 0, w: 1)
        clamp.maxComponents = CIVector(x: 1, y: 1, z: 1, w: 1)
        return clamp.outputImage?.cropped(to: extent) ?? gray
    }

    /// 逐像素相除：`numerator / denominator`。
    static func divide(_ numerator: CIImage, by denominator: CIImage) -> CIImage {
        let filter = CIFilter.divideBlendMode()
        filter.inputImage = denominator
        filter.backgroundImage = numerator
        return filter.outputImage ?? numerator
    }

    // MARK: 输出

    static func jpegData(_ image: CIImage, quality: CGFloat) -> Data? {
        let key = CIImageRepresentationOption(rawValue: kCGImageDestinationLossyCompressionQuality as String)
        return context.jpegRepresentation(of: image, colorSpace: sRGB, options: [key: quality])
    }

    static func writeJPEG(_ image: CIImage, to url: URL, quality: CGFloat) throws {
        guard let data = jpegData(image, quality: quality) else { throw ProcessingError.encodingFailed }
        try data.write(to: url, options: .atomic)
    }

    static func uiImage(_ image: CIImage) -> UIImage? {
        context.createCGImage(image, from: image.extent).map { UIImage(cgImage: $0) }
    }

    /// 用 ImageIO 直接解码出缩小后的位图，避免把整张大图读进内存。
    static func downsampled(at url: URL, maxPixel: CGFloat) -> UIImage? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel,
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: image)
    }
}

enum ProcessingError: LocalizedError {
    case unreadableImage
    case encodingFailed

    var errorDescription: String? {
        switch self {
        case .unreadableImage: String(localized: "Couldn't read this image.")
        case .encodingFailed: String(localized: "Couldn't encode the image.")
        }
    }
}
