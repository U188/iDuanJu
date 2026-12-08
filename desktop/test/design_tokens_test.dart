import 'package:flutter_test/flutter_test.dart';
import 'package:jiebudiao_desktop/theme/design_tokens.dart';

void main() {
  test('exposes the approved spacing scale', () {
    expect(
      [
        IdjSpacing.xs,
        IdjSpacing.sm,
        IdjSpacing.md,
        IdjSpacing.lg,
        IdjSpacing.xl,
        IdjSpacing.xxl,
        IdjSpacing.xxxl,
        IdjSpacing.xxxxl,
      ],
      [4.0, 8.0, 12.0, 16.0, 24.0, 32.0, 48.0, 64.0],
    );
  });

  test('grid columns step at shared breakpoints', () {
    expect([IdjBreakpoints.medium, IdjBreakpoints.expanded], [960.0, 1280.0]);
    expect(IdjBreakpoints.gridColumns(800), 4);
    expect(IdjBreakpoints.gridColumns(960), 5);
    expect(IdjBreakpoints.gridColumns(1280), 6);
    expect(IdjBreakpoints.gridColumns(1000, min: 3), 4);
  });

  test('exposes the approved radius scale', () {
    expect(
      [IdjRadii.small, IdjRadii.medium, IdjRadii.large, IdjRadii.floating],
      [8.0, 14.0, 22.0, 999.0],
    );
  });

  test('exposes semantic motion durations within the approved ranges', () {
    expect(IdjMotionTokens.press.inMilliseconds, inInclusiveRange(140, 180));
    expect(
      IdjMotionTokens.selection.inMilliseconds,
      inInclusiveRange(280, 360),
    );
    expect(IdjMotionTokens.panel.inMilliseconds, inInclusiveRange(380, 450));
    expect(
      IdjMotionTokens.continuity.inMilliseconds,
      inInclusiveRange(480, 560),
    );
    expect(IdjMotionTokens.state.inMilliseconds, inInclusiveRange(150, 360));
    expect(IdjMotionTokens.reduced.inMilliseconds, 150);
  });
}
