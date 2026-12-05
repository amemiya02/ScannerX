import PDFKit
import PhotosUI
import SwiftData
import SwiftUI

struct ToolboxView: View {
    @Environment(AppRouter.self) private var router

    var body: some View {
        @Bindable var router = router
        NavigationStack(path: $router.toolboxPath) {
            ScrollView {
                VStack(alignment: .leading, spacing: 26) {
                    ForEach(PDFTool.Group.allCases) { group in
                        VStack(alignment: .leading, spacing: 12) {
                            Text(group.title)
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(.secondary)
                                .padding(.leading, 4)
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 156), spacing: 12)], spacing: 12) {
                                ForEach(group.tools) { tool in
                                    NavigationLink(value: tool) {
                                        ToolCard(tool: tool)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    Label("Files are processed on this device and never uploaded.", systemImage: "lock.shield")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 4)
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 32)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Toolbox")
            .navigationDestination(for: PDFTool.self) { ToolView(tool: $0) }
        }
    }
}

private struct ToolCard: View {
    let tool: PDFTool

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Image(systemName: tool.symbol)
                .font(.system(size: 19, weight: .medium))
                .foregroundStyle(tool.group.tint)
                .frame(width: 42, height: 42)
                .background(tool.group.tint.opacity(0.13), in: .rect(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 3) {
                Text(tool.title).font(.subheadline.weight(.semibold))
                Text(tool.subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 20))
        .contentShape(.rect(cornerRadius: 20))
        .accessibilityElement(children: .combine)
    }
}

// MARK: 工具页

struct ToolView: View {
    let tool: PDFTool
    @Environment(Library.self) private var library

    @State private var job: ToolJob
    @State private var showFiles = false
    @State private var showLibrary = false
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var confirmPassword = ""
    @State private var isRunning = false
    @State private var isLoadingInput = false
    @State private var outcome: ToolOutcome?
    @State private var errorMessage: String?

    init(tool: PDFTool) {
        self.tool = tool
        _job = State(initialValue: ToolJob(tool: tool))
    }

