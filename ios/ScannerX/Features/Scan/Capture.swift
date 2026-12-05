import PhotosUI
import SwiftUI
import UniformTypeIdentifiers
import VisionKit

enum CaptureSource: String, Identifiable {
    case camera, photos, files
    var id: String { rawValue }

    /// 模拟器等没有相机的环境下，“扫描”退回为从相册选择。
    @MainActor static var scan: CaptureSource {
        VNDocumentCameraViewController.isSupported ? .camera : .photos
    }
}

enum Capture {
    case scans([UIImage])
    case photos([PhotosPickerItem])
    /// 已复制到临时目录的文件。
    case files([URL])
}

/// 系统文档相机：自动识别边缘、自动拍摄、透视矫正，全部由 VisionKit 提供。
struct DocumentCamera: UIViewControllerRepresentable {
    let onFinish: ([UIImage]) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let controller = VNDocumentCameraViewController()
        controller.delegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ controller: VNDocumentCameraViewController, context: Context) {}

    final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let onFinish: ([UIImage]) -> Void

        init(onFinish: @escaping ([UIImage]) -> Void) {
            self.onFinish = onFinish
        }

        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFinishWith scan: VNDocumentCameraScan) {
            onFinish((0..<scan.pageCount).map { scan.imageOfPage(at: $0) })
        }

        func documentCameraViewControllerDidCancel(_ controller: VNDocumentCameraViewController) {
            onFinish([])
        }

        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFailWithError error: Error) {
            onFinish([])
        }
    }
}

private struct CaptureModifier: ViewModifier {
    @Binding var source: CaptureSource?
    let allowsPDF: Bool
    let onCapture: @MainActor (Capture) -> Void

    @State private var photoItems: [PhotosPickerItem] = []

    private func isPresented(_ kind: CaptureSource) -> Binding<Bool> {
        Binding(
            get: { source == kind },
            set: { if !$0, source == kind { source = nil } }
        )
    }

    func body(content: Content) -> some View {
        content
            .fullScreenCover(isPresented: isPresented(.camera)) {
                DocumentCamera { images in
                    source = nil
                    if !images.isEmpty { onCapture(.scans(images)) }
                }
                .ignoresSafeArea()
            }
            .photosPicker(isPresented: isPresented(.photos), selection: $photoItems, maxSelectionCount: 60, selectionBehavior: .ordered, matching: .images)
            .onChange(of: photoItems) { _, items in
                guard !items.isEmpty else { return }
                photoItems = []
                onCapture(.photos(items))
            }
            .fileImporter(isPresented: isPresented(.files), allowedContentTypes: allowsPDF ? [.pdf, .image] : [.image], allowsMultipleSelection: true) { result in
                guard case .success(let urls) = result else { return }
                Task {
                    let copies = await FileImport.copies(of: urls)
                    if !copies.isEmpty { onCapture(.files(copies)) }
                }
            }
    }
}

enum FileImport {
    /// 文件选择器返回的是带安全作用域的 URL，立即复制到应用自己的临时目录。
    static func copy(_ url: URL) -> URL? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let directory = try? Workspace.makeDirectory() else { return nil }
        let copy = directory.appending(path: url.lastPathComponent)
        do {
            try FileManager.default.copyItem(at: url, to: copy)
            return copy
        } catch {
            return nil
        }
    }

    /// 在后台复制，避免大文件或需要从 iCloud 下载的文件卡住界面。
    static func copies(of urls: [URL]) async -> [URL] {
        await Task.detached(priority: .userInitiated) { urls.compactMap(copy) }.value
    }

    static func read(_ url: URL) async throws -> Data {
        try await Task.detached(priority: .userInitiated) { try Data(contentsOf: url) }.value
    }
}

extension View {
    func capture(_ source: Binding<CaptureSource?>, allowsPDF: Bool = true, onCapture: @escaping @MainActor (Capture) -> Void) -> some View {
        modifier(CaptureModifier(source: source, allowsPDF: allowsPDF, onCapture: onCapture))
    }
}

extension Library {
    /// 把一次采集的结果写入文档库。`existing` 为空时新建文档。返回应当打开的文档。
    func add(_ capture: Capture, to existing: ScanDocument?) async -> ScanDocument? {
        let photoFilter = PageFilter(rawValue: UserDefaults.standard.string(forKey: SettingsKey.photoFilter) ?? "") ?? .enhance
        var result: ScanDocument?

        func addImages(count: Int, title: String?, detectEdges: Bool, filter: PageFilter, load: @MainActor (Int) async throws -> Data?) async {
            let document = existing ?? makeDocument(title: title)
            let added = await addPages(to: document, count: count, detectEdges: detectEdges, filter: filter, load: load)
            if added == 0, existing == nil {
                delete(document)
            } else {
                result = document
            }
        }

        switch capture {
        case .scans(let images):
            await addImages(count: images.count, title: nil, detectEdges: false, filter: .original) { index in
                let image = images[index]
                return await Task.detached(priority: .userInitiated) { image.jpegData(compressionQuality: 0.92) }.value
            }
        case .photos(let items):
            await addImages(count: items.count, title: nil, detectEdges: true, filter: photoFilter) { index in
                try await items[index].loadTransferable(type: Data.self)
            }
        case .files(let urls):
            let pdfs = urls.filter { $0.pathExtension.lowercased() == "pdf" }
            let images = urls.filter { $0.pathExtension.lowercased() != "pdf" }
            if !images.isEmpty {
                let title = images.count == 1 ? images[0].deletingPathExtension().lastPathComponent : nil
                await addImages(count: images.count, title: title, detectEdges: true, filter: photoFilter) { index in
                    try await FileImport.read(images[index])
                }
            }
            for pdf in pdfs {
                if let existing {
                    await appendPDF(at: pdf, to: existing)
                    result = existing
                } else if let document = await importPDF(at: pdf) {
                    result = document
                }
            }
            for url in urls {
                try? FileManager.default.removeItem(at: url.deletingLastPathComponent())
            }
        }

        if let result, UserDefaults.standard.object(forKey: SettingsKey.autoOCR) as? Bool ?? true {
            Task { await recognize(result) }
        }
        return result
    }

    private func appendPDF(at url: URL, to document: ScanDocument) async {
        activity = Activity(title: String(localized: "Reading PDF"))
        do {
            let scratch = try Workspace.makeDirectory()
            defer { try? FileManager.default.removeItem(at: scratch) }
            let images = try await Task.detached { try PDFToolkit.rasterize(url, dpi: 200, quality: 0.9, into: scratch) }.value
            await addPages(to: document, count: images.count, detectEdges: false, filter: .original, activityTitle: String(localized: "Importing PDF")) { index in
                try await FileImport.read(images[index])
            }
        } catch {
            activity = nil
            lastError = error.localizedDescription
        }
    }
}
