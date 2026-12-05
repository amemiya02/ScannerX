import CoreGraphics
import Foundation
import Vision

/// 用 Vision 的文档分割模型在照片中寻找纸张边缘。
enum DocumentDetector {
    static func detect(imageAt url: URL) async -> Quad? {
        let request = DetectDocumentSegmentationRequest()
        guard let observation = try? await request.perform(on: url), observation.confidence > 0.5 else { return nil }
        // Vision 的归一化坐标原点在左下。
        func convert(_ p: NormalizedPoint) -> CGPoint { CGPoint(x: p.x, y: 1 - p.y) }
        let quad = Quad(
            topLeft: convert(observation.topLeft),
            topRight: convert(observation.topRight),
            bottomRight: convert(observation.bottomRight),
            bottomLeft: convert(observation.bottomLeft)
        ).clamped()
        guard quad.isConvex, quad.area > 0.08 else { return nil }
        return quad
    }
}

/// 设备端文字识别。
enum TextRecognizer {
    static let preferredLanguages = ["zh-Hans", "zh-Hant", "en-US"]

    static func recognize(imageAt url: URL) async throws -> [TextLine] {
        var request = RecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        request.automaticallyDetectsLanguage = true
        let supported = Set(request.supportedRecognitionLanguages.map(\.maximalIdentifier))
        let languages = preferredLanguages
            .map { Locale.Language(identifier: $0) }
            .filter { supported.contains($0.maximalIdentifier) }
        if !languages.isEmpty {
            request.recognitionLanguages = languages
        }
        let observations = try await request.perform(on: url)
        return observations.compactMap { observation in
            guard let text = observation.topCandidates(1).first?.string, !text.isEmpty else { return nil }
            let box = observation.boundingBox.cgRect
            return TextLine(text: text, box: CGRect(x: box.minX, y: 1 - box.maxY, width: box.width, height: box.height))
        }
    }
}