    private var canRun: Bool {
        switch tool {
        case .merge: job.inputs.count >= 2
        case .split: !job.inputs.isEmpty && (job.splitEachPage || !job.rangeText.trimmingCharacters(in: .whitespaces).isEmpty)
        case .organize: !job.edits.isEmpty
        case .encrypt: !job.inputs.isEmpty && !job.password.isEmpty && job.password == confirmPassword
        case .watermark: !job.inputs.isEmpty && !job.watermark.text.trimmingCharacters(in: .whitespaces).isEmpty
        case .fromImages: !job.images.isEmpty
        case .compress, .decrypt, .toImages, .extractText: !job.inputs.isEmpty
        }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                inputSection
                optionsSection
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .animation(.smooth, value: job.inputs)
            .animation(.smooth, value: job.images)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Color(.systemGroupedBackground))
        .navigationTitle(tool.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarVisibility(.hidden, for: .tabBar)
        .safeAreaInset(edge: .bottom) {
            Button {
                run()
            } label: {
                Group {
                    if isRunning {
                        ProgressView().tint(.white)
                    } else {
                        Text(tool.actionTitle).font(.headline)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
            }
            .buttonStyle(.glassProminent)
            .controlSize(.large)
            .disabled(!canRun || isRunning)
            .padding(.horizontal, 20)
            .padding(.bottom, 8)
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.pdf], allowsMultipleSelection: tool.acceptsMultiplePDFs) { result in
            guard case .success(let urls) = result else { return }
            Task {
                isLoadingInput = true
                add(await FileImport.copies(of: urls))
                isLoadingInput = false
            }
        }
        .sheet(isPresented: $showLibrary) {
            LibraryPicker { document in
                Task {
                    isLoadingInput = true
                    defer { isLoadingInput = false }
                    do {
                        add([try await library.exportPDF(document, options: ExportDefaults.options)])
                    } catch {
                        errorMessage = error.localizedDescription
                    }
                }
            }
        }
        .onChange(of: photoItems) { _, items in
            guard !items.isEmpty else { return }
            photoItems = []
            Task { await addImages(items) }
        }
        .navigationDestination(item: $outcome) { ToolResultView(outcome: $0) }
        .alert("Couldn't finish", isPresented: Binding(get: { errorMessage != nil }, set: { if !$0 { errorMessage = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(errorMessage ?? "")
        }
    }

    // MARK: 输入

    @ViewBuilder
    private var inputSection: some View {
        let isLoadingInput = isLoadingInput
        if tool.usesImages {
            Card {
                if job.images.isEmpty {
                    PhotosPicker(selection: $photoItems, maxSelectionCount: 100, selectionBehavior: .ordered, matching: .images) {
                        DropZone(symbol: "photo.badge.plus", title: String(localized: "Choose images"), isLoading: isLoadingInput)
                    }
                    .buttonStyle(.plain)
                } else {
                    ScrollView(.horizontal) {
                        LazyHStack(spacing: 10) {
                            ForEach(job.images, id: \.self) { url in
                                PageImage(url: url, cacheKey: url.path, maxPixel: 240, contentMode: .fill)
                                    .frame(width: 66, height: 88)
                                    .paper(cornerRadius: 8)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                    .scrollIndicators(.hidden)
                    .frame(height: 96)
                    Divider()
                    HStack {
                        Text("\(job.images.count) images").font(.subheadline).foregroundStyle(.secondary)
                        Spacer()
                        Button("Clear", role: .destructive) { job.images = [] }.font(.subheadline)
                        PhotosPicker("Add", selection: $photoItems, maxSelectionCount: 100, selectionBehavior: .ordered, matching: .images)
                            .font(.subheadline.weight(.medium))
                            .padding(.leading, 12)
                    }
                }
            }
        } else {
            Card {
                if job.inputs.isEmpty {
                    sourceMenu {
                        DropZone(symbol: "doc.badge.plus", title: tool.acceptsMultiplePDFs ? String(localized: "Choose PDFs") : String(localized: "Choose a PDF"), isLoading: isLoadingInput)
                    }
                } else {
                    VStack(spacing: 0) {
                        ForEach(job.inputs) { input in
                            InputRow(input: input, showsHandle: tool.acceptsMultiplePDFs && job.inputs.count > 1) {
                                job.inputs.removeAll { $0.id == input.id }
                                job.edits = []
                            }
                            if input.id != job.inputs.last?.id { Divider().padding(.leading, 50) }
                        }
                        .reorderable()
                    }
                    .reorderContainer(for: ToolInput.self, isEnabled: tool.acceptsMultiplePDFs) { difference in
                        let target: UUID? = if case .before(let id) = difference.destination.position { id } else { nil }
                        withAnimation(.smooth) { job.inputs.reorder(moving: difference.sources, before: target) }
                    }
                    if tool.acceptsMultiplePDFs {
                        Divider()
                        sourceMenu {
                            Label("Add files", systemImage: "plus")
                                .font(.subheadline.weight(.medium))
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 4)
                        }
                    }
                }
            }
            if tool.acceptsMultiplePDFs, job.inputs.count > 1 {
                Text("Touch and hold, then drag to change the merge order.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.leading, 6)
                    .padding(.top, -8)
            }
        }
    }

    private func sourceMenu(@ViewBuilder label: () -> some View) -> some View {
        Menu {
            Button("Choose from Files", systemImage: "folder") { showFiles = true }
            Button("Choose from library", systemImage: "doc.viewfinder") { showLibrary = true }
        } label: {
            label()
        }
        .buttonStyle(.plain)
    }

    private func add(_ urls: [URL]) {
        let inputs = urls.compactMap(ToolInput.init)
        guard !inputs.isEmpty else {
            if !urls.isEmpty { errorMessage = String(localized: "Couldn't read the selected file. It may not be a valid PDF.") }
            return
        }
        if tool.acceptsMultiplePDFs {
            job.inputs.append(contentsOf: inputs)
        } else {
            job.inputs = [inputs[0]]
            job.edits = tool == .organize ? (0..<inputs[0].pageCount).map { PageEdit(sourceIndex: $0) } : []
        }
    }

    private func addImages(_ items: [PhotosPickerItem]) async {
        isLoadingInput = true
        defer { isLoadingInput = false }
        guard let directory = try? Workspace.makeDirectory() else { return }
        for (index, item) in items.enumerated() {
            guard let data = try? await item.loadTransferable(type: Data.self) else { continue }
            let url = directory.appending(path: "\(index).jpg")
            // 统一转成方向已摆正的 JPEG，生成 PDF 时可直接嵌入。
            let written = await Task.detached {
                guard let image = ImageProcessor.load(data: data) else { return false }
                return (try? ImageProcessor.writeJPEG(ImageProcessor.limited(image, maxDimension: 4096), to: url, quality: 0.9)) != nil
            }.value
            if written { job.images.append(url) }
        }
    }

    // MARK: 选项

    @ViewBuilder
    private var optionsSection: some View {
        switch tool {
        case .merge, .extractText:
            EmptyView()
        case .split:
            Card {
                Picker("Mode", selection: $job.splitEachPage) {
                    Text("Extract pages").tag(false)
                    Text("Split every page").tag(true)
                }
                .pickerStyle(.segmented)
                if !job.splitEachPage {
                    TextField("Pages, e.g. 1-3, 5, 8-", text: $job.rangeText)
                        .keyboardType(.numbersAndPunctuation)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(.top, 4)
                    if let count = job.inputs.first?.pageCount, count > 0 {
                        Text("\(count) pages. Separate ranges with commas; “8-” means page 8 to the end.")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        case .organize:
            if let input = job.inputs.first, !input.isLocked {
                PageOrganizer(url: input.url, edits: $job.edits)
            }
        case .compress:
            Card {
                ForEach(CompressionLevel.allCases) { level in
                    Button {
                        job.level = level
                    } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(level.title).font(.subheadline.weight(.medium))
                                Text(level.detail).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: job.level == level ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(job.level == level ? AnyShapeStyle(.tint) : AnyShapeStyle(.tertiary))
                        }
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    if level != CompressionLevel.allCases.last { Divider() }
                }
            }
            .sensoryFeedback(.selection, trigger: job.level)
        case .encrypt:
            Card {
                SecureField("Password", text: $job.password).textContentType(.newPassword)
                Divider()
                SecureField("Confirm password", text: $confirmPassword).textContentType(.newPassword)
            }
            if !confirmPassword.isEmpty, job.password != confirmPassword {
                footnote("Passwords don't match.", color: .red)
            } else {
                footnote("Passwords can't be recovered. If you forget it, the file can't be opened.")
            }
        case .decrypt:
            Card {
                SecureField("Password for this PDF", text: $job.password).textContentType(.password)
            }
        case .watermark:
            Card {
                TextField("Watermark text, e.g. Internal use only", text: $job.watermark.text)
                Divider()
                Toggle("Tile across the page", isOn: $job.watermark.tiled)
                Divider()
                HStack {
                    Text("Opacity")
                    Slider(value: $job.watermark.opacity, in: 0.05...0.5)
                    Text(job.watermark.opacity.formatted(.percent.precision(.fractionLength(0))))
                        .font(.subheadline.monospacedDigit())
                        .foregroundStyle(.secondary)
                        .frame(width: 44, alignment: .trailing)
                }
            }
        case .toImages:
            Card {
                Picker("Resolution", selection: $job.quality) {
                    Text("300 DPI").tag(ExportQuality.high)
                    Text("200 DPI").tag(ExportQuality.medium)
                    Text("120 DPI").tag(ExportQuality.low)
                }
            }
        case .fromImages:
            Card {
                Picker("Page size", selection: $job.pageSize) {
                    ForEach(PageSize.allCases) { Text($0.title).tag($0) }
                }
                Divider()
                Picker("Quality", selection: $job.quality) {
                    ForEach(ExportQuality.allCases) { Text($0.title).tag($0) }
                }
            }
        }
    }

    private func footnote(_ text: LocalizedStringKey, color: Color = .secondary) -> some View {
        Text(text)
            .font(.footnote)
            .foregroundStyle(color)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 6)
            .padding(.top, -8)
    }

    private func run() {
        isRunning = true
        let job = job
        Task {
            defer { isRunning = false }
            do {
                outcome = try await Task.detached(priority: .userInitiated) { try await job.run() }.value
            } catch {
                errorMessage = error.localizedDescription
            }
        }
    }
}

// MARK: 组件

struct Card<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            content
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 20))
    }
}

private struct DropZone: View {
    let symbol: String
    let title: String
    let isLoading: Bool

    var body: some View {
        VStack(spacing: 10) {
            if isLoading {
                ProgressView().controlSize(.large).frame(height: 34)
            } else {
                Image(systemName: symbol)
                    .font(.system(size: 30, weight: .light))
                    .foregroundStyle(.tint)
                    .frame(height: 34)
            }
            Text(title).font(.subheadline.weight(.medium))
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 30)
        .background {
            RoundedRectangle(cornerRadius: 14)
                .strokeBorder(Color.accentColor.opacity(0.35), style: StrokeStyle(lineWidth: 1.5, dash: [6, 5]))
        }
        .contentShape(.rect)
    }
}

private struct InputRow: View {
    let input: ToolInput
    let showsHandle: Bool
    let onRemove: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: input.isLocked ? "lock.doc" : "doc.text")
                .font(.title3)
                .foregroundStyle(.tint)
                .frame(width: 38, height: 38)
                .background(Color.accentColor.opacity(0.12), in: .rect(cornerRadius: 10))
            VStack(alignment: .leading, spacing: 2) {
                Text(input.name).font(.subheadline.weight(.medium)).lineLimit(1)
                Text(input.isLocked ? String(localized: "Encrypted · \(input.size.formatted(.byteCount(style: .file)))") : String(localized: "\(input.pageCount) pages · \(input.size.formatted(.byteCount(style: .file)))"))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if showsHandle {
                Image(systemName: "line.3.horizontal").foregroundStyle(.tertiary)
            }
            Button("Remove", systemImage: "xmark.circle.fill", action: onRemove)
                .labelStyle(.iconOnly)
                .font(.title3)
                .symbolRenderingMode(.hierarchical)
                .foregroundStyle(.secondary)
                .buttonStyle(.plain)
        }
        .padding(.vertical, 8)
        .contentShape(.rect)
    }
}

/// PDF 页面整理：拖动排序，逐页旋转或删除。
private struct PageOrganizer: View {
    let url: URL
    @Binding var edits: [PageEdit]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 100, maximum: 150), spacing: 12)], spacing: 14) {
                ForEach(edits) { edit in
                    VStack(spacing: 6) {
                        Color.clear
                            .aspectRatio(3 / 4, contentMode: .fit)
                            .overlay {
                                PDFPageThumbnail(url: url, index: edit.sourceIndex)
                                    .paper(cornerRadius: 6)
                                    .rotationEffect(.degrees(Double(edit.rotation)))
                                    .scaleEffect(edit.rotation % 180 == 0 ? 1 : 0.74)
                                    .animation(.snappy, value: edit.rotation)
                            }
                        HStack(spacing: 0) {
                            Button("Rotate", systemImage: "rotate.right") {
                                if let index = edits.firstIndex(where: { $0.id == edit.id }) {
                                    edits[index].rotation += 90
                                }
                            }
                            Spacer(minLength: 0)
                            Text("\(edit.sourceIndex + 1)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                            Spacer(minLength: 0)
                            Button("Delete", systemImage: "trash", role: .destructive) {
                                withAnimation(.smooth) { edits.removeAll { $0.id == edit.id } }
                            }
                            .disabled(edits.count <= 1)
                        }
                        .labelStyle(.iconOnly)
                        .font(.footnote)
                        .buttonStyle(.borderless)
                    }
                }
                .reorderable()
            }
            .reorderContainer(for: PageEdit.self) { difference in
                let target: UUID? = if case .before(let id) = difference.destination.position { id } else { nil }
                withAnimation(.smooth) { edits.reorder(moving: difference.sources, before: target) }
            }
            Text("Touch and hold a page, then drag to reorder.")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .padding(.leading, 6)
        }
    }
}

