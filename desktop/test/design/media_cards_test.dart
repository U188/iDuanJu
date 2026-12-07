import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:jiebudiao_desktop/core/models.dart';
import 'package:jiebudiao_desktop/design/media_cards.dart';
import 'package:jiebudiao_desktop/theme/idj_theme.dart';

WatchProgress progress({String cover = '', double sec = 0, double dur = 0}) =>
    WatchProgress(
      sid: 'plugin:item-1',
      pluginId: 'plugin',
      title: '一个很长很长很长的剧集标题用于验证截断',
      cover: cover,
      epIndex: 0,
      ep: 12,
      sec: sec,
      dur: dur,
      updatedAtMs: 1,
      epTitle: '第 12 集',
    );

void main() {
  testWidgets('continue card renders fallback cover and bounded progress', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        home: IdjThemeScope(
          colors: IdjColors.darkPalette,
          child: Scaffold(
            body: SizedBox(
              width: 280,
              height: 180,
              child: IdjContinueCard(
                item: progress(sec: 100, dur: 50),
                onTap: () {},
              ),
            ),
          ),
        ),
      ),
    );
    await tester.pump();

    expect(find.text('一个很长很长很长的剧集标题用于验证截断'), findsOneWidget);
    expect(find.text('第 12 集'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('continue card reports the user action', (tester) async {
    var tapped = false;
    await tester.pumpWidget(
      MaterialApp(
        home: IdjThemeScope(
          colors: IdjColors.darkPalette,
          child: Scaffold(
            body: IdjContinueCard(item: progress(), onTap: () => tapped = true),
          ),
        ),
      ),
    );

    await tester.tap(find.byType(IdjContinueCard));
    expect(tapped, isTrue);
  });
}
