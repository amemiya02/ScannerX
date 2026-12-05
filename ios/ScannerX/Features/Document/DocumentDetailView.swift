import SwiftData
import SwiftUI

struct DocumentDetailView: View {
    @Bindable var document: ScanDocument
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    @State private var captureSource: CaptureSource?
    @State private var showExport = false
    @State private var showText = false
    @State private var confirmDelete = false

    var body: some View {
        let pages = document.orderedPages
        ScrollView {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150, maximum: 220), spacing: 16)], spacing: 18) {
                ForEach(pages) { page in
                    NavigationLink(value: Route.page(page)) {
                        PageCell(page: page, number: page.order + 1, isRecognizing: library.recognizing.contains(page.id))
                    }
                    .buttonStyle(.plain)
                    .contextMenu {
                        Button("Rotate right", systemImage: "rotate.right") {
                            Task { await library.update(page, rotateBy: 1) }
                        }
                        Button("Delete page", systemImage: "trash", role: .destructive) {
                            withAnimation(.smooth) { library.delete(page) }
                        }
                    }
                }
                .reorderable()
            }
            .reorderContainer(for: ScanPage.self) { difference in
                let target: UUID? = if case .before(let id) = difference.destination.position { id } else { nil }
                withAnimation(.smooth) {
                    library.move(difference.sources, before: target, in: document)
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
        }
        .background(Color(.systemGroupedBackground))
        .overlay {
            if pages.isEmpty {
                ContentUnavailableView {
                    Label("No pages", systemImage: "doc")
                } description: {
                    Text("Scan or import images to add pages.")
                } actions: {
                    Button("Scan") { captureSource = .scan }
                        .buttonStyle(.glassProminent)
                }
            }
        }
        .navigationTitle($document.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarVisibility(.hidden, for: .tabBar)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu("More", systemImage: "ellipsis") {
                    Button("Recognize text again", systemImage: "text.viewfinder") {
                        Task { await library.recognize(document, force: true) }
                    }
                    .disabled(pages.isEmpty)
                    Divider()
                    Button("Delete document", systemImage: "trash", role: .destructive) { confirmDelete = true }
                }
            }
            ToolbarItem(placement: .bottomBar) {
                Menu("Add pages", systemImage: "plus") {
                    Button("Scan", systemImage: "viewfinder") { captureSource = .scan }
                    Button("Choose from Photos", systemImage: "photo.on.rectangle") { captureSource = .photos }
                    Button("Import from Files", systemImage: "folder") { captureSource = .files }
                }
            }
            ToolbarSpacer(.flexible, placement: .bottomBar)
            ToolbarItem(placement: .bottomBar) {
                Button("Text", systemImage: "text.viewfinder") { showText = true }
                    .disabled(pages.isEmpty)
            }
            ToolbarSpacer(.fixed, placement: .bottomBar)
            ToolbarItem(placement: .bottomBar) {
                Button("Export", systemImage: "square.and.arrow.up") { showExport = true }
                    .buttonStyle(.glassProminent)
                    .disabled(pages.isEmpty)
            }
        }
        .capture($captureSource) { capture in
            Task { _ = await library.add(capture, to: document) }
        }
        .sheet(isPresented: $showExport) { ExportSheet(document: document) }
        .sheet(isPresented: $showText) { DocumentTextView(document: document) }
        .confirmationDialog("Delete this document?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete document", role: .destructive) {
                dismiss()
                library.delete(document)
            }
        } message: {
            Text("The document and all its pages will be permanently deleted from this device.")
        }
    }
}

private struct PageCell: View {
    let page: ScanPage
    let number: Int
    let isRecognizing: Bool

    var body: some View {
        VStack(spacing: 8) {
            Color.clear
                .aspectRatio(3 / 4, contentMode: .fit)
                .overlay {
                    PageImage(page: page, maxPixel: 520)
                        .paper(cornerRadius: 8)
                }
            HStack(spacing: 6) {
                Text("\(number)")
                    .font(.caption.weight(.medium).monospacedDigit())
                    .foregroundStyle(.secondary)
                if isRecognizing {
                    ProgressView().controlSize(.mini)
                }
            }
            .frame(height: 16)
        }
        .contentShape(.rect)
        .accessibilityLabel("Page \(number)")
    }
}

// MARK: 导出

