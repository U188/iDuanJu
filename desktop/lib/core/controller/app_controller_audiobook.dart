part of '../app_controller.dart';

extension AppControllerAudiobookExt on AppController {
  List<InstalledPlugin> get audiobookPlugins =>
      plugins.where((p) => p.enabled && p.type == 'audiobook').toList();

  Future<void> loadAudiobookHome() async {
    final pid = audiobookPluginId ??= audiobookPlugins.firstOrNull?.id;
    if (core == null || pid == null) return;
    audiobookLoading = true;
    audiobookError = null;
    notifyListeners();
    try {
      final response = await core!.invoke('audiobook.home', {'pluginId': pid})
          as Map<String, dynamic>;
      audiobookItems = ((response['items'] as List?) ?? const [])
          .whereType<Map>()
          .map(Map<String, dynamic>.from)
          .toList();
    } catch (error) {
      audiobookError = '$error';
    }
    audiobookLoading = false;
    notifyListeners();
  }

  Future<void> openAudiobook(Map<String, dynamic> item) async {
    final pid = audiobookPluginId;
    if (core == null || pid == null) return;
    audiobookBook = item;
    audiobookChapters = [];
    try {
      final response = await core!.invoke('audiobook.detail', {
        'pluginId': pid,
        'bookId': item['id'],
      }) as Map<String, dynamic>;
      audiobookBook = Map<String, dynamic>.from(
        (response['book'] as Map?) ?? item,
      );
      audiobookChapters = ((response['chapters'] as List?) ?? const [])
          .whereType<Map>()
          .map(Map<String, dynamic>.from)
          .toList();
    } catch (error) {
      audiobookError = '$error';
    }
    notifyListeners();
  }

  Future<void> playAudiobook(Map<String, dynamic> chapter) async {
    final pid = audiobookPluginId;
    final bookId = audiobookBook?['id']?.toString();
    if (core == null || pid == null || bookId == null) return;
    try {
      final response = await core!.invoke('audiobook.play', {
        'pluginId': pid,
        'bookId': bookId,
        'chapterId': chapter['id'],
      }) as Map<String, dynamic>;
      audiobookAudioUrl = (response['proxiedUrl'] ?? response['url'])?.toString();
      if (audiobookAudioUrl == null || audiobookAudioUrl!.isEmpty) {
        throw StateError('插件没有返回音频地址');
      }
      await musicPlayer.pause();
      await videoPlayer.pause();
      await novelAudioPlayer.open(Media(audiobookAudioUrl!));
      await novelAudioPlayer.play();
    } catch (error) {
      audiobookError = '$error';
    }
    notifyListeners();
  }
}
