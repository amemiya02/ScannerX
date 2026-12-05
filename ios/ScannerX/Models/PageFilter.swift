import Foundation

enum PageFilter: String, CaseIterable, Identifiable, Codable, Sendable {
    case original
    case enhance
    case grayscale
    case mono

    var id: String { rawValue }

    var title: String {
        switch self {
        case .original: String(localized: "Original")
        case .enhance: String(localized: "Enhance")
        case .grayscale: String(localized: "Grayscale")
        case .mono: String(localized: "Black & white")
        }
    }
}

/// OCR 识别出的一行文字。`box` 为归一化坐标，原点在左上角。
struct TextLine: Codable, Hashable, Sendable {
    var text: String
    var box: CGRect
}
