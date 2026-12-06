import XCTest
#if canImport(Jiebudiao)
@testable import Jiebudiao
#else
@testable import STV
#endif

@MainActor
final class ModuleSearchHistoryTests: XCTestCase {
    func testTrimDeduplicateAndMoveToFront() {
        withDefaults { defaults in
            let history = ModuleSearchHistoryStore(module: "music", defaults: defaults)
            history.add("  歌曲  ")
            history.add("歌手")
            history.add("歌曲")
            history.add(" \n ")
            XCTAssertEqual(history.entries, ["歌曲", "歌手"])
        }
    }

    func testTwentyEntriesSurviveRestartAndDeletion() {
        withDefaults { defaults in
            let history = ModuleSearchHistoryStore(module: "novel", defaults: defaults)
            for index in 0..<25 { history.add("关键词\(index)") }
            let restored = ModuleSearchHistoryStore(module: "novel", defaults: defaults)
            XCTAssertEqual(restored.entries, (5..<25).reversed().map { "关键词\($0)" })
            restored.remove(" 关键词24 ")
            XCTAssertEqual(ModuleSearchHistoryStore(module: "novel", defaults: defaults).entries.first, "关键词23")
            restored.clear()
            XCTAssertTrue(ModuleSearchHistoryStore(module: "novel", defaults: defaults).entries.isEmpty)
        }
    }

    func testModuleHistoriesStayIndependent() {
        withDefaults { defaults in
            let music = ModuleSearchHistoryStore(module: "music", defaults: defaults)
            let novel = ModuleSearchHistoryStore(module: "novel", defaults: defaults)
            let audiobook = ModuleSearchHistoryStore(module: "audiobook", defaults: defaults)
            music.add("歌曲"); novel.add("小说"); audiobook.add("主播")
            novel.clear()
            XCTAssertEqual(music.entries, ["歌曲"])
            XCTAssertEqual(audiobook.entries, ["主播"])
            XCTAssertTrue(novel.entries.isEmpty)
        }
    }

    func testMalformedDataDoesNotPreventNewSearches() {
        withDefaults { defaults in
            defaults.set("not-an-array", forKey: "stv.searchHistory.music")
            let history = ModuleSearchHistoryStore(module: "music", defaults: defaults)
            XCTAssertTrue(history.entries.isEmpty)
            history.add("歌曲")
            XCTAssertEqual(ModuleSearchHistoryStore(module: "music", defaults: defaults).entries, ["歌曲"])
        }
    }

    func testSavedRowsAreNormalizedAndDeduplicated() {
        withDefaults { defaults in
            defaults.set([" 三体 ", "", "三体", "刘慈欣"], forKey: "stv.searchHistory.novel")
            let history = ModuleSearchHistoryStore(module: "novel", defaults: defaults)
            XCTAssertEqual(history.entries, ["三体", "刘慈欣"])
        }
    }

    func testVideoHistoryMergeKeepsTwentyTermsByDefault() {
        let terms = (0..<25).map { "关键词\($0)" }
        let added = Dictionary(uniqueKeysWithValues: terms.enumerated().map { ($0.element, Int64($0.offset + 1)) })
        let result = LibraryStore.mergeSearchHistory(localItems: terms, localMeta: SearchHistoryMeta(added: added),
            incomingItems: [], incomingMeta: SearchHistoryMeta())
        XCTAssertEqual(result.0.count, 20)
        XCTAssertEqual(result.0.first, "关键词24")
    }

    private func withDefaults(_ body: (UserDefaults) -> Void) {
        let suite = "ModuleSearchHistoryTests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        body(defaults)
    }
}
