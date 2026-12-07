import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:jiebudiao_desktop/design/navigation.dart';
import 'package:jiebudiao_desktop/theme/doodle_kit.dart';
import 'package:jiebudiao_desktop/theme/idj_theme.dart';

void main() {
  testWidgets('accepts a valid integer selection after clamping', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        home: IdjThemeScope(
          colors: IdjColors.darkPalette,
          child: Scaffold(
            body: IdjNavigation(
              expanded: false,
              selectedIndex: 99,
              items: const [
                IdjNavigationItem(glyph: YMTabGlyph.home, label: '首页'),
              ],
              onSelect: (_) {},
              onToggleExpanded: () {},
            ),
          ),
        ),
      ),
    );
    expect(tester.takeException(), isNull);
  });

  testWidgets('renders semantic rail items and reports selection', (
    tester,
  ) async {
    YMTabGlyph? selected;
    var expanded = false;

    await tester.pumpWidget(
      MaterialApp(
        home: IdjThemeScope(
          colors: IdjColors.darkPalette,
          child: Scaffold(
            body: IdjNavigation(
              expanded: expanded,
              selectedIndex: 0,
              items: const [
                IdjNavigationItem(glyph: YMTabGlyph.home, label: '首页'),
                IdjNavigationItem(glyph: YMTabGlyph.music, label: '音乐'),
              ],
              onSelect: (index) =>
                  selected = index == 1 ? YMTabGlyph.music : YMTabGlyph.home,
              onToggleExpanded: () => expanded = !expanded,
            ),
          ),
        ),
      ),
    );

    expect(find.byTooltip('首页'), findsOneWidget);
    expect(find.byTooltip('音乐'), findsOneWidget);
    expect(find.text('首页'), findsNothing);

    await tester.tap(find.byTooltip('音乐'));
    expect(selected, YMTabGlyph.music);
  });

  testWidgets('expanded rail exposes labels without enlarging icons', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        home: IdjThemeScope(
          colors: IdjColors.darkPalette,
          child: Scaffold(
            body: IdjNavigation(
              expanded: true,
              selectedIndex: 0,
              items: const [
                IdjNavigationItem(glyph: YMTabGlyph.home, label: '首页'),
              ],
              onSelect: (_) {},
              onToggleExpanded: () {},
            ),
          ),
        ),
      ),
    );

    expect(find.text('首页'), findsOneWidget);
    expect(find.byIcon(Icons.home_rounded), findsNothing);
  });
}
