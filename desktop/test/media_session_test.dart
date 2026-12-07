import 'package:flutter_test/flutter_test.dart';
import 'package:jiebudiao_desktop/core/media_session.dart';

void main() {
  test('defines the supported presentation modes and statuses', () {
    expect(MediaPresentationMode.values, [
      MediaPresentationMode.compact,
      MediaPresentationMode.focused,
      MediaPresentationMode.immersive,
    ]);
    expect(MediaSessionStatus.values, [
      MediaSessionStatus.playing,
      MediaSessionStatus.paused,
      MediaSessionStatus.loading,
      MediaSessionStatus.error,
      MediaSessionStatus.noSource,
    ]);
  });

  test('has an immutable no-source default session', () {
    const session = MediaSession();

    expect(session.mediaId, isNull);
    expect(session.presentationMode, MediaPresentationMode.compact);
    expect(session.status, MediaSessionStatus.noSource);
    expect(session.position, Duration.zero);
    expect(session.duration, isNull);
  });

  test('copyWith changes selected state while preserving the rest', () {
    const session = MediaSession(
      mediaId: 'episode-1',
      mediaKind: 'video',
      presentationMode: MediaPresentationMode.focused,
      status: MediaSessionStatus.playing,
      position: Duration(seconds: 12),
      duration: Duration(minutes: 1),
      episodeIndex: 2,
      quality: '1080P',
    );

    final updated = session.copyWith(
      presentationMode: MediaPresentationMode.immersive,
      status: MediaSessionStatus.paused,
    );

    expect(updated.mediaId, 'episode-1');
    expect(updated.mediaKind, 'video');
    expect(updated.presentationMode, MediaPresentationMode.immersive);
    expect(updated.status, MediaSessionStatus.paused);
    expect(updated.position, const Duration(seconds: 12));
    expect(updated.duration, const Duration(minutes: 1));
    expect(updated.episodeIndex, 2);
    expect(updated.quality, '1080P');
  });

  test('compares sessions by value', () {
    const first = MediaSession(mediaId: 'track-1');
    const second = MediaSession(mediaId: 'track-1');

    expect(first, second);
    expect(first.hashCode, second.hashCode);
  });

  test('store notifies only when the session changes', () {
    final store = MediaSessionStore();
    var notifications = 0;
    store.addListener(() => notifications++);

    store.replace(const MediaSession());
    expect(notifications, 0);

    store.update(
      mediaId: 'episode-1',
      mediaKind: 'video',
      status: MediaSessionStatus.loading,
    );
    expect(notifications, 1);
    expect(store.value.mediaId, 'episode-1');
    expect(store.value.status, MediaSessionStatus.loading);
  });

  test('explicit empty values clear optional media context', () {
    const session = MediaSession(quality: '1080P', error: 'failed');
    final cleared = session.copyWith(quality: '', error: '');

    expect(cleared.quality, isEmpty);
    expect(cleared.error, isEmpty);
  });
}
