import 'package:flutter/foundation.dart';

enum MediaPresentationMode { compact, focused, immersive }

enum MediaSessionStatus { playing, paused, loading, error, noSource }

class MediaSession {
  static const Object _unset = Object();

  const MediaSession({
    this.mediaId,
    this.mediaKind,
    this.presentationMode = MediaPresentationMode.compact,
    this.status = MediaSessionStatus.noSource,
    this.position = Duration.zero,
    this.duration,
    this.episodeIndex,
    this.quality,
    this.error,
  });

  final String? mediaId;
  final String? mediaKind;
  final MediaPresentationMode presentationMode;
  final MediaSessionStatus status;
  final Duration position;
  final Duration? duration;
  final int? episodeIndex;
  final String? quality;
  final String? error;

  MediaSession copyWith({
    Object? mediaId = _unset,
    Object? mediaKind = _unset,
    Object? presentationMode = _unset,
    Object? status = _unset,
    Object? position = _unset,
    Object? duration = _unset,
    Object? episodeIndex = _unset,
    Object? quality = _unset,
    Object? error = _unset,
  }) {
    return MediaSession(
      mediaId: identical(mediaId, _unset) ? this.mediaId : mediaId as String?,
      mediaKind: identical(mediaKind, _unset)
          ? this.mediaKind
          : mediaKind as String?,
      presentationMode: identical(presentationMode, _unset)
          ? this.presentationMode
          : presentationMode as MediaPresentationMode,
      status: identical(status, _unset)
          ? this.status
          : status as MediaSessionStatus,
      position: identical(position, _unset)
          ? this.position
          : position as Duration,
      duration: identical(duration, _unset)
          ? this.duration
          : duration as Duration?,
      episodeIndex: identical(episodeIndex, _unset)
          ? this.episodeIndex
          : episodeIndex as int?,
      quality: identical(quality, _unset) ? this.quality : quality as String?,
      error: identical(error, _unset) ? this.error : error as String?,
    );
  }

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        other is MediaSession &&
            other.mediaId == mediaId &&
            other.mediaKind == mediaKind &&
            other.presentationMode == presentationMode &&
            other.status == status &&
            other.position == position &&
            other.duration == duration &&
            other.episodeIndex == episodeIndex &&
            other.quality == quality &&
            other.error == error;
  }

  @override
  int get hashCode => Object.hash(
    mediaId,
    mediaKind,
    presentationMode,
    status,
    position,
    duration,
    episodeIndex,
    quality,
    error,
  );
}

class MediaSessionStore extends ChangeNotifier {
  MediaSessionStore([this._value = const MediaSession()]);

  MediaSession _value;

  MediaSession get value => _value;

  void replace(MediaSession next) {
    if (next == _value) return;
    _value = next;
    notifyListeners();
  }

  void update({
    Object? mediaId = MediaSession._unset,
    Object? mediaKind = MediaSession._unset,
    Object? presentationMode = MediaSession._unset,
    Object? status = MediaSession._unset,
    Object? position = MediaSession._unset,
    Object? duration = MediaSession._unset,
    Object? episodeIndex = MediaSession._unset,
    Object? quality = MediaSession._unset,
    Object? error = MediaSession._unset,
  }) {
    replace(
      _value.copyWith(
        mediaId: mediaId,
        mediaKind: mediaKind,
        presentationMode: presentationMode,
        status: status,
        position: position,
        duration: duration,
        episodeIndex: episodeIndex,
        quality: quality,
        error: error,
      ),
    );
  }
}
