import CoreGraphics
import Foundation

enum STVDesignTokens {
    enum Spacing {
        static let extraSmall: CGFloat = 4
        static let small: CGFloat = 8
        static let medium: CGFloat = 12
        static let large: CGFloat = 16
        static let extraLarge: CGFloat = 24
        static let doubleExtraLarge: CGFloat = 32
        static let tripleExtraLarge: CGFloat = 48
        static let quadrupleExtraLarge: CGFloat = 64
    }

    enum Radii {
        static let small: CGFloat = 8
        static let medium: CGFloat = 14
        static let large: CGFloat = 22
        static let floating: CGFloat = 999
    }

    enum Motion {
        static let pressMotion: TimeInterval = 0.16
        static let selectionMotion: TimeInterval = 0.32
        static let panelMotion: TimeInterval = 0.42
        static let heroExpandMotion: TimeInterval = 0.52
        static let stateMotion: TimeInterval = 0.22
        static let reducedMotion: TimeInterval = 0.15
    }
}

enum MediaPresentationMode: String, Codable, CaseIterable, Hashable {
    case compact
    case focused
    case immersive
}

enum MediaPlaybackStatus: String, Codable, CaseIterable, Hashable {
    case playing
    case paused
    case loading
    case error
    case noSource
}

struct MediaState: Codable, Equatable, Hashable {
    var mediaID: String?
    var mediaKind: String?
    var presentationMode: MediaPresentationMode
    var playbackStatus: MediaPlaybackStatus
    var position: TimeInterval
    var duration: TimeInterval?
    var episodeIndex: Int?
    var quality: String?
    var error: String?

    init(
        mediaID: String? = nil,
        mediaKind: String? = nil,
        presentationMode: MediaPresentationMode = .compact,
        playbackStatus: MediaPlaybackStatus = .noSource,
        position: TimeInterval = 0,
        duration: TimeInterval? = nil,
        episodeIndex: Int? = nil,
        quality: String? = nil,
        error: String? = nil
    ) {
        self.mediaID = mediaID
        self.mediaKind = mediaKind
        self.presentationMode = presentationMode
        self.playbackStatus = playbackStatus
        self.position = position
        self.duration = duration
        self.episodeIndex = episodeIndex
        self.quality = quality
        self.error = error
    }
}
