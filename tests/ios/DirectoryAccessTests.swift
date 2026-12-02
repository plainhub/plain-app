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
        let suite = "directory-access-test-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        var access: DirectoryAccess? = DirectoryAccess(defaults: defaults)
        _ = try access!.add(folder)
        _ = try access!.add(folder)
        precondition(paths(access!) == [folder.resolvingSymlinksInPath().path])
        precondition(!access!.hasUnavailableDirectories())
        let actualBytes = try Data(contentsOf: file)
        precondition(actualBytes == bytes)
        let rootEntries = try FileManager.default.contentsOfDirectory(atPath: root.path)
        precondition(rootEntries == ["Library"])
        access = nil
        access = DirectoryAccess(defaults: defaults)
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
        try renamesAndRemovesLegacyGrants()
        print("Directory access tests passed")
    }

    private static func paths(_ access: DirectoryAccess) -> [String] {
        access.directories().map(\.path)
    }

    private static func retainsInsertionOrder() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let suite = "directory-order-test-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: root)
        }
        let access = DirectoryAccess(defaults: defaults)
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

    private static func renamesAndRemovesLegacyGrants() throws {
        let manager = FileManager.default
        let root = manager.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let suite = "directory-grants-test-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer {
            defaults.removePersistentDomain(forName: suite)
            try? manager.removeItem(at: root)
        }
        let folders = try ["Reports", "Photos", "Downloads"].map { name in
            let folder = root.appendingPathComponent(name, isDirectory: true)
            try manager.createDirectory(at: folder, withIntermediateDirectories: true)
            return folder.resolvingSymlinksInPath()
        }
        let oldBookmarks = try folders.map {
            try $0.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
        }
        defaults.set(oldBookmarks + [oldBookmarks[1]], forKey: "folder_bookmarks")
        let keptFile = folders[1].appendingPathComponent("fixture.txt")
        let bytes = Data("Keep the original file".utf8)
        try bytes.write(to: keptFile)
        let expected = folders.map(\.path)
        var access: DirectoryAccess? = DirectoryAccess(defaults: defaults)
        precondition(paths(access!) == expected)
        precondition(access!.directories().allSatisfy { $0.alias == nil })

        try access!.rename(path: expected[1], alias: "  Vacation  ")
        _ = try access!.add(folders[1])
        precondition(paths(access!) == expected)
        precondition(access!.directories()[1].alias == "Vacation")
        precondition(access!.directories()[1].name == "Photos")
        access = nil

        access = DirectoryAccess(defaults: defaults)
        precondition(paths(access!) == expected)
        precondition(access!.directories()[1].alias == "Vacation")
        try access!.remove(path: expected[1])
        try access!.remove(path: expected[1])
        precondition(paths(access!) == [expected[0], expected[2]])
        let keptBytes = try Data(contentsOf: keptFile)
        precondition(keptBytes == bytes)
        access = nil

        let restored = DirectoryAccess(defaults: defaults)
        precondition(paths(restored) == [expected[0], expected[2]])
        _ = try restored.add(folders[1])
        precondition(paths(restored) == [expected[0], expected[2], expected[1]])
        precondition(restored.directories()[2].alias == nil)
    }
}
