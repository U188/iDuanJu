import XCTest
@testable import STV

final class PluginAudiobookTests: XCTestCase {
    func testAudiobookManifestRequiresAudioContract() throws {
        let json = """
        {
          "schema": 1,
          "id": "com.example.audiobook",
          "name": "示例听书",
          "version": "1.0.0",
          "author": {"name": "测试"},
          "type": "audiobook",
          "adult": false,
          "minAppVersion": "1.0",
          "entry": "main.js",
          "permissions": {"http": ["audio.example.com"]},
          "capabilities": ["detail", "chapters", "play"]
        }
        """.data(using: .utf8)!
        let manifest = try PluginManifest.decode(json)
        XCTAssertEqual(manifest.type, .audiobook)
        XCTAssertEqual(manifest.type.requiredCapabilities, ["detail", "chapters", "play"])
        XCTAssertTrue(manifest.problems().isEmpty)
    }

    func testFavoriteRemovalTombstonePreventsResurrection() {
        var removed = PluginAudiobookLibraryState()
        removed.deletedFavorites = ["book": 20]
        var stale = PluginAudiobookLibraryState()
        stale.favorites = ["book": 10]

        removed.merge(stale)
        XCTAssertNil(removed.favorites["book"])

        var reAdded = PluginAudiobookLibraryState()
        reAdded.favorites = ["book": 30]
        removed.merge(reAdded)
        XCTAssertEqual(removed.favorites["book"], 30)
    }

    func testAudiobookStateDecodesLegacyBackupWithoutFavoriteTombstones() throws {
        let legacy = #"{"history":[],"favorites":{"book":10},"listened":{},"deleted":{},"clearedAt":0}"#.data(using: .utf8)!
        let state = try JSONDecoder().decode(PluginAudiobookLibraryState.self, from: legacy)
        XCTAssertNil(state.deletedFavorites)
        XCTAssertEqual(state.favorites["book"], 10)
    }
}