private struct PDFPageThumbnail: View {
    let url: URL
    let index: Int
    @State private var image: UIImage?

    nonisolated(unsafe) private static let cache = NSCache<NSString, UIImage>()

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image).resizable().aspectRatio(contentMode: .fit)
            } else {
                Rectangle().fill(Color(.secondarySystemGroupedBackground)).aspectRatio(3 / 4, contentMode: .fit)
            }
        }
        .task(id: index) {
            let key = "\(url.path)#\(index)" as NSString
            if let hit = Self.cache.object(forKey: key) {
                image = hit
                return
            }
            let url = url, index = index
            let rendered = await Task.detached(priority: .utility) {
                PDFToolkit.thumbnail(of: url, pageIndex: index, maxPixel: 360)
            }.value
            if let rendered {
                Self.cache.setObject(rendered, forKey: key)
                image = rendered
            }
        }
    }
}

private struct LibraryPicker: View {
    let onSelect: (ScanDocument) -> Void
    @Environment(\.dismiss) private var dismiss
    @Query(sort: \ScanDocument.updatedAt, order: .reverse) private var documents: [ScanDocument]

    var body: some View {
        NavigationStack {
            List(documents.filter { !$0.pages.isEmpty }) { document in
                Button {
                    dismiss()
                    onSelect(document)
                } label: {
                    HStack(spacing: 14) {
                        Color(.secondarySystemGroupedBackground)
                            .frame(width: 42, height: 56)
                            .overlay {
                                if let cover = document.orderedPages.first {
                                    PageImage(page: cover, maxPixel: 200, contentMode: .fill)
                                }
                            }
                            .paper(cornerRadius: 6)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(document.title).font(.subheadline.weight(.medium)).lineLimit(1)
                            Text("\(document.pages.count) pages").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
                .tint(.primary)
            }
            .overlay {
                if documents.isEmpty {
                    ContentUnavailableView("Your library is empty", systemImage: "doc.viewfinder", description: Text("Scan or import a document first."))
                }
            }
            .navigationTitle("Choose a document")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", systemImage: "xmark") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

// MARK: 结果页

struct ToolResultView: View {
    let outcome: ToolOutcome
    @Environment(Library.self) private var library
    @Environment(AppRouter.self) private var router
    @State private var copied = false

    private var isSinglePDF: Bool { outcome.urls.count == 1 && outcome.urls[0].pathExtension == "pdf" }
    private var totalSize: Int64 { outcome.urls.reduce(0) { $0 + Workspace.fileSize($1) } }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                VStack(spacing: 8) {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 46))
                        .foregroundStyle(.green)
                        .symbolEffect(.bounce, value: outcome.id)
                    Text("Done").font(.title3.weight(.semibold))
                    if let note = outcome.note {
                        Text(note).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
                    }
                }
                .padding(.top, 12)

                if let text = outcome.text {
                    Card {
                        Text(text.isEmpty ? String(localized: "No text") : text)
                            .font(.callout)
                            .textSelection(.enabled)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                } else if isSinglePDF {
                    PDFPreview(url: outcome.urls[0])
                        .frame(height: 420)
                        .clipShape(.rect(cornerRadius: 20))
                } else if outcome.urls.first?.pathExtension == "jpg" {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 96), spacing: 12)], spacing: 12) {
                        ForEach(outcome.urls, id: \.self) { url in
                            PageImage(url: url, cacheKey: url.path, maxPixel: 300)
                                .paper(cornerRadius: 6)
                        }
                    }
                }

