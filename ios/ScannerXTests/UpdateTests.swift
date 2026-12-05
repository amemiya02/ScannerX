import Foundation
import Testing
@testable import ScannerX

@Suite struct UpdateCheckerTests {
    @Test func comparesVersionsNumerically() {
        #expect(UpdateChecker.isVersion("0.2.0", newerThan: "0.1.0"))
        #expect(UpdateChecker.isVersion("v0.10.0", newerThan: "0.9.9"))
        #expect(UpdateChecker.isVersion("1.0", newerThan: "0.99.99"))
        #expect(UpdateChecker.isVersion("1.0.1", newerThan: "1.0"))
        #expect(!UpdateChecker.isVersion("1.0", newerThan: "1.0.0"))
        #expect(!UpdateChecker.isVersion("0.1.0", newerThan: "0.1.0"))
        #expect(!UpdateChecker.isVersion("0.1.0", newerThan: "0.2.0"))
        #expect(!UpdateChecker.isVersion("garbage", newerThan: "0.1.0"))
        #expect(UpdateChecker.normalized("v1.2.3-beta.1") == "1.2.3")
    }

    private static func payload(tag: String, url: String = "https://github.com/amemiya02/ScannerX/releases/tag/v0.2.0") -> Data {
        Data(#"{"tag_name":"\#(tag)","name":"x","body":"  - Faster scanning\n","html_url":"\#(url)","assets":[]}"#.utf8)
    }

    @Test func decodesReleasePayload() throws {
        let release = try UpdateChecker.decode(Self.payload(tag: "v0.2.0"))
        #expect(release.version == "0.2.0")
        #expect(release.notes == "- Faster scanning")
        #expect(release.url.absoluteString == "https://github.com/amemiya02/ScannerX/releases/tag/v0.2.0")
        #expect(throws: (any Error).self) { try UpdateChecker.decode(Data("{}".utf8)) }
        for bad in ["https://example.com/x", "https://github.com.evil.com/amemiya02/ScannerX/releases", "https://github.com:8443/amemiya02/ScannerX/releases",
                    "https://user:pw@github.com/amemiya02/ScannerX/releases", "https://github.com/someone/else/releases", "http://github.com/amemiya02/ScannerX/releases"] {
            #expect(throws: (any Error).self, "\(bad)") { try UpdateChecker.decode(Self.payload(tag: "v9", url: bad)) }
        }
        #expect(throws: (any Error).self) { try UpdateChecker.decode(Self.payload(tag: "latest")) }
    }

    @Test @MainActor func unseenOfferIsRetriedAndClockRollbackStillChecks() async {
        let defaults = freshDefaults(), calls = Counter()
        let updates = checker(tag: "v0.2.0", defaults: defaults, calls: calls)
        let now = Date(timeIntervalSince1970: 2_000_000_000)
        await updates.checkAutomatically(now: now)
        // 提示没能显示（没有调用 markPresented）：一小时后再次启动应当重新检查。
        updates.offered = nil
        await updates.checkAutomatically(now: now.addingTimeInterval(3600))
        #expect(await calls.value == 2)
        #expect(updates.offered?.version == "0.2.0")
        updates.markPresented(now: now.addingTimeInterval(3600))
        await updates.checkAutomatically(now: now.addingTimeInterval(-86_400 * 30))
        #expect(await calls.value == 3, "a clock set back must not disable the check")
    }

    @MainActor private func checker(tag: String, current: String = "0.1.0", defaults: UserDefaults, calls: Counter = Counter()) -> UpdateChecker {
        UpdateChecker(defaults: defaults, currentVersion: current) {
            await calls.increment()
            return Self.payload(tag: tag)
        }
    }

    actor Counter {
        var value = 0
        func increment() { value += 1 }
    }

    private func freshDefaults() -> UserDefaults {
        let name = "UpdateTests-\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: name)!
        defaults.removePersistentDomain(forName: name)
        return defaults
    }

    @Test @MainActor func automaticCheckOffersNewerVersionOncePerDay() async {
        let defaults = freshDefaults(), calls = Counter()
        let updates = checker(tag: "v0.2.0", defaults: defaults, calls: calls)
        let now = Date(timeIntervalSince1970: 2_000_000_000)
        await updates.checkAutomatically(now: now)
        #expect(updates.offered?.version == "0.2.0")
        updates.markPresented(now: now)
        updates.offered = nil
        await updates.checkAutomatically(now: now.addingTimeInterval(3600))
        #expect(await calls.value == 1, "a second check within 24 hours must not hit the network")
        #expect(updates.offered == nil)
        await updates.checkAutomatically(now: now.addingTimeInterval(25 * 3600))
        #expect(await calls.value == 2)
        #expect(updates.offered?.version == "0.2.0")
    }

    @Test @MainActor func skippedVersionAndDisabledToggleStayQuiet() async {
        let defaults = freshDefaults(), calls = Counter()
        let updates = checker(tag: "v0.2.0", defaults: defaults, calls: calls)
        updates.skip(AppRelease(version: "0.2.0", notes: "", url: URL(string: "https://github.com")!))
        await updates.checkAutomatically()
        #expect(updates.offered == nil)
        #expect(updates.status == .available(AppRelease(version: "0.2.0", notes: "- Faster scanning", url: URL(string: "https://github.com/amemiya02/ScannerX/releases/tag/v0.2.0")!)))

        let off = freshDefaults(), offCalls = Counter()
        off.set(false, forKey: SettingsKey.autoUpdateCheck)
        let disabled = checker(tag: "v0.2.0", defaults: off, calls: offCalls)
        await disabled.checkAutomatically()
        #expect(await offCalls.value == 0)
        #expect(disabled.status == .idle)
    }

    @Test @MainActor func manualCheckReportsUpToDateAndFailure() async {
        let same = checker(tag: "v0.1.0", defaults: freshDefaults())
        await same.checkNow()
        #expect(same.status == .upToDate)
        let failing = UpdateChecker(defaults: freshDefaults(), currentVersion: "0.1.0") { throw URLError(.notConnectedToInternet) }
        await failing.checkNow()
        #expect(failing.status == .failed)
    }
}

@Suite struct LocalizationTests {
    /// 字符串目录里的每个键都必须有简体中文翻译。
    @Test func everyCatalogKeyHasSimplifiedChinese() throws {
        let root = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        for name in ["Localizable", "InfoPlist"] {
            let url = root.appending(path: "ScannerX/Resources/\(name).xcstrings")
            let json = try #require(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
            let strings = try #require(json["strings"] as? [String: [String: Any]])
            #expect(json["sourceLanguage"] as? String == "en")
            #expect(!strings.isEmpty)
            for (key, entry) in strings {
                let localizations = entry["localizations"] as? [String: [String: Any]]
                let unit = localizations?["zh-Hans"]?["stringUnit"] as? [String: Any]
                let value = unit?["value"] as? String ?? ""
                #expect(!value.isEmpty, "missing zh-Hans translation for “\(key)” in \(name).xcstrings")
                #expect(unit?["state"] as? String == "translated", "“\(key)” is not marked translated")
            }
        }
    }

    /// 应用包里确实带上了两种语言。
    @Test func bundleShipsBothLanguages() {
        #expect(Set(Bundle.main.localizations).isSuperset(of: ["en", "zh-Hans"]))
    }
}
