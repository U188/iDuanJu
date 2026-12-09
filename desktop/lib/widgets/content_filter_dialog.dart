import 'package:material_ui/material_ui.dart';
import '../core/app_controller.dart';
import '../theme/doodle_kit.dart';
import '../theme/idj_theme.dart';
import 'desktop_chrome.dart';

/// 宿主内容过滤词表编辑。规则与 Rust `content_filter::parse` 一致：
/// 一行一个词，逗号 / 、 / | / ; 也可分隔；去空白、忽略大小写去重。
List<String> parseFilterWords(String text) {
  final seen = <String>{};
  final out = <String>[];
  for (final raw in text.split(RegExp(r'[\n,，、|;；]'))) {
    final w = raw.trim();
    if (w.isEmpty || !seen.add(w.toLowerCase())) continue;
    out.add(w);
  }
  return out;
}

class ContentFilterDialog extends StatefulWidget {
  final AppController ctrl;
  const ContentFilterDialog({super.key, required this.ctrl});

  @override
  State<ContentFilterDialog> createState() => _ContentFilterDialogState();
}

class _ContentFilterDialogState extends State<ContentFilterDialog> {
  late final TextEditingController _cjk;
  late final TextEditingController _latin;

  @override
  void initState() {
    super.initState();
    final s = widget.ctrl.settings;
    _cjk = TextEditingController(text: s.contentFilterCjk.join('\n'));
    _latin = TextEditingController(text: s.contentFilterLatin.join('\n'));
  }

  @override
  void dispose() {
    _cjk.dispose();
    _latin.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final ctrl = widget.ctrl;
    await ctrl.updateSettings(ctrl.settings.copyWith(
      contentFilterCjk: parseFilterWords(_cjk.text),
      contentFilterLatin: parseFilterWords(_latin.text),
      contentFilterUpdatedAtMs: DateTime.now().millisecondsSinceEpoch,
    ));
    if (mounted) Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    final c = context.idj;
    Widget label(String t) => Padding(
          padding: const EdgeInsets.only(bottom: 6, top: 4),
          child: Text(t, style: TextStyle(color: c.secondary, fontSize: 12, fontWeight: FontWeight.w700)),
        );
    return Dialog(
      backgroundColor: Colors.transparent,
      child: YMDockSurface(
        radius: 24,
        padding: const EdgeInsets.all(24),
        child: SizedBox(
          width: 580,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Container(
                    width: 36,
                    height: 36,
                    decoration: BoxDecoration(color: c.accentSoft, borderRadius: BorderRadius.circular(11)),
                    child: Icon(Icons.shield_rounded, color: c.accent, size: 20),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('内容过滤词表', style: TextStyle(color: c.text, fontSize: 17, fontWeight: FontWeight.w800)),
                        Text('对所有插件与采集站生效，命中的条目不会显示。一行一个词',
                            style: TextStyle(color: c.secondary, fontSize: 11.5)),
                      ],
                    ),
                  ),
                  IconButton(
                    visualDensity: VisualDensity.compact,
                    onPressed: () => Navigator.of(context).pop(),
                    icon: Icon(Icons.close_rounded, color: c.secondary, size: 20),
                  ),
                ],
              ),
              const SizedBox(height: 16),
              label('中文 / 日文词（包含即命中）'),
              YMTextField(controller: _cjk, placeholder: '每行一个词', maxLines: 8),
              const SizedBox(height: 12),
              label('英文 / 拉丁词（整词匹配，忽略大小写）'),
              YMTextField(controller: _latin, placeholder: '每行一个词', maxLines: 8, mono: true),
              const SizedBox(height: 18),
              Row(
                mainAxisAlignment: MainAxisAlignment.end,
                children: [
                  YMAsyncButton(label: '取消', onPressed: () async => Navigator.of(context).pop()),
                  const SizedBox(width: 8),
                  YMAsyncButton(label: '保存', loadingLabel: '保存中…', filled: true, onPressed: _save),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
