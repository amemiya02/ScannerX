import SwiftData
import SwiftUI

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(UpdateChecker.self) private var updates
    @Query private var documents: [ScanDocument]

    @AppStorage(SettingsKey.photoFilter) private var photoFilter: PageFilter = .enhance
    @AppStorage(SettingsKey.autoOCR) private var autoOCR = true
    @AppStorage(SettingsKey.exportQuality) private var quality: ExportQuality = .high
    @AppStorage(SettingsKey.exportPageSize) private var pageSize: PageSize = .fit
    @AppStorage(SettingsKey.exportSearchable) private var searchable = true

    @AppStorage(SettingsKey.autoUpdateCheck) private var autoUpdateCheck = true

    @State private var storage: Int64?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Filter for imported photos", selection: $photoFilter) {
                        ForEach(PageFilter.allCases) { Text($0.title).tag($0) }
                    }
                    Toggle("Recognize text automatically", isOn: $autoOCR).tint(Color.switchOn)
                } header: {
                    Text("Import")
                }

                Section("Export defaults") {
                    Picker("Page size", selection: $pageSize) {
                        ForEach(PageSize.allCases) { Text($0.title).tag($0) }
                    }
                    Picker("Quality", selection: $quality) {
                        ForEach(ExportQuality.allCases) { Text($0.title).tag($0) }
                    }
                    Toggle("Searchable PDF", isOn: $searchable).tint(Color.switchOn)
                }

                Section("Storage") {
                    LabeledContent("Documents", value: documents.count.formatted())
                    LabeledContent("Space used", value: storage?.formatted(.byteCount(style: .file)) ?? String(localized: "Calculating…"))
                }

                Section {
                    LabeledContent("Version", value: UpdateChecker.bundleVersion)
                    Toggle("Check for updates automatically", isOn: $autoUpdateCheck).tint(Color.switchOn)
                    Button {
                        Task { await updates.checkNow() }
                    } label: {
                        HStack {
                            Text("Check for updates")
                            Spacer()
                            updateStatus
                        }
                    }
                    .disabled(updates.status == .checking)
                    if case .available(let release) = updates.status {
                        Button("View release", systemImage: "arrow.up.right") { openURL(release.url) }
                    }
                } header: {
                    Text("Updates")
                }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done", systemImage: "checkmark") { dismiss() }
                }
            }
            .task {
                storage = await Task.detached { PageStore.totalSize() }.value
            }
        }
    }

    @ViewBuilder private var updateStatus: some View {
        switch updates.status {
        case .idle:
            EmptyView()
        case .checking:
            ProgressView()
        case .upToDate:
            Label("You're up to date", systemImage: "checkmark.circle.fill")
                .labelStyle(.titleAndIcon)
                .foregroundStyle(.secondary)
        case .available(let release):
            Text("Version \(release.version) is available").foregroundStyle(Color.brand)
        case .failed:
            Text("Couldn't check for updates").foregroundStyle(.red)
        }
    }
}
