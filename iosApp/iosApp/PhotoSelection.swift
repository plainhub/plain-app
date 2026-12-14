import Foundation

func copyPickedPhotos(_ providers: [NSItemProvider], completion: @escaping ([String], Error?) -> Void) {
    let group = DispatchGroup()
    var collected: [String] = []
    var firstError: Error?
    for provider in providers {
        let identifiers = provider.registeredTypeIdentifiers
        let typeID = identifiers.first(where: { $0.hasPrefix("public.image") || $0.hasPrefix("public.movie") || $0.hasPrefix("public.audio") }) ?? identifiers.first ?? "public.data"
        group.enter()
        provider.loadFileRepresentation(forTypeIdentifier: typeID) { url, error in
            let result = Result { () -> String in
                guard let url else { throw error ?? CocoaError(.fileReadUnknown) }
                let name = "\(UUID().uuidString)_\(url.lastPathComponent)"
                let copy = FileManager.default.temporaryDirectory.appendingPathComponent(name)
                try FileManager.default.copyItem(at: url, to: copy)
                return copy.absoluteString
            }
            DispatchQueue.main.async {
                switch result {
                case .success(let path): collected.append(path)
                case .failure(let error): firstError = firstError ?? error
                }
                group.leave()
            }
        }
    }
    group.notify(queue: .main) {
        completion(collected, firstError)
    }
}
