import 'package:flutter_test/flutter_test.dart';
import 'package:jiebudiao_desktop/core/models.dart';

void main() {
  test('changedFieldsSince 只包含改动过的字段', () {
    const before = AppSettings(homeSourceOrder: ['a', 'b'], enableTvbox: true);
    const after = AppSettings(homeSourceOrder: ['b', 'a'], enableTvbox: true);

    final patch = after.changedFieldsSince(before);

    expect(patch.keys, ['homeSourceOrder']);
    expect(patch['homeSourceOrder'], ['b', 'a']);
  });

  test('musicSearchHistory 往返保留并清洗', () {
    const before = AppSettings();
    const after = AppSettings(musicSearchHistory: ['周杰伦', '李荣浩']);

    final patch = after.changedFieldsSince(before);
    expect(patch.keys, ['musicSearchHistory']);
    expect(patch['musicSearchHistory'], ['周杰伦', '李荣浩']);

    final restored = AppSettings.fromJson({
      'musicSearchHistory': [' 周杰伦 ', '', '周杰伦', '李荣浩'],
    });
    expect(restored.musicSearchHistory, ['周杰伦', '李荣浩']);
  });

  test('没有改动时补丁为空，不会把旧值整份写回', () {
    const settings = AppSettings(showAdult: true, webdav: {'url': 'https://dav.example.com'});
    expect(settings.changedFieldsSince(settings), isEmpty);
  });
}
