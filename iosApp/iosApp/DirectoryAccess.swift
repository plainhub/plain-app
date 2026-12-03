import Foundation

struct DirectoryBookmark {
    let id: String
    let path: String
    let alias: String
    let bookmark: Data
}

protocol DirectoryBookmarkStore {
    func list() throws -> [DirectoryBookmark]
    func save(id: String?, path: String, bookmark: Data) throws -> DirectoryBookmark
    func rename(id: String, alias: String) throws -> String
    func remove(id: String) throws
}

final class DirectoryAccess {
    private struct Grant {
        let id: String
        var alias: String
        let url: URL?
        let scoped: Bool

        var path: String? { url?.resolvingSymlinksInPath().path }

        func stopAccessing() {
            if scoped { url?.stopAccessingSecurityScopedResource() }
        }
    }

    private let store: DirectoryBookmarkStore
    private let lock = NSLock()
    private var grants: [Grant] = []

    init(store: DirectoryBookmarkStore) {
        self.store = store
    }

    func restore() throws {
        lock.lock()
        defer { lock.unlock() }
        let saved = try store.list()
        let restored = saved.map { entry in
            do {
                var stale = false
                let url = try URL(resolvingBookmarkData: entry.bookmark, options: [], relativeTo: nil, bookmarkDataIsStale: &stale)
                let grant = Grant(id: entry.id, alias: entry.alias, url: url, scoped: url.startAccessingSecurityScopedResource())
                let path = url.resolvingSymlinksInPath().path
                if stale || path != entry.path {
                    do {
                        let bookmark = stale ? try makeBookmark(url) : entry.bookmark
                        _ = try store.save(id: entry.id, path: path, bookmark: bookmark)
                    } catch {
                        grant.stopAccessing()
                        throw error
                    }
                }
                return grant
            } catch {
                NSLog("Directory access restore failed: %@", error.localizedDescription)
                return Grant(id: entry.id, alias: entry.alias, url: nil, scoped: false)
            }
        }
        for grant in grants { grant.stopAccessing() }
        grants = restored
    }

    deinit {
        for grant in grants { grant.stopAccessing() }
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
            let bookmark = try makeBookmark(url)
            lock.lock()
            defer { lock.unlock() }
            let existing = grants.first { $0.path == resolvedURL.path }
            let saved = try store.save(id: existing?.id, path: resolvedURL.path, bookmark: bookmark)
            let grant = Grant(id: saved.id, alias: saved.alias, url: url, scoped: scoped)
            if let index = grants.firstIndex(where: { $0.id == saved.id }) {
                grants[index].stopAccessing()
                grants[index] = grant
            } else {
                grants.append(grant)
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
        grants[index].alias = try store.rename(id: grants[index].id, alias: name)
    }

    func remove(path: String) throws {
        lock.lock()
        defer { lock.unlock() }
        guard let index = grants.firstIndex(where: { $0.path == path }) else { return }
        try store.remove(id: grants[index].id)
        grants.remove(at: index).stopAccessing()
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
            return (path, FileManager.default.displayName(atPath: url.path), grant.alias.isEmpty ? nil : grant.alias)
        }
    }

    private func makeBookmark(_ url: URL) throws -> Data {
        try url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
    }

    private func isReadableDirectory(_ url: URL) -> Bool {
        var directory: ObjCBool = false
        return FileManager.default.fileExists(atPath: url.path, isDirectory: &directory) &&
            directory.boolValue && FileManager.default.isReadableFile(atPath: url.path)
    }
}