                Card {
                    ForEach(outcome.urls.prefix(6), id: \.self) { url in
                        HStack {
                            Image(systemName: "doc").foregroundStyle(.secondary)
                            Text(url.lastPathComponent).font(.subheadline).lineLimit(1).truncationMode(.middle)
                            Spacer()
                            Text(Workspace.fileSize(url).formatted(.byteCount(style: .file)))
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }
                    if outcome.urls.count > 6 {
                        Text("and \(outcome.urls.count - 6) more, \(totalSize.formatted(.byteCount(style: .file))) in total")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 24)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(outcome.tool.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarVisibility(.hidden, for: .tabBar)
        .safeAreaInset(edge: .bottom) {
            HStack(spacing: 12) {
                if let text = outcome.text {
                    Button {
                        UIPasteboard.general.string = text
                        copied = true
                    } label: {
                        Label(copied ? "Copied" : "Copy", systemImage: copied ? "checkmark" : "doc.on.doc")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.glass)
                    .disabled(text.isEmpty)
                    .sensoryFeedback(.success, trigger: copied)
                } else if isSinglePDF {
                    Button {
                        Task {
                            if let document = await library.importPDF(at: outcome.urls[0]) {
                                router.toolboxPath = []
                                router.open(document)
                                await library.recognize(document)
                            }
                        }
                    } label: {
                        Label("Save to library", systemImage: "tray.and.arrow.down")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.glass)
                }
                ShareLink(items: outcome.urls) {
                    Label("Share", systemImage: "square.and.arrow.up")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.glassProminent)
            }
            .controlSize(.large)
            .padding(.horizontal, 20)
            .padding(.bottom, 8)
        }
    }
}

private struct PDFPreview: UIViewRepresentable {
    let url: URL

    func makeUIView(context: Context) -> PDFView {
        let view = PDFView()
        view.autoScales = true
        view.displayMode = .singlePageContinuous
        view.displaysPageBreaks = true
        view.backgroundColor = .secondarySystemGroupedBackground
        view.document = PDFDocument(url: url)
        return view
    }

    func updateUIView(_ view: PDFView, context: Context) {}
}
