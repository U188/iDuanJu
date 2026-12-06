import SwiftUI
import AVFoundation
import MediaPlayer

struct PluginAudiobookHomeView: View {
    @ObservedObject private var library = PluginAudiobookStore.shared
    @State private var pluginID: String?
    @State private var plugins: [InstalledPlugin] = []
    @State private var items: [PluginAudiobookItem] = []
    @State private var categories: [[String: Any]] = []
    @State private var selected: PluginAudiobookItem?
    @State private var chapters: [PluginAudiobookChapter] = []
    @State private var player: AVPlayer?
    @State private var error: String?
    @State private var loading = false
    @State private var showSearch = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 10) {
                    Image(systemName: "headphones").font(.system(size: 24, weight: .bold)).foregroundStyle(STVTheme.accent)
                    Text("听书").dsFont(24, .heavy, relativeTo: .title2)
                    Spacer()
                    Button { showSearch = true } label: { Image(systemName: "magnifyingglass").foregroundStyle(STVTheme.text) }
                        .accessibilityLabel("搜索听书")
                    if plugins.count > 1 {
                        Menu {
                            ForEach(plugins) { p in
                                Button(p.manifest.name) { pluginID = p.id; Task { await loadHome() } }
                            }
                        } label: { CapsuleLabel(title: plugins.first { $0.id == pluginID }?.manifest.name ?? "选择插件", trailingIcon: "chevron.down") }
                    }
                }
                if !categories.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Array(categories.enumerated()), id: \.offset) { _, category in
                                Text(PluginOut.s(category["name"], max: 60)).buttonStyle(ToneChipStyle(on: false, small: true))
                            }
                        }
                    }
                }
                if let error { Text(error).foregroundStyle(STVTheme.accentWarm).font(.footnote) }
                if loading { ProgressView().tint(STVTheme.accent) }
                LazyVStack(spacing: 10) {
                    ForEach(items) { item in
                        Button { Task { await open(item) } } label: {
                            HStack(spacing: 12) {
                                PluginAudiobookCover(item.cover).frame(width: 58, height: 58)
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(item.title).dsFont(15, .semibold).foregroundStyle(STVTheme.text).lineLimit(1)
                                    Text([item.author, item.narrator].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.caption).foregroundStyle(STVTheme.secondary).lineLimit(1)
                                    Text("\(item.chapterCount) 章").font(.caption2).foregroundStyle(STVTheme.tertiary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(STVTheme.tertiary)
                            }
                            .padding(12).background(STVTheme.glass, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                        }.buttonStyle(.plain)
                    }
                }
                if let selected {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(selected.title).dsFont(18, .bold).foregroundStyle(STVTheme.text)
                        ForEach(chapters) { chapter in
                            Button { Task { await play(chapter) } } label: {
                                HStack { Text(chapter.title).foregroundStyle(STVTheme.text); Spacer(); Image(systemName: "play.fill").foregroundStyle(STVTheme.accent) }
                                    .padding(.vertical, 8)
                            }.buttonStyle(.plain)
                        }
                    }
                    .padding(14).background(STVTheme.glass, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 18)
        }
        .background(STVTheme.bg.ignoresSafeArea())
        .task { await loadHome() }
        .sheet(isPresented: $showSearch) {
            PluginAudiobookSearchView(pluginID: pluginID, pluginName: plugins.first { $0.id == pluginID }?.manifest.name ?? "当前听书源") { item in
                Task { await open(item) }
            }
        }
        .onDisappear { player?.pause(); player = nil; AppAudioArbiter.shared.release(.audiobook) }
    }

    private func loadHome() async {
        plugins = PluginStore.audiobookPlugins()
        if pluginID == nil { pluginID = plugins.first?.id }
        guard let pluginID else { return }
        loading = true; error = nil
        do {
            let result = try await JSAudiobookProvider(pluginID: pluginID).home()
            items = result.items; categories = result.categories
        } catch { self.error = error.localizedDescription }
        loading = false
    }

    private func open(_ item: PluginAudiobookItem) async {
        guard let pluginID else { return }
        do {
            let result = try await JSAudiobookProvider(pluginID: pluginID).detail(id: item.id)
            selected = result.book; chapters = result.chapters
            if chapters.isEmpty { chapters = try await JSAudiobookProvider(pluginID: pluginID).chapters(bookID: item.id, page: 1).chapters }
        } catch { self.error = error.localizedDescription }
    }

    private func play(_ chapter: PluginAudiobookChapter) async {
        guard let pluginID, let selected else { return }
        do {
            let audio = try await JSAudiobookProvider(pluginID: pluginID).play(bookID: selected.id, chapterID: chapter.id)
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
            try? AVAudioSession.sharedInstance().setActive(true)
            var options: [String: Any] = [:]
            if !audio.headers.isEmpty { options["AVURLAssetHTTPHeaderFieldsKey"] = audio.headers }
            let asset = AVURLAsset(url: URL(string: audio.url)!, options: options)
            let item = AVPlayerItem(asset: asset)
            AppAudioArbiter.shared.claim(.audiobook)
            player?.pause(); player = AVPlayer(playerItem: item); player?.play()
            library.markListened(bookKey: selected.pluginID + ":" + selected.id, chapterID: chapter.id)
        } catch { self.error = error.localizedDescription }
    }
}

