import Foundation
import Combine

@MainActor
final class ModuleSearchHistoryStore: ObservableObject {
    @Published private(set) var entries: [String]
    private let defaults: UserDefaults
    private let key: String

    init(module: String, defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let storageKey = "stv.searchHistory.\(module)"
        key = storageKey
        var seen = Set<String>()
        entries = Array((defaults.stringArray(forKey: storageKey) ?? [])
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty && seen.insert($0).inserted }.prefix(20))
    }

    func add(_ query: String) {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { return }
        update(Array(([term] + entries.filter { $0 != term }).prefix(20)))
    }

    func remove(_ query: String) {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        update(entries.filter { $0 != term })
    }

    func clear() { update([]) }

    private func update(_ next: [String]) {
        guard next != entries else { return }
        entries = next
        defaults.set(next, forKey: key)
    }
}
