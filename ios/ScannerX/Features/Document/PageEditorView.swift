import SwiftUI

/// 单页查看与编辑：左右滑动翻页，捏合缩放，底部工具栏提供裁剪、滤镜、旋转、文字与删除。
struct PageEditorView: View {
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    private let document: ScanDocument?
    @State private var currentID: UUID?
    @State private var showFilters = false
    @State private var isBusy = false
    @State private var cropping: ScanPage?
    @State private var textPage: ScanPage?
    @State private var confirmDelete = false

    init(initialPage: ScanPage) {
        document = initialPage.document
        _currentID = State(initialValue: initialPage.id)
    }

    var body: some View {
        let pages = document?.orderedPages ?? []
        let current = pages.first { $0.id == currentID }
        ScrollView(.horizontal) {
            LazyHStack(spacing: 0) {
                ForEach(pages) { page in
                    ZoomablePage(page: page)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .containerRelativeFrame([.horizontal, .vertical])
                        .id(page.id)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition(id: $currentID)
        .scrollIndicators(.hidden)
        .background(Color(.systemGroupedBackground))
        .navigationTitle(current.map { "\($0.order + 1) / \(pages.count)" } ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarVisibility(.hidden, for: .tabBar)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if showFilters, let current {
                FilterStrip(page: current, isBusy: isBusy) { filter in
                    perform { await library.update(current, filter: filter) }
                }
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .toolbar {
            ToolbarItemGroup(placement: .bottomBar) {
                Button("Crop", systemImage: "crop") { cropping = current }
                Spacer()
                Button("Filters", systemImage: showFilters ? "camera.filters" : "camera.filters") {
                    withAnimation(.snappy) { showFilters.toggle() }
                }
                .symbolVariant(showFilters ? .fill : .none)
                Spacer()
                Button("Rotate", systemImage: "rotate.right") {
                    guard let current else { return }
                    perform { await library.update(current, rotateBy: 1) }
                }
                Spacer()
                Button("Text", systemImage: "text.viewfinder") { textPage = current }
                Spacer()
                Button("Delete", systemImage: "trash", role: .destructive) { confirmDelete = true }
            }
        }
        .disabled(isBusy && !showFilters)
        .fullScreenCover(item: $cropping) { page in
            CropView(page: page)
        }
        .sheet(item: $textPage) { page in
            if let document {
                DocumentTextView(document: document, page: page)
            }
        }
        .confirmationDialog("Delete this page?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete page", role: .destructive) {
                guard let current, let index = pages.firstIndex(where: { $0.id == current.id }) else { return }
                let neighbor = pages.indices.contains(index + 1) ? pages[index + 1] : (index > 0 ? pages[index - 1] : nil)
                library.delete(current)
                if let neighbor {
                    currentID = neighbor.id
                } else {
                    dismiss()
                }
            }
        }
        .sensoryFeedback(.selection, trigger: currentID)
    }

    private func perform(_ work: @escaping @MainActor () async -> Void) {
        guard !isBusy else { return }
        isBusy = true
        Task {
            await work()
            isBusy = false
        }
    }
}

private struct ZoomablePage: View {
    let page: ScanPage
    @State private var image: UIImage?

    var body: some View {
        ZStack {
            if let image {
                ZoomableImageView(image: image)
                    .transition(.opacity)
            } else {
                ProgressView()
            }
        }
        .task(id: page.cacheKey) {
            // 先用列表里已缓存的小图顶上，再换成高清图。
            if image == nil {
                image = ImageLoader.cached(key: page.cacheKey, maxPixel: 520)
            }
            if let full = await ImageLoader.load(url: page.renderedURL, key: page.cacheKey, maxPixel: 3200) {
                image = full
            }
        }
    }
}

/// 滤镜选择条：每个选项都是当前页面的实时预览。
private struct FilterStrip: View {
    let page: ScanPage
    let isBusy: Bool
    let onSelect: (PageFilter) -> Void

    @State private var previews: [PageFilter: UIImage] = [:]

    var body: some View {
        HStack(spacing: 12) {
            ForEach(PageFilter.allCases) { filter in
                let selected = page.filter == filter
                Button {
                    onSelect(filter)
                } label: {
                    VStack(spacing: 6) {
                        Group {
                            if let preview = previews[filter] {
                                Image(uiImage: preview).resizable().aspectRatio(contentMode: .fill)
                            } else {
                                Color(.tertiarySystemFill)
                            }
                        }
                        .frame(width: 60, height: 76)
                        .clipShape(.rect(cornerRadius: 10))
                        .overlay {
                            RoundedRectangle(cornerRadius: 10)
                                .strokeBorder(selected ? Color.accentColor : Color.primary.opacity(0.1), lineWidth: selected ? 2.5 : 0.5)
                        }
                        Text(filter.title)
                            .font(.caption.weight(selected ? .semibold : .regular))
                            .foregroundStyle(selected ? Color.accentColor : .secondary)
                    }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
        .frame(maxWidth: .infinity)
        .glassEffect(.regular, in: .rect(cornerRadius: 26))
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
        .opacity(isBusy ? 0.6 : 1)
        .allowsHitTesting(!isBusy)
        .sensoryFeedback(.selection, trigger: page.filterRaw)
        .task(id: "\(page.id)-\(page.quarterTurns)-\(page.quadData?.hashValue ?? 0)") {
            let (url, quad, turns) = (page.sourceURL, page.quad, page.quarterTurns)
            previews = await Task.detached(priority: .userInitiated) {
                guard let source = ImageProcessor.load(url: url) else { return [:] }
                let small = ImageProcessor.limited(source, maxDimension: 360)
                var result: [PageFilter: UIImage] = [:]
                for filter in PageFilter.allCases {
                    result[filter] = ImageProcessor.uiImage(ImageProcessor.render(small, quad: quad, quarterTurns: turns, filter: filter))
                }
                return result
            }.value
        }
    }
}
