import SwiftUI

struct ModuleSearchHistorySection: View {
    @ObservedObject var store: ModuleSearchHistoryStore
    var textColor: Color = STVTheme.text
    var secondaryColor: Color = STVTheme.secondary
    var chipColor: Color = STVTheme.glass
    let pick: (String) -> Void
    @State private var editing = false

    var body: some View {
        if !store.entries.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("搜索历史").font(.system(size: 18, weight: .bold)).foregroundStyle(textColor)
                    Spacer()
                    if editing {
                        Button("清空") { store.clear(); editing = false }
                            .accessibilityIdentifier("searchHistory.clear")
                    }
                    Button(editing ? "完成" : "编辑") { editing.toggle() }
                        .accessibilityIdentifier("searchHistory.edit")
                }
                .font(.system(size: 14)).foregroundStyle(secondaryColor).buttonStyle(.plain)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(store.entries, id: \.self) { term in
                            Button {
                                if editing { store.remove(term) } else { pick(term) }
                            } label: {
                                HStack(spacing: 6) {
                                    Text(term).lineLimit(1)
                                    if editing { Image(systemName: "xmark.circle.fill").foregroundStyle(secondaryColor) }
                                }
                                .font(.system(size: 14)).foregroundStyle(textColor)
                                .padding(.horizontal, 14).frame(minHeight: 40)
                                .background(chipColor, in: Capsule())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("\(editing ? "删除" : "搜索") \(term)")
                        }
                    }
                }
            }
            .accessibilityIdentifier("searchHistory.section")
        }
    }
}
