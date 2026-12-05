import Foundation
import Observation

/// GitHub 上发布的一个版本。
struct AppRelease: Equatable, Identifiable, Sendable {
    var version: String
    var notes: String
    var url: URL

    var id: String { version }
}

/// 检查 GitHub Releases 上是否有新版本。应用内唯一的联网代码都在这里：
/// 只发出一个不带任何用户信息的 GET 请求，读取最新版本号。
/// iOS 不允许应用自行安装更新，所以发现新版本后只负责提示并打开发布页。
@MainActor
@Observable
final class UpdateChecker {
    enum Status: Equatable {
        case idle, checking, upToDate
        case available(AppRelease)
        case failed
    }

    nonisolated static let endpoint = URL(string: "https://api.github.com/repos/amemiya02/ScannerX/releases/latest")!
    nonisolated static let automaticInterval: TimeInterval = 24 * 60 * 60

    private(set) var status: Status = .idle
    /// 自动检查发现的新版本，非空时界面弹出更新提示。
    var offered: AppRelease?

    private let defaults: UserDefaults
    private let currentVersion: String
    private let fetch: @Sendable () async throws -> Data

    init(
        defaults: UserDefaults = .standard,
        currentVersion: String = UpdateChecker.bundleVersion,
        fetch: @escaping @Sendable () async throws -> Data = UpdateChecker.fetchLatest
    ) {
        self.defaults = defaults
        self.currentVersion = currentVersion
        self.fetch = fetch
    }

    nonisolated static var bundleVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0"
    }

    var isAutomatic: Bool {
        defaults.object(forKey: SettingsKey.autoUpdateCheck) as? Bool ?? true
    }

    /// 启动时调用：开关打开、距上次检查超过一天时才联网；用户跳过的版本不再提示。
    func checkAutomatically(now: Date = .now) async {
        guard isAutomatic else { return }
        let last = defaults.double(forKey: SettingsKey.lastUpdateCheck)
        // 系统时钟被调回过去时 elapsed 为负，此时照常检查，避免自动检查长期失效。
        let elapsed = now.timeIntervalSince1970 - last
        guard elapsed < 0 || elapsed >= Self.automaticInterval else { return }
        await check(now: now)
        if case .available(let release) = status, release.version != defaults.string(forKey: SettingsKey.skippedVersion) {
            // 提示真正显示出来之后才开始计 24 小时：如果此刻有别的弹窗挡着没能显示，
            // 下次启动会再检查一次，而不是把这次提示悄悄丢掉。
            defaults.set(last, forKey: SettingsKey.lastUpdateCheck)
            offered = release
        }
    }

    /// 更新提示已经显示给用户时调用。
    func markPresented(now: Date = .now) {
        defaults.set(now.timeIntervalSince1970, forKey: SettingsKey.lastUpdateCheck)
    }

    /// 用户在设置里手动检查：不受时间间隔和“跳过此版本”的限制。
    func checkNow(now: Date = .now) async {
        await check(now: now)
    }

    func skip(_ release: AppRelease) {
        defaults.set(release.version, forKey: SettingsKey.skippedVersion)
        offered = nil
    }

    private func check(now: Date) async {
        guard status != .checking else { return }
        status = .checking
        do {
            let release = try Self.decode(await fetch())
            defaults.set(now.timeIntervalSince1970, forKey: SettingsKey.lastUpdateCheck)
            status = Self.isVersion(release.version, newerThan: currentVersion) ? .available(release) : .upToDate
        } catch {
            status = .failed
        }
    }

    // MARK: 纯逻辑

    private struct Payload: Decodable {
        var tag_name: String
        var body: String?
        var html_url: URL
    }

    nonisolated static func decode(_ data: Data) throws -> AppRelease {
        let payload = try JSONDecoder().decode(Payload.self, from: data)
        // 只接受指向本项目 GitHub 页面的链接，避免被异常响应带去别处。
        let url = payload.html_url
        guard url.scheme == "https", url.host() == "github.com", url.port == nil, url.user() == nil, url.password() == nil,
              url.path().hasPrefix("/amemiya02/ScannerX/") else {
            throw URLError(.badServerResponse)
        }
        // 认不出版本号的标签按失败处理，而不是误报“已是最新”。
        let version = normalized(payload.tag_name)
        guard version.contains(where: \.isNumber) else { throw URLError(.cannotParseResponse) }
        return AppRelease(
            version: version,
            notes: (payload.body ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
            url: payload.html_url
        )
    }

    /// 去掉 `v` 前缀和 `-beta`、`+build` 之类的后缀，只保留数字版本号。
    nonisolated static func normalized(_ tag: String) -> String {
        var version = tag.trimmingCharacters(in: .whitespaces)
        if version.hasPrefix("v") || version.hasPrefix("V") { version.removeFirst() }
        return String(version.prefix { $0.isNumber || $0 == "." })
    }

    /// 按“.”分段逐段比较数字，缺少的段视为 0（`1.2` 等于 `1.2.0`）。
    nonisolated static func isVersion(_ candidate: String, newerThan current: String) -> Bool {
        let lhs = components(candidate), rhs = components(current)
        for index in 0..<max(lhs.count, rhs.count) {
            let (a, b) = (index < lhs.count ? lhs[index] : 0, index < rhs.count ? rhs[index] : 0)
            if a != b { return a > b }
        }
        return false
    }

    private nonisolated static func components(_ version: String) -> [Int] {
        normalized(version).split(separator: ".").map { Int($0) ?? 0 }
    }

    // MARK: 网络

    nonisolated static func fetchLatest() async throws -> Data {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 10
        configuration.timeoutIntervalForResource = 15
        configuration.httpCookieStorage = nil
        configuration.httpShouldSetCookies = false
        configuration.urlCache = nil
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        let session = URLSession(configuration: configuration)
        defer { session.finishTasksAndInvalidate() }
        var request = URLRequest(url: endpoint)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("ScannerX", forHTTPHeaderField: "User-Agent")
        let (data, response) = try await session.data(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
        return data
    }
}
