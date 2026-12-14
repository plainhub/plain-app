import Foundation

private final class Provider: NSItemProvider, @unchecked Sendable {
    let file: URL?

    init(_ file: URL?) {
        self.file = file
        super.init()
    }

    required init?(coder: NSCoder) { fatalError() }

    override func loadFileRepresentation(forTypeIdentifier typeIdentifier: String,
                                         completionHandler: @escaping @Sendable (URL?, Error?) -> Void) -> Progress {
        completionHandler(file, file == nil ? CocoaError(.fileReadUnknown) : nil)
        return Progress()
    }
}

@main
struct PhotoSelectionTests {
    static func main() async throws {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let bytes = Data("photo".utf8)
        try bytes.write(to: file)
        defer { try? FileManager.default.removeItem(at: file) }
        let missing = Provider(file.appendingPathExtension("missing"))
        for providers in [[Provider(file)], [Provider(file), Provider(nil)], [Provider(file), missing], [missing]] {
            let (paths, error) = await withCheckedContinuation { continuation in
                copyPickedPhotos(providers) { continuation.resume(returning: ($0, $1)) }
            }
            let successes = providers.filter { $0.file == file }.count
            precondition(paths.count == successes)
            precondition((error != nil) == (successes < providers.count))
            if paths.isEmpty { continue }
            let copy = URL(string: paths[0])!
            let data = try Data(contentsOf: copy)
            try FileManager.default.removeItem(at: copy)
            precondition(data == bytes)
        }
    }
}
