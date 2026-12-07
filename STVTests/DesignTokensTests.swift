import XCTest
@testable import STV

final class DesignTokensTests: XCTestCase {
    func testSpacingAndRadiiMatchSharedContract() {
        XCTAssertEqual(STVDesignTokens.Spacing.extraSmall, 4)
        XCTAssertEqual(STVDesignTokens.Spacing.small, 8)
        XCTAssertEqual(STVDesignTokens.Spacing.medium, 12)
        XCTAssertEqual(STVDesignTokens.Spacing.large, 16)
        XCTAssertEqual(STVDesignTokens.Spacing.extraLarge, 24)
        XCTAssertEqual(STVDesignTokens.Spacing.doubleExtraLarge, 32)
        XCTAssertEqual(STVDesignTokens.Spacing.tripleExtraLarge, 48)
        XCTAssertEqual(STVDesignTokens.Spacing.quadrupleExtraLarge, 64)
        XCTAssertEqual(STVDesignTokens.Radii.small, 8)
        XCTAssertEqual(STVDesignTokens.Radii.medium, 14)
        XCTAssertEqual(STVDesignTokens.Radii.large, 22)
        XCTAssertEqual(STVDesignTokens.Radii.floating, 999)
    }

    func testMotionTokensMatchSharedContract() {
        XCTAssertEqual(STVDesignTokens.Motion.pressMotion, 0.16, accuracy: 0.0001)
        XCTAssertEqual(STVDesignTokens.Motion.selectionMotion, 0.32, accuracy: 0.0001)
        XCTAssertEqual(STVDesignTokens.Motion.panelMotion, 0.42, accuracy: 0.0001)
        XCTAssertEqual(STVDesignTokens.Motion.heroExpandMotion, 0.52, accuracy: 0.0001)
        XCTAssertEqual(STVDesignTokens.Motion.stateMotion, 0.22, accuracy: 0.0001)
        XCTAssertEqual(STVDesignTokens.Motion.reducedMotion, 0.15, accuracy: 0.0001)
    }

    func testStatusBarOverrideStackUsesNewestOwnerAndRestoresBaseState() {
        let first = StatusBarGate.Override(owner: UUID(), hidden: true, style: .lightContent)
        let second = StatusBarGate.Override(owner: UUID(), hidden: false, style: nil)

        XCTAssertTrue(StatusBarGate.resolveHidden(baseHidden: false, overrides: [first]))
        XCTAssertFalse(StatusBarGate.resolveHidden(baseHidden: false, overrides: [first, second]))
        XCTAssertTrue(StatusBarGate.resolveHidden(baseHidden: true, overrides: []))
    }

    func testMediaStateDefaultsAndModesAreStable() {
        let state = MediaState()

        XCTAssertNil(state.mediaID)
        XCTAssertEqual(state.presentationMode, .compact)
        XCTAssertEqual(state.playbackStatus, .noSource)
        XCTAssertEqual(
            MediaPresentationMode.allCases,
            [.compact, .focused, .immersive]
        )
        XCTAssertEqual(
            MediaPlaybackStatus.allCases,
            [.playing, .paused, .loading, .error, .noSource]
        )
    }
}
