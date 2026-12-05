import SwiftUI

/// 发现新版本时的提示：版本号、更新说明，以及前往发布页 / 稍后 / 跳过此版本。
struct UpdateSheet: View {
    let release: AppRelease
    @Environment(UpdateChecker.self) private var updates
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(spacing: 14) {
                    Image(systemName: "arrow.down.circle.fill")
                        .font(.system(size: 52))
                        .foregroundStyle(Color.brand)
                        .padding(.top, 28)
                    Text("Version \(release.version) is available")
                        .font(.title2.weight(.semibold))
                        .multilineTextAlignment(.center)
                    Text("You have version \(UpdateChecker.bundleVersion).")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    if !release.notes.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("What's new").font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
                            Text(release.notes).font(.callout).textSelection(.enabled)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(16)
                        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 18))
                        .padding(.top, 8)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 12)
            }
            VStack(spacing: 6) {
                Button {
                    openURL(release.url)
                    dismiss()
                } label: {
                    Text("View release").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.glassProminent)
                .foregroundStyle(Color.onBrand)
                Button("Later") { dismiss() }
                    .padding(.vertical, 6)
                Button("Skip this version") {
                    updates.skip(release)
                    dismiss()
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 12)
        }
        .background(Color(.systemGroupedBackground))
        .tint(.brand)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }
}
