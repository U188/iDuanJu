import 'package:material_ui/material_ui.dart';

import '../theme/doodle_kit.dart';
import '../theme/idj_theme.dart';
import '../theme/motion_kit.dart';
import '../theme/design_tokens.dart';

class IdjNavigationItem {
  final YMTabGlyph glyph;
  final String label;

  const IdjNavigationItem({required this.glyph, required this.label});
}

class IdjNavigation extends StatelessWidget {
  final bool expanded;
  final int selectedIndex;
  final List<IdjNavigationItem> items;
  final ValueChanged<int> onSelect;
  final VoidCallback onToggleExpanded;

  const IdjNavigation({
    super.key,
    required this.expanded,
    required this.selectedIndex,
    required this.items,
    required this.onSelect,
    required this.onToggleExpanded,
  });

  @override
  Widget build(BuildContext context) {
    final c = context.idj;
    final safeSelected = selectedIndex.clamp(-1, items.length - 1).toInt();
    return YMDockSurface(
      radius: IdjRadii.large,
      padding: const EdgeInsets.symmetric(
        vertical: IdjSpacing.sm,
        horizontal: 6,
      ),
      child: SizedBox(
        width: expanded ? 168 : 48,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            IdjSlidingCapsuleRail(
              itemCount: items.length,
              selectedIndex: safeSelected,
              expanded: expanded,
              capsuleColor: c.text.withValues(alpha: 0.11),
              capsuleBorderColor: c.accentLine.withValues(alpha: 0.32),
              itemBuilder: (index, active) {
                final item = items[index];
                final button = GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: () => onSelect(index),
                  child: SizedBox(
                    height: 42,
                    child: Padding(
                      padding: EdgeInsets.symmetric(
                        horizontal: expanded ? 12 : 0,
                      ),
                      child: Row(
                        mainAxisAlignment: expanded
                            ? MainAxisAlignment.start
                            : MainAxisAlignment.center,
                        children: [
                          YMTabIcon(
                            glyph: item.glyph,
                            size: 20,
                            active: active,
                          ),
                          if (expanded) ...[
                            const SizedBox(width: IdjSpacing.md - 1),
                            Text(
                              item.label,
                              style: TextStyle(
                                color: active ? c.accent : c.text,
                                fontSize: 13.5,
                                fontWeight: active
                                    ? FontWeight.w700
                                    : FontWeight.w500,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),
                );
                return Tooltip(
                  message: expanded ? '' : item.label,
                  child: MouseRegion(
                    cursor: SystemMouseCursors.click,
                    child: button,
                  ),
                );
              },
            ),
            const SizedBox(height: IdjSpacing.xs + 2),
            Divider(
              color: c.hairline,
              height: 1,
              indent: IdjSpacing.sm,
              endIndent: IdjSpacing.sm,
            ),
            const SizedBox(height: IdjSpacing.xs + 2),
            GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTap: onToggleExpanded,
              child: SizedBox(
                height: 32,
                child: Icon(
                  expanded
                      ? Icons.chevron_left_rounded
                      : Icons.chevron_right_rounded,
                  color: c.secondary,
                  size: 18,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
