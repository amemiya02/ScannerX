import SwiftUI
import UIKit

/// 页面图片的异步加载与内存缓存。解码在后台完成，并按显示尺寸降采样。
enum ImageLoader {
    // NSCache 自身是线程安全的。
    nonisolated(unsafe) private static let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.totalCostLimit = 160 * 1024 * 1024
        return cache
    }()

    private static func cacheKey(_ key: String, _ maxPixel: CGFloat) -> NSString {
        "\(key)@\(Int(maxPixel))" as NSString
    }

    static func cached(key: String, maxPixel: CGFloat) -> UIImage? {
        cache.object(forKey: cacheKey(key, maxPixel))
    }

    static func load(url: URL, key: String, maxPixel: CGFloat) async -> UIImage? {
        let cacheKey = cacheKey(key, maxPixel)
        if let hit = cache.object(forKey: cacheKey) { return hit }
        let image = await Task.detached(priority: .userInitiated) {
            ImageProcessor.downsampled(at: url, maxPixel: maxPixel)
        }.value
        if let image {
            cache.setObject(image, forKey: cacheKey, cost: Int(image.size.width * image.size.height * 4))
        }
        return image
    }
}

/// 显示一张页面图片；加载完成前显示纸张色占位。
struct PageImage: View {
    let url: URL
    let cacheKey: String
    var maxPixel: CGFloat = 640
    var contentMode: ContentMode = .fit

    @State private var image: UIImage?

    init(url: URL, cacheKey: String, maxPixel: CGFloat = 640, contentMode: ContentMode = .fit) {
        self.url = url
        self.cacheKey = cacheKey
        self.maxPixel = maxPixel
        self.contentMode = contentMode
        _image = State(initialValue: ImageLoader.cached(key: cacheKey, maxPixel: maxPixel))
    }

    init(page: ScanPage, maxPixel: CGFloat = 640, contentMode: ContentMode = .fit) {
        self.init(url: page.renderedURL, cacheKey: page.cacheKey, maxPixel: maxPixel, contentMode: contentMode)
    }

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else {
                Rectangle()
                    .fill(Color(.secondarySystemGroupedBackground))
                    .aspectRatio(3 / 4, contentMode: .fit)
            }
        }
        .task(id: cacheKey) {
            if let loaded = await ImageLoader.load(url: url, key: cacheKey, maxPixel: maxPixel) {
                image = loaded
            }
        }
    }
}

extension View {
    /// 纸张质感：圆角、极细描边和柔和的投影。
    func paper(cornerRadius: CGFloat = 10) -> some View {
        clipShape(.rect(cornerRadius: cornerRadius))
            .overlay {
                RoundedRectangle(cornerRadius: cornerRadius)
                    .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5)
            }
            .shadow(color: .black.opacity(0.07), radius: 10, y: 4)
    }
}

/// 全局进度浮层。
struct ActivityOverlay: View {
    let activity: Library.Activity

    var body: some View {
        ZStack {
            Color.black.opacity(0.18).ignoresSafeArea()
            VStack(spacing: 14) {
                if activity.total > 1 {
                    ProgressView(value: Double(activity.completed), total: Double(activity.total))
                        .progressViewStyle(.circular)
                        .controlSize(.large)
                } else {
                    ProgressView().controlSize(.large)
                }
                VStack(spacing: 4) {
                    Text(activity.title).font(.headline)
                    if activity.total > 1 {
                        Text("\(min(activity.completed + 1, activity.total)) / \(activity.total)")
                            .font(.subheadline.monospacedDigit())
                            .foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                    }
                }
            }
            .padding(.horizontal, 36)
            .padding(.vertical, 28)
            .glassEffect(.regular, in: .rect(cornerRadius: 28))
        }
        .transition(.opacity)
        .accessibilityElement(children: .combine)
    }
}

struct ShareSheet: UIViewControllerRepresentable {
    let items: [URL]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

struct SharePayload: Identifiable {
    let id = UUID()
    let urls: [URL]
}