private struct PluginAudiobookSearchView: View {
    let pluginID: String?
    let pluginName: String
    let select: (PluginAudiobookItem) -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var history = ModuleSearchHistoryStore(module: "audiobook")
    @State private var query = ""
    @State private var submitted = ""
    @State private var items: [PluginAudiobookItem] = []
    @State private var loading = false
    @State private var error: String?
    @State private var hasMore = false
    @State private var nextPage = 1
    @State private var generation = 0
    @State private var request: Task<Void, Never>?
    @FocusState private var focused: Bool

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack {
                        TextField("搜索书名、作者或主播", text: $query)
                            .focused($focused).submitLabel(.search).onSubmit(submit)
                            .accessibilityIdentifier("audiobook.search.field")
                        if !query.isEmpty {
                            Button { query = ""; resetResults() } label: { Image(systemName: "xmark.circle.fill") }
                                .accessibilityLabel("清除")
                        }
                        Button("搜索", action: submit).disabled(query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                    .padding(12).background(STVTheme.glass, in: Capsule())
                    Text(pluginName).font(.footnote).foregroundStyle(STVTheme.secondary)
                    if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        ModuleSearchHistorySection(store: history) { term in query = term; submit() }
                    }
                    if pluginID == nil {
                        Text("暂无已启用的听书源，请先安装听书插件。").foregroundStyle(STVTheme.secondary)
                    } else if !submitted.isEmpty {
                        LazyVStack(spacing: 12) {
                            ForEach(items) { item in
                                Button { select(item); dismiss() } label: {
                                    HStack(spacing: 12) {
                                        PluginAudiobookCover(item.cover).frame(width: 54, height: 54)
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(item.title).foregroundStyle(STVTheme.text).lineLimit(2)
                                            Text([item.author, item.narrator].filter { !$0.isEmpty }.joined(separator: " · "))
                                                .font(.caption).foregroundStyle(STVTheme.secondary).lineLimit(1)
                                        }
                                        Spacer()
                                    }
                                }.buttonStyle(.plain)
                            }
                        }
                        if loading { ProgressView().tint(STVTheme.accent) }
                        else if let error {
                            Text(error).font(.footnote).foregroundStyle(STVTheme.accentWarm)
                            Button("重试", action: loadMore)
                        } else if items.isEmpty {
                            Text("没有找到相关书籍").foregroundStyle(STVTheme.secondary)
                        }
                        if hasMore && !loading && error == nil { Button("加载更多", action: loadMore) }
                    }
                }
                .padding(16)
            }
            .background(STVTheme.bg.ignoresSafeArea())
            .navigationTitle("搜索听书").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("关闭") { dismiss() } } }
            .compatOnChange(of: query) { value in
                if value.trimmingCharacters(in: .whitespacesAndNewlines) != submitted { resetResults() }
            }
            .onDisappear { request?.cancel(); generation += 1 }
        }
    }

    private func resetResults() {
        generation += 1
        request?.cancel()
        request = nil
        submitted = ""
        items = []
        loading = false
        error = nil
        hasMore = false
        nextPage = 1
    }

    private func submit() {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { return }
        history.add(term)
        resetResults()
        query = term
        submitted = term
        focused = false
        loadMore()
    }

    private func loadMore() {
        guard let pluginID, !submitted.isEmpty, !loading else { return }
        guard PluginStore.audiobookPlugins().contains(where: { $0.id == pluginID && $0.manifest.capabilities.contains("search") }) else {
            error = "当前听书源不支持搜索或已停用"
            return
        }
        let token = generation
        let term = submitted
        let page = nextPage
        loading = true
        error = nil
        request = Task { @MainActor in
            defer { if token == generation { loading = false } }
            do {
                let result = try await JSAudiobookProvider(pluginID: pluginID).search(term, page: page)
                guard !Task.isCancelled, token == generation else { return }
                let known = Set(items.map(\.id))
                let fresh = result.items.filter { !known.contains($0.id) }
                items += fresh
                hasMore = result.hasMore && !fresh.isEmpty
                nextPage = page + 1
            } catch is CancellationError {
            } catch {
                guard !Task.isCancelled, token == generation else { return }
                self.error = "搜索失败，请重试"
            }
        }
    }
}

private struct PluginAudiobookCover: View {
    let url: String
    init(_ url: String) { self.url = url }
    var body: some View {
        if let parsed = PluginMedia.parse(url) {
            AsyncImage(url: parsed.url) { phase in
                switch phase { case .success(let image): image.resizable().scaledToFill(); default: Color.gray.opacity(0.2) }
            }.clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        } else { RoundedRectangle(cornerRadius: 12).fill(STVTheme.glass) }
    }
}
