import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../theme/design_tokens.dart';
import '../theme/idj_theme.dart';

class IdjContinueCard extends StatelessWidget {
  final WatchProgress item;
  final VoidCallback onTap;

  const IdjContinueCard({super.key, required this.item, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final c = context.idj;
    final progress = item.ratio.clamp(0.0, 1.0).toDouble();
    return MouseRegion(
      cursor: SystemMouseCursors.click,
      child: GestureDetector(
        onTap: onTap,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(IdjRadii.medium),
          child: Stack(
            fit: StackFit.expand,
            children: [
              item.cover.isNotEmpty
                  ? Image.network(
                      item.cover,
                      fit: BoxFit.cover,
                      errorBuilder: (_, _, _) => ColoredBox(color: c.surface),
                    )
                  : ColoredBox(color: c.surface),
              DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [
                      Colors.transparent,
                      Colors.black.withValues(alpha: 0.85),
                    ],
                  ),
                ),
              ),
              Positioned(
                left: IdjSpacing.md,
                right: IdjSpacing.md,
                bottom: IdjSpacing.md,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      item.title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 13.5,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      item.epTitle ?? '第 ${item.ep} 集',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Color(0xCCFFFFFF),
                        fontSize: 11.5,
                      ),
                    ),
                  ],
                ),
              ),
              Align(
                alignment: Alignment.bottomLeft,
                child: FractionallySizedBox(
                  widthFactor: progress,
                  child: ColoredBox(
                    color: c.accent,
                    child: const SizedBox(height: 3),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
