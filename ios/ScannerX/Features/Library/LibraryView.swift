import SwiftData
import SwiftUI

enum LibrarySort: String, CaseIterable, Identifiable {
    case updated, created, title

    var id: String { rawValue }

    var title: String {
        switch self {
        case .updated: String(localized: "Last modified")
        case .created: String(localized: "Date created")
        case .title: String(localized: "Name")
        }
    }
}

struct LibraryView: View {
    @Environment(Library.self) private var library
    @Environment(AppRouter.self) private var router
    @Query(sort: \ScanDocument.updatedAt, order: .reverse) private var documents: [ScanDocument]
    @AppStorage(SettingsKey.librarySort) private var sort: LibrarySort = .updated

    @State private var query = ""
    @State private var captureSource: CaptureSource?
    @State private var showSettings = false
    @State private var renaming: ScanDocument?
    @State private var renameText = ""
    @State private var pendingDelete: ScanDocument?
    @State private var share: SharePayload?

    private var visibleDocuments: [ScanDocument] {
        let trimmed = query.trimmingCharacters(in: .whitespaces)
        let filtered = trimmed.isEmpty ? documents : documents.filter { $0.matches(trimmed) }
        switch sort {
        case .updated: return filtered
        case .created: return filtered.sorted { $0.createdAt > $1.createdAt }
        case .title: return filtered.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        }
    }

    var body: some View {
        @Bindable var router = router
        NavigationStack(path: $router.libraryPath) {
            content
                .navigationTitle("Documents")
                .navigationBarTitleDisplayMode(.large)
                .toolbar { toolbar }
                .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search titles and text")
                .navigationDestination(for: Route.self) { route in
                    switch route {
                    case .document(let document): DocumentDetailView(document: document)
                    case .page(let page): PageEditorView(initialPage: page)
                    }
                }
        }
        .capture($captureSource) { capture in
            Task {
                if let document = await library.add(capture, to: nil) {
                    router.open(document)
                }
            }
        }
        .sheet(isPresented: $showSettings) { SettingsView() }
        .onChange(of: router.showsSettings, initial: true) { _, show in
            if show {
                showSettings = true
                router.showsSettings = false
            }
        }
        .sheet(item: $share) { ShareSheet(items: $0.urls) }
        .alert("Rename", isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
            TextField("Document name", text: $renameText)
            Button("Cancel", role: .cancel) {}
            Button("OK") {
                let title = renameText.trimmingCharacters(in: .whitespaces)
                if let renaming, !title.isEmpty {
                    renaming.title = title
                    renaming.updatedAt = .now
                }
            }
        }
        .confirmationDialog(
            "Delete “\(pendingDelete?.title ?? "")”?",
            isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }),
            titleVisibility: .visible
        ) {
            Button("Delete document", role: .destructive) {
                if let pendingDelete {
                    withAnimation(.smooth) { library.delete(pendingDelete) }
                }
            }
        } message: {
            Text("The document and all its pages will be permanently deleted from this device.")
        }
    }

    @ViewBuilder
    private var content: some View {
        if documents.isEmpty {
            emptyState
        } else {
            let visible = visibleDocuments
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 156, maximum: 240), spacing: 16)], spacing: 22) {
                    ForEach(visible) { document in
                        NavigationLink(value: Route.document(document)) {
                            DocumentCard(document: document)
                        }
                        .buttonStyle(.plain)
                        .contextMenu { menu(for: document) }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 96)
                .animation(.smooth, value: visible.map(\.id))
            }
            .background(Color(.systemGroupedBackground))
            .overlay {
                if visible.isEmpty {
                    ContentUnavailableView.search(text: query)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                Button("Scan document", systemImage: "viewfinder") { captureSource = .scan }
                    .labelStyle(.iconOnly)
                    .font(.system(size: 24, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .buttonStyle(.glassProminent)
                    .buttonBorderShape(.circle)
                    .controlSize(.large)
                    .shadow(color: Color.brand.opacity(0.35), radius: 14, y: 6)
                    .padding(.trailing, 20)
                    .padding(.bottom, 14)
                    .accessibilityIdentifier("scanFab")
            }
        }
    }

    private var scanButton: some View {
        Button {
            captureSource = .scan
        } label: {
            Label("Scan", systemImage: "viewfinder")
                .font(.headline)
                .padding(.horizontal, 14)
                .padding(.vertical, 6)
        }
        .buttonStyle(.glassProminent)
        .buttonBorderShape(.capsule)
        .controlSize(.large)
        .accessibilityIdentifier("scanButton")
    }

    private var emptyState: some View {
        VStack(spacing: 28) {
            Spacer()
            ZStack {
                RoundedRectangle(cornerRadius: 14)
                    .fill(Color(.secondarySystemGroupedBackground))
                    .frame(width: 104, height: 136)
                    .paper(cornerRadius: 14)
                    .rotationEffect(.degrees(-6))
                    .offset(x: -18, y: 6)
                RoundedRectangle(cornerRadius: 14)
                    .fill(Color(.secondarySystemGroupedBackground))
                    .frame(width: 104, height: 136)
                    .paper(cornerRadius: 14)
                    .overlay {
                        Image(systemName: "viewfinder")
                            .font(.system(size: 40, weight: .light))
                            .foregroundStyle(.tint)
                    }
                    .rotationEffect(.degrees(4))
                    .offset(x: 12)
            }
            VStack(spacing: 8) {
                Text("No documents yet").font(.title2.weight(.semibold))
                Text("Scan paper documents, or import from Photos and Files.\nEverything is processed on this device.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            VStack(spacing: 12) {
                scanButton
                Menu {
                    importActions
                } label: {
                    Text("Import").font(.subheadline.weight(.medium)).padding(.vertical, 6)
                }
            }
            Spacer()
            Spacer()
        }
        .padding(.horizontal, 32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.systemGroupedBackground))
    }

    @ViewBuilder
    private var importActions: some View {
        Button("Choose from Photos", systemImage: "photo.on.rectangle") { captureSource = .photos }
        Button("Import from Files", systemImage: "folder") { captureSource = .files }
    }

    @ToolbarContentBuilder
    private var toolbar: some ToolbarContent {
        ToolbarItem(placement: .topBarLeading) {
            Button("Settings", systemImage: "gearshape") { showSettings = true }
        }
        ToolbarItemGroup(placement: .topBarTrailing) {
            Menu("Sort", systemImage: "arrow.up.arrow.down") {
                Picker("Sort", selection: $sort) {
                    ForEach(LibrarySort.allCases) { Text($0.title).tag($0) }
                }
            }
            Menu("Add", systemImage: "plus") {
                Button("Scan document", systemImage: "viewfinder") { captureSource = .scan }
                importActions
            }
        }
    }

    @ViewBuilder
    private func menu(for document: ScanDocument) -> some View {
        Button("Rename", systemImage: "pencil") {
            renameText = document.title
            renaming = document
        }
        Button("Share PDF", systemImage: "square.and.arrow.up") {
            Task {
                library.activity = .init(title: String(localized: "Creating PDF"))
                defer { library.activity = nil }
                do {
                    share = SharePayload(urls: [try await library.exportPDF(document, options: ExportDefaults.options)])
                } catch {
                    library.lastError = error.localizedDescription
                }
            }
        }
        Divider()
        Button("Delete", systemImage: "trash", role: .destructive) { pendingDelete = document }
    }
}

