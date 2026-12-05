import SwiftData
import SwiftUI

@main
struct ScannerXApp: App {
    private let container: ModelContainer
    @State private var library: Library
    private let router = AppRouter()
    @State private var updates: UpdateChecker

    init() {
        Workspace.purge()
        do {
            container = try ModelContainer(for: ScanDocument.self, ScanPage.self)
        } catch {
            fatalError("Could not open the document store: \(error)")
        }
        let library = Library(context: container.mainContext)
        _library = State(initialValue: library)
        let updates = UpdateChecker()
        _updates = State(initialValue: updates)
        #if DEBUG
        if CommandLine.arguments.contains("-seedSamples") {
            SampleData.seed(into: library)
        }
        SampleData.applyDebugScreen(to: router, library: library, updates: updates)
        #endif
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(library)
                .environment(router)
                .environment(updates)
        }
        .modelContainer(container)
    }
}

enum Route: Hashable {
    case document(ScanDocument)
    case page(ScanPage)
}

@MainActor
@Observable
final class AppRouter {
    enum Tab: Hashable {
        case library, toolbox
    }

    var tab: Tab = .library
    var libraryPath: [Route] = []
    var toolboxPath: [PDFTool] = []
    /// 置为 true 时文档库打开设置页（调试启动参数使用）。
    var showsSettings = false

    func open(_ document: ScanDocument) {
        tab = .library
        libraryPath = [.document(document)]
    }
}

struct RootView: View {
    @Environment(Library.self) private var library
    @Environment(AppRouter.self) private var router
    @Environment(UpdateChecker.self) private var updates

    var body: some View {
        @Bindable var router = router
        @Bindable var updates = updates
        @Bindable var library = library
        TabView(selection: $router.tab) {
            Tab("Documents", systemImage: "doc.viewfinder", value: AppRouter.Tab.library) {
                LibraryView()
            }
            Tab("Toolbox", systemImage: "square.grid.2x2", value: AppRouter.Tab.toolbox) {
                ToolboxView()
            }
        }
        .tint(.brand)
        .overlay {
            if let activity = library.activity {
                ActivityOverlay(activity: activity)
            }
        }
        .animation(.smooth(duration: 0.25), value: library.activity != nil)
        .alert("Something went wrong", isPresented: Binding(get: { library.lastError != nil }, set: { if !$0 { library.lastError = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(library.lastError ?? "")
        }
        .sheet(item: $updates.offered) { release in
            UpdateSheet(release: release)
                .onAppear { updates.markPresented() }
        }
        .task {
            // 截图、调试界面与自动化测试不联网。
            let arguments = CommandLine.arguments
            guard !arguments.contains("-seedSamples"), !arguments.contains("-noUpdateCheck") else { return }
            guard ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil else { return }
            await updates.checkAutomatically()
        }
    }
}

extension Color {
    /// 品牌主色：墨色（深色模式下反白），定义在资源目录的 AccentColor 中。
    static let brand = Color("AccentColor")
    /// 墨色按钮上的文字与图标颜色：浅色模式白、深色模式黑。
    static let onBrand = Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(white: 0.08, alpha: 1) : .white })
    /// 开关打开时的轨道色：浅色模式墨色；深色模式用中灰，否则白色滑块会和轨道混在一起。
    static let switchOn = Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? .systemGray : UIColor(red: 0.09, green: 0.09, blue: 0.102, alpha: 1) })
}
