import 'package:material_ui/material_ui.dart';
import '../core/app_controller.dart';
import '../theme/idj_theme.dart';

class AudiobookScreen extends StatefulWidget {
  final AppController ctrl;
  const AudiobookScreen({super.key, required this.ctrl});

  @override
  State<AudiobookScreen> createState() => _AudiobookScreenState();
}

class _AudiobookScreenState extends State<AudiobookScreen> {
  AppController get ctrl => widget.ctrl;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => ctrl.loadAudiobookHome());
  }

  @override
  Widget build(BuildContext context) {
    final c = context.idj;
    if (ctrl.audiobookPlugins.isEmpty) return Center(child: Text('请先安装听书插件', style: TextStyle(color: c.secondary)));
    return AnimatedBuilder(
      animation: ctrl,
      builder: (_, _) => Padding(
        padding: const EdgeInsets.fromLTRB(92, 20, 28, 20),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('听书', style: TextStyle(color: c.text, fontSize: 24, fontWeight: FontWeight.w800)),
          const SizedBox(height: 16),
          if (ctrl.audiobookError != null) Text(ctrl.audiobookError!, style: TextStyle(color: c.danger)),
          Expanded(child: ctrl.audiobookItems.isEmpty
              ? Center(child: Text(ctrl.audiobookLoading ? '正在加载…' : '暂无书籍', style: TextStyle(color: c.secondary)))
              : GridView.builder(
                  gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(maxCrossAxisExtent: 260, mainAxisExtent: 120, crossAxisSpacing: 12, mainAxisSpacing: 12),
                  itemCount: ctrl.audiobookItems.length,
                  itemBuilder: (_, i) {
                    final item = ctrl.audiobookItems[i];
                    return InkWell(
                      onTap: () => ctrl.openAudiobook(item),
                      child: Container(
                        padding: const EdgeInsets.all(14),
                        decoration: BoxDecoration(color: c.surface, borderRadius: BorderRadius.circular(18)),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          Text(item['title']?.toString() ?? '', maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(color: c.text, fontWeight: FontWeight.w700)),
                          const SizedBox(height: 8),
                          Text([item['author'], item['narrator']].where((x) => x != null && x.toString().isNotEmpty).join(' · '), maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(color: c.secondary, fontSize: 12)),
                          const Spacer(),
                          Text('${item['chapterCount'] ?? 0} 章', style: TextStyle(color: c.tertiary, fontSize: 11)),
                        ]),
                      ),
                    );
                  },
                )),
          if (ctrl.audiobookBook != null) ...[
            const SizedBox(height: 12),
            Text(ctrl.audiobookBook!['title']?.toString() ?? '', style: TextStyle(color: c.text, fontWeight: FontWeight.w800)),
            Wrap(spacing: 8, children: [for (final chapter in ctrl.audiobookChapters) TextButton(onPressed: () => ctrl.playAudiobook(chapter), child: Text(chapter['title']?.toString() ?? '章节'))]),
          ],
        ]),
      ),
    );
  }
}
