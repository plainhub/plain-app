import Foundation

@main
struct DirectoryAccessTests {
    @MainActor
    static func main() async throws {
        let startup = TestBookmarkStore()
        startup.onList = { precondition(!Thread.isMainThread, "Loading bookmarks on the main thread") }
        try await DirectoryAccess(store: startup).restore()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let folder = root.appendingPathComponent("Library", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let file = folder.appendingPathComponent("song.mp3")
        let bytes = Data("directory access fixture".utf8)
        try bytes.write(to: file)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = TestBookmarkStore()
        var access: DirectoryAccess? = try await restored(store)
        _ = try access!.add(folder)
        _ = try access!.add(folder)
        precondition(paths(access!) == [folder.resolvingSymlinksInPath().path])
        precondition(!access!.hasUnavailableDirectories())
        let actualBytes = try Data(contentsOf: file)
        precondition(actualBytes == bytes)
        let rootEntries = try FileManager.default.contentsOfDirectory(atPath: root.path)
        precondition(rootEntries == ["Library"])
        access = nil
        access = try await restored(store)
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
        try await retainsInsertionOrder()
        try await restoresGrantsAndRemovesAccess()
        try await refreshesMovedGrantById()
        try await restoreCanReadLiveVolumesWhileLoadingSavedGrants()
        print("Directory access tests passed")
    }

    private static func paths(_ access: DirectoryAccess) -> [String] {
        access.directories().map(\.path)
    }

    private static func restored(_ store: TestBookmarkStore) async throws -> DirectoryAccess {
        let access = DirectoryAccess(store: store)
        try await access.restore()
        return access
    }

    private static func restoreCanReadLiveVolumesWhileLoadingSavedGrants() async throws {
        let store = TestBookmarkStore()
        let access = DirectoryAccess(store: store)
        var readLiveVolumes = false
        store.onList = { [weak access] in
            precondition(access?.directories().isEmpty == true)
            readLiveVolumes = true
        }
        try await access.restore()
        precondition(readLiveVolumes)
    }

    private static func retainsInsertionOrder() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let access = try await restored(TestBookmarkStore())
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

    private static func restoresGrantsAndRemovesAccess() async throws {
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
        var access: DirectoryAccess? = try await restored(store)
        for folder in folders { _ = try access!.add(folder) }
        precondition(paths(access!) == expected)
        let bookmarkId = access!.directories()[1].bookmarkId

        _ = try access!.add(folders[1])
        precondition(paths(access!) == expected)
        precondition(access!.directories()[1].bookmarkId == bookmarkId)
        precondition(access!.directories()[1].name == "Photos")
        access = nil

        access = try await restored(store)
        precondition(paths(access!) == expected)
        precondition(access!.directories()[1].bookmarkId == bookmarkId)
        try access!.remove(path: expected[1])
        try access!.remove(path: expected[1])
        precondition(paths(access!) == [expected[0], expected[2]])
        let keptBytes = try Data(contentsOf: keptFile)
        precondition(keptBytes == bytes)
        access = nil

        let reopened = try await restored(store)
        precondition(paths(reopened) == [expected[0], expected[2]])
        _ = try reopened.add(folders[1])
        precondition(paths(reopened) == [expected[0], expected[2], expected[1]])
        precondition(reopened.directories()[2].bookmarkId != bookmarkId)
    }

    private static func refreshesMovedGrantById() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }
        let store = TestBookmarkStore()
        let bookmark = try folder.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
        let entry = store.save(id: nil, path: folder.path + "-previous", bookmark: bookmark)

        let access = try await restored(store)
        let path = folder.resolvingSymlinksInPath().path
        precondition(paths(access) == [path])
        precondition(access.directories()[0].bookmarkId == entry.id)
        precondition(store.list().map(\.id) == [entry.id])
        precondition(store.list()[0].path == path)
    }
}

private final class TestBookmarkStore: DirectoryBookmarkStore {
    private var entries: [DirectoryBookmark] = []
    var onList: (() -> Void)?

    func list() -> [DirectoryBookmark] {
        onList?()
        return entries
    }

    func save(id: String?, path: String, bookmark: Data) -> DirectoryBookmark {
        if let index = entries.firstIndex(where: { id == nil ? $0.path == path : $0.id == id }) {
            let current = entries[index]
            let updated = DirectoryBookmark(id: current.id, path: path, bookmark: bookmark)
            entries[index] = updated
            return updated
        }
        let entry = DirectoryBookmark(id: UUID().uuidString, path: path, bookmark: bookmark)
        entries.append(entry)
        return entry
    }

    func remove(id: String) {
        entries.removeAll { $0.id == id }
    }
}
