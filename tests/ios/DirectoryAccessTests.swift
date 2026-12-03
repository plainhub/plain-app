import Foundation

@main
struct DirectoryAccessTests {
    static func main() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let folder = root.appendingPathComponent("Library", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let file = folder.appendingPathComponent("song.mp3")
        let bytes = Data("directory access fixture".utf8)
        try bytes.write(to: file)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = TestBookmarkStore()
        var access: DirectoryAccess? = try restored(store)
        _ = try access!.add(folder)
        _ = try access!.add(folder)
        precondition(paths(access!) == [folder.resolvingSymlinksInPath().path])
        precondition(!access!.hasUnavailableDirectories())
        let actualBytes = try Data(contentsOf: file)
        precondition(actualBytes == bytes)
        let rootEntries = try FileManager.default.contentsOfDirectory(atPath: root.path)
        precondition(rootEntries == ["Library"])
        access = nil
        access = try restored(store)
        precondition(paths(access!) == [folder.resolvingSymlinksInPath().path])
        precondition(!access!.hasUnavailableDirectories())
        let restoredBytes = try Data(contentsOf: file)
        precondition(restoredBytes == bytes)
        do {
            _ = try access!.add(file)
            preconditionFailure("A regular file must not become an authorized directory")
        } catch {}
        try FileManager.default.removeItem(at: folder)
        precondition(access!.directories().isEmpty)
        precondition(access!.hasUnavailableDirectories())
        try retainsInsertionOrder()
        try restoresRenamedGrantsAndRemovesAccess()
        try refreshesMovedGrantById()
        print("Directory access tests passed")
    }

    private static func paths(_ access: DirectoryAccess) -> [String] {
        access.directories().map(\.path)
    }

    private static func restored(_ store: TestBookmarkStore) throws -> DirectoryAccess {
        let access = DirectoryAccess(store: store)
        try access.restore()
        return access
    }

    private static func retainsInsertionOrder() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let access = try restored(TestBookmarkStore())
        let folders = try ["Zulu", "Alpha", "Bravo", "Tango"].map { name in
            let folder = root.appendingPathComponent(name, isDirectory: true)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            return try access.add(folder)
        }
        let expected = folders.map(\.path)
        for _ in 0..<48 {
            guard paths(access) == expected else {
                print("FAIL: directory order differed from the order selected in the picker")
                exit(1)
            }
        }
    }

    private static func restoresRenamedGrantsAndRemovesAccess() throws {
        let manager = FileManager.default
        let root = manager.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        defer { try? manager.removeItem(at: root) }
        let folders = try ["Reports", "Photos", "Downloads"].map { name in
            let folder = root.appendingPathComponent(name, isDirectory: true)
            try manager.createDirectory(at: folder, withIntermediateDirectories: true)
            return folder.resolvingSymlinksInPath()
        }
        let keptFile = folders[1].appendingPathComponent("fixture.txt")
        let bytes = Data("Keep the original file".utf8)
        try bytes.write(to: keptFile)
        let expected = folders.map(\.path)
        let store = TestBookmarkStore()
        var access: DirectoryAccess? = try restored(store)
        for folder in folders { _ = try access!.add(folder) }
        precondition(paths(access!) == expected)
        precondition(access!.directories().allSatisfy { $0.alias == nil })

        try access!.rename(path: expected[1], alias: "  Vacation  ")
        _ = try access!.add(folders[1])
        precondition(paths(access!) == expected)
        precondition(access!.directories()[1].alias == "Vacation")
        precondition(access!.directories()[1].name == "Photos")
        access = nil

        access = try restored(store)
        precondition(paths(access!) == expected)
        precondition(access!.directories()[1].alias == "Vacation")
        try access!.remove(path: expected[1])
        try access!.remove(path: expected[1])
        precondition(paths(access!) == [expected[0], expected[2]])
        let keptBytes = try Data(contentsOf: keptFile)
        precondition(keptBytes == bytes)
        access = nil

        let reopened = try restored(store)
        precondition(paths(reopened) == [expected[0], expected[2]])
        _ = try reopened.add(folders[1])
        precondition(paths(reopened) == [expected[0], expected[2], expected[1]])
        precondition(reopened.directories()[2].alias == nil)
    }

    private static func refreshesMovedGrantById() throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }
        let store = TestBookmarkStore()
        let bookmark = try folder.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
        let entry = store.save(id: nil, path: folder.path + "-previous", bookmark: bookmark)
        _ = try store.rename(id: entry.id, alias: "Library")

        let access = try restored(store)
        let path = folder.resolvingSymlinksInPath().path
        precondition(paths(access) == [path])
        precondition(access.directories()[0].alias == "Library")
        precondition(store.list().map(\.id) == [entry.id])
        precondition(store.list()[0].path == path)
    }
}

private final class TestBookmarkStore: DirectoryBookmarkStore {
    private var entries: [DirectoryBookmark] = []

    func list() -> [DirectoryBookmark] { entries }

    func save(id: String?, path: String, bookmark: Data) -> DirectoryBookmark {
        if let index = entries.firstIndex(where: { id == nil ? $0.path == path : $0.id == id }) {
            let current = entries[index]
            let updated = DirectoryBookmark(id: current.id, path: path, alias: current.alias, bookmark: bookmark)
            entries[index] = updated
            return updated
        }
        let entry = DirectoryBookmark(id: UUID().uuidString, path: path, alias: "", bookmark: bookmark)
        entries.append(entry)
        return entry
    }

    func rename(id: String, alias: String) throws -> String {
        guard let index = entries.firstIndex(where: { $0.id == id }) else { throw CocoaError(.fileNoSuchFile) }
        let current = entries[index]
        entries[index] = DirectoryBookmark(id: id, path: current.path, alias: alias, bookmark: current.bookmark)
        return alias
    }

    func remove(id: String) {
        entries.removeAll { $0.id == id }
    }
}
