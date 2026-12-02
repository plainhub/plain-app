import Foundation

final class DirectoryAccess {
    private struct SavedGrant: Codable {
        let bookmark: Data
        var alias: String?
    }

    private struct Grant {
        var saved: SavedGrant
        let url: URL?
        let scoped: Bool

        var path: String? { url?.resolvingSymlinksInPath().path }
    }

    private let defaults: UserDefaults
    private let key = "folder_bookmarks"
    private let lock = NSLock()
    private var grants: [Grant] = []

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let saved: [SavedGrant]
        if let data = defaults.data(forKey: key) {
            do {
                saved = try PropertyListDecoder().decode([SavedGrant].self, from: data)
            } catch {
                NSLog("Directory grants could not be decoded: %@", error.localizedDescription)
                return
            }
        } else {
            saved = (defaults.array(forKey: key) as? [Data] ?? []).map { SavedGrant(bookmark: $0, alias: nil) }
        }
        for entry in saved {
            do {
                var stale = false
                let url = try URL(resolvingBookmarkData: entry.bookmark, options: [], relativeTo: nil, bookmarkDataIsStale: &stale)
                let scoped = url.startAccessingSecurityScopedResource()
                do {
                    let bookmark = stale ? try url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil) : entry.bookmark
                    grants.append(Grant(saved: SavedGrant(bookmark: bookmark, alias: entry.alias), url: url, scoped: scoped))
                } catch {
                    if scoped { url.stopAccessingSecurityScopedResource() }
                    throw error
                }
            } catch {
                grants.append(Grant(saved: entry, url: nil, scoped: false))
                NSLog("Directory access restore failed: %@", error.localizedDescription)
            }
        }
        if !saved.isEmpty {
            do {
                try save(grants)
            } catch {
                NSLog("Directory grants could not be saved: %@", error.localizedDescription)
            }
        }
    }

    deinit {
        for grant in grants where grant.scoped { grant.url?.stopAccessingSecurityScopedResource() }
    }

    func add(_ url: URL) throws -> URL {
        let scoped = url.startAccessingSecurityScopedResource()
        do {
            let resolvedURL = url.resolvingSymlinksInPath()
            let appHome = URL(fileURLWithPath: NSHomeDirectory()).resolvingSymlinksInPath().path
            guard resolvedURL.path != appHome && !resolvedURL.path.hasPrefix(appHome + "/") else {
                throw CocoaError(.fileReadNoPermission)
            }
            let values = try url.resourceValues(forKeys: [.isDirectoryKey])
            guard values.isDirectory == true else { throw CocoaError(.fileReadUnsupportedScheme) }
            guard FileManager.default.isReadableFile(atPath: url.path) else { throw CocoaError(.fileReadNoPermission) }
            let bookmark = try url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
            lock.lock()
            defer { lock.unlock() }
            var updated = grants
            if let index = grants.firstIndex(where: { $0.path == resolvedURL.path }) {
                let previous = grants[index]
                updated[index] = Grant(
                    saved: SavedGrant(bookmark: bookmark, alias: previous.saved.alias),
                    url: url,
                    scoped: scoped
                )
                try save(updated)
                if previous.scoped { previous.url?.stopAccessingSecurityScopedResource() }
            } else {
                updated.append(Grant(saved: SavedGrant(bookmark: bookmark, alias: nil), url: url, scoped: scoped))
                try save(updated)
            }
            return resolvedURL
        } catch {
            if scoped { url.stopAccessingSecurityScopedResource() }
            throw error
        }
    }

    func rename(path: String, alias: String) throws {
        let name = alias.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { throw CocoaError(.fileWriteInvalidFileName) }
        lock.lock()
        defer { lock.unlock() }
        guard let index = grants.firstIndex(where: { $0.path == path }) else { throw CocoaError(.fileNoSuchFile) }
        var updated = grants
        updated[index].saved.alias = name
        try save(updated)
    }

    func remove(path: String) throws {
        lock.lock()
        defer { lock.unlock() }
        var removed: [Grant] = []
        let updated = grants.filter { grant in
            guard grant.path == path else { return true }
            removed.append(grant)
            return false
        }
        guard !removed.isEmpty else { return }
        try save(updated)
        for grant in removed where grant.scoped { grant.url?.stopAccessingSecurityScopedResource() }
    }

    func hasUnavailableDirectories() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return grants.contains { grant in
            guard let url = grant.url else { return true }
            return !isReadableDirectory(url)
        }
    }

    func directories() -> [(path: String, name: String, alias: String?)] {
        lock.lock()
        defer { lock.unlock() }
        var seen: Set<String> = []
        return grants.compactMap { grant in
            guard let url = grant.url, isReadableDirectory(url) else { return nil }
            let path = url.resolvingSymlinksInPath().path
            guard seen.insert(path).inserted else { return nil }
            return (path, FileManager.default.displayName(atPath: url.path), grant.saved.alias)
        }
    }

    private func save(_ updated: [Grant]) throws {
        let data = try PropertyListEncoder().encode(updated.map(\.saved))
        defaults.set(data, forKey: key)
        grants = updated
    }

    private func isReadableDirectory(_ url: URL) -> Bool {
        var directory: ObjCBool = false
        return FileManager.default.fileExists(atPath: url.path, isDirectory: &directory) &&
            directory.boolValue && FileManager.default.isReadableFile(atPath: url.path)
    }
}