struct ExportSheet: View {
    enum Format: String, CaseIterable, Identifiable {
        case pdf, images, text
        var id: String { rawValue }
        var title: String {
            switch self {
            case .pdf: "PDF"
            case .images: String(localized: "Images")
            case .text: String(localized: "Plain text")
            }
        }
    }

    let document: ScanDocument
    @Environment(Library.self) private var library
    @AppStorage(SettingsKey.exportQuality) private var quality: ExportQuality = .high
    @AppStorage(SettingsKey.exportPageSize) private var pageSize: PageSize = .fit
    @AppStorage(SettingsKey.exportSearchable) private var searchable = true

    @State private var format: Format = .pdf
    @State private var isWorking = false
    @State private var share: SharePayload?
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Format", selection: $format) {
                        ForEach(Format.allCases) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                switch format {
                case .pdf:
                    Section {
                        Picker("Page size", selection: $pageSize) {
                            ForEach(PageSize.allCases) { Text($0.title).tag($0) }
                        }
                        Picker("Quality", selection: $quality) {
                            ForEach(ExportQuality.allCases) { Text($0.title).tag($0) }
                        }
                        Toggle("Searchable PDF", isOn: $searchable)
                    } footer: {
                        Text("Adds an invisible layer of recognized text, so the PDF can be searched, selected, and copied.")
                    }
                case .images:
                    Section {} footer: { Text("Each page is exported as a JPEG image.") }
                case .text:
                    Section {} footer: { Text("Exports the recognized text of every page as plain text.") }
                }
            }
            .navigationTitle("Export")
            .navigationBarTitleDisplayMode(.inline)
            .safeAreaInset(edge: .bottom) {
                Button {
                    Task { await export() }
                } label: {
                    Group {
                        if isWorking {
                            ProgressView().tint(.white)
                        } else {
                            Text("Export and share").font(.headline)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                }
                .buttonStyle(.glassProminent)
                .controlSize(.large)
                .disabled(isWorking)
                .padding(.horizontal, 20)
                .padding(.bottom, 8)
            }
        }
        .presentationDetents([.medium, .large])
        .sheet(item: $share) { ShareSheet(items: $0.urls) }
        .alert("Export failed", isPresented: Binding(get: { errorMessage != nil }, set: { if !$0 { errorMessage = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(errorMessage ?? "")
        }
    }

    private func export() async {
        isWorking = true
        defer { isWorking = false }
        do {
            let urls: [URL] = switch format {
            case .pdf: [try await library.exportPDF(document, options: PDFExportOptions(pageSize: pageSize, quality: quality, searchable: searchable))]
            case .images: try await library.exportImages(document)
            case .text: [try await library.exportText(document)]
            }
            share = SharePayload(urls: urls)
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

// MARK: 识别文字

struct DocumentTextView: View {
    let document: ScanDocument
    /// 只显示某一页；为空时显示整个文档。
    var page: ScanPage?
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var copied = false

    private var pages: [ScanPage] { page.map { [$0] } ?? document.orderedPages }
    private var text: String { pages.compactMap(\.text).filter { !$0.isEmpty }.joined(separator: "\n\n") }

    var body: some View {
        let pages = pages
        let pending = pages.contains { $0.text == nil }
        NavigationStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 16) {
                    ForEach(pages) { page in
                        VStack(alignment: .leading, spacing: 8) {
                            if pages.count > 1 {
                                Text("Page \(page.order + 1)")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.secondary)
                            }
                            if let text = page.text {
                                Text(text.isEmpty ? String(localized: "No text found on this page") : text)
                                    .font(.body)
                                    .foregroundStyle(text.isEmpty ? .secondary : .primary)
                                    .textSelection(.enabled)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            } else {
                                HStack(spacing: 8) {
                                    ProgressView()
                                    Text("Recognizing…").foregroundStyle(.secondary)
                                }
                            }
                        }
                        .padding(16)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 16))
                    }
                }
                .padding(16)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Recognized text")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close", systemImage: "xmark") { dismiss() }
                }
                ToolbarItemGroup(placement: .primaryAction) {
                    ShareLink(item: text).disabled(text.isEmpty)
                    Button(copied ? "Copied" : "Copy", systemImage: copied ? "checkmark" : "doc.on.doc") {
                        UIPasteboard.general.string = text
                        copied = true
                    }
                    .disabled(text.isEmpty)
                    .sensoryFeedback(.success, trigger: copied)
                }
            }
            .task(id: pending) {
                if pending { await library.recognize(pages) }
            }
        }
    }
}