struct DocumentCard: View {
    let document: ScanDocument

    var body: some View {
        let pages = document.orderedPages
        VStack(alignment: .leading, spacing: 10) {
            Color(.secondarySystemGroupedBackground)
                .aspectRatio(3 / 4, contentMode: .fit)
                .overlay(alignment: .top) {
                    if let cover = pages.first {
                        PageImage(page: cover, maxPixel: 520, contentMode: .fill)
                    }
                }
                .paper(cornerRadius: 12)
                .overlay(alignment: .bottomTrailing) {
                    Text("\(pages.count) pages")
                        .font(.caption2.weight(.semibold).monospacedDigit())
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(.regularMaterial, in: .capsule)
                        .padding(8)
                }
            VStack(alignment: .leading, spacing: 2) {
                Text(document.title)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                Text(document.updatedAt.formatted(.relative(presentation: .named)))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 2)
        }
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
    }
}

enum ExportDefaults {
    static var options: PDFExportOptions {
        let defaults = UserDefaults.standard
        return PDFExportOptions(
            pageSize: PageSize(rawValue: defaults.string(forKey: SettingsKey.exportPageSize) ?? "") ?? .fit,
            quality: ExportQuality(rawValue: defaults.string(forKey: SettingsKey.exportQuality) ?? "") ?? .high,
            searchable: defaults.object(forKey: SettingsKey.exportSearchable) as? Bool ?? true
        )
    }
}
