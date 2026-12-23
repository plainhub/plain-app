import SwiftUI
import PlainShared
import PhotosUI
import UniformTypeIdentifiers
import UIKit

/// Bridges `PickFileEvent` / `ExportFileEvent` from Kotlin to native iOS pickers.
///
/// Kotlin calls `pickFile(tag:type:multiple:)` (via `IosPlatformRegistry.filePicker`)
/// when commonMain emits `PickFileEvent`. Depending on the type this presents:
///  - IMAGE / VIDEO / IMAGE_VIDEO → `PHPickerViewController` (system photo picker)
///  - FILE                → `UIDocumentPickerViewController` (document picker, asCopy)
///  - FOLDER              → `UIDocumentPickerViewController` (folder picker)
///
/// Picked items are copied into the app temp directory so the resulting
/// `file://` URLs are freely readable by Kotlin's `queryPickedFileInfo` /
/// `importChatFile` without security-scope concerns. On completion Swift calls
/// `IosFilePickerCallback.onPickResult`, which sends `PickFileResultEvent`.
///
final class FilePickerController: NSObject, IosFilePicker {
    private var photoDelegate: PhotoPickerDelegate?
    private var documentDelegate: DocumentPickerDelegate?
    private let directoryAccess = DirectoryAccess(store: RustDirectoryBookmarkStore())

    private var restoring: Task<Void, Never>?

    func restoreGrantedDirectories() {
        restoring = Task { [directoryAccess] in
            do {
                try await directoryAccess.restore()
                IosPermissionCallback.shared.onPermissionResult(
                    permissionName: "WRITE_EXTERNAL_STORAGE", granted: !directoryAccess.directories().isEmpty
                )
            } catch {
                NSLog("Directory bookmarks could not be loaded: %@", error.localizedDescription)
            }
        }
    }

    func grantedDirectories() -> [GrantedDirectory] {
        directoryAccess.directories().map { GrantedDirectory(path: $0.path, name: $0.name, bookmarkId: $0.bookmarkId) }
    }

    func removeGrantedDirectory(path: String) -> String? {
        do {
            try directoryAccess.remove(path: path)
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    func hasUnavailableDirectories() -> Bool { directoryAccess.hasUnavailableDirectories() }

    func pickFile(tag: String, type: String, multiple: Bool) {
        Task { @MainActor in
            if type == "FOLDER" { await self.restoring?.value }
            guard let rootVC = UIApplication.shared.topViewController() else {
                if tag == "DIRECTORY_ACCESS" {
                    IosFilePickerCallback.shared.onPickResult(tag: tag, type: type, uris: [])
                }
                return
            }
            switch type {
            case "IMAGE", "VIDEO", "IMAGE_VIDEO":
                self.presentPhotoPicker(tag: tag, type: type, multiple: multiple, from: rootVC)
            default:
                self.presentDocumentPicker(tag: tag, type: type, multiple: multiple, from: rootVC)
            }
        }
    }

    // MARK: - Picker presentation

    private func presentPhotoPicker(tag: String, type: String, multiple: Bool, from rootVC: UIViewController) {
        var config = PHPickerConfiguration()
        switch type {
        case "IMAGE": config.filter = .images
        case "VIDEO": config.filter = .videos
        default: config.filter = .any(of: [.images, .videos])
        }
        config.selectionLimit = multiple ? 0 : 1
        let picker = PHPickerViewController(configuration: config)
        let delegate = PhotoPickerDelegate()
        delegate.onComplete = { [weak self, weak delegate] uris in
            if !uris.isEmpty {
                IosFilePickerCallback.shared.onPickResult(tag: tag, type: type, uris: uris)
            }
            if self?.photoDelegate === delegate { self?.photoDelegate = nil }
        }
        picker.delegate = delegate
        self.photoDelegate = delegate
        rootVC.present(picker, animated: true)
    }

    private func presentDocumentPicker(tag: String, type: String, multiple: Bool, from rootVC: UIViewController) {
        let folder = type == "FOLDER"
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [folder ? UTType.folder : UTType.item], asCopy: !folder)
        picker.allowsMultipleSelection = !folder && multiple
        let delegate = DocumentPickerDelegate()
        delegate.onComplete = { [weak self] uris in
            guard let self = self else { return }
            do {
                let picked = if folder {
                    try uris.map { uri in
                        guard let url = URL(string: uri) else { throw CocoaError(.fileReadUnsupportedScheme) }
                        return try self.directoryAccess.add(url).absoluteString
                    }
                } else {
                    uris
                }
                IosFilePickerCallback.shared.onPickResult(tag: tag, type: type, uris: picked)
            } catch {
                if tag == "DIRECTORY_ACCESS" {
                    IosFilePickerCallback.shared.onPickResult(tag: tag, type: type, uris: [])
                }
                IosFilePickerCallback.shared.onPickError(message: error.localizedDescription)
            }
            self.documentDelegate = nil
        }
        picker.delegate = delegate
        self.documentDelegate = delegate
        rootVC.present(picker, animated: true)
    }
}

private struct RustDirectoryBookmarkStore: DirectoryBookmarkStore {
    func list() async throws -> [DirectoryBookmark] {
        try await IosVolumeBookmarks.shared.list().map(directoryBookmark)
    }

    func save(id: String?, path: String, bookmark: Data) throws -> DirectoryBookmark {
        try directoryBookmark(IosVolumeBookmarks.shared.save(id: id, path: path, bookmark: bookmark.base64EncodedString()))
    }

    func remove(id: String) throws {
        try IosVolumeBookmarks.shared.remove(id: id)
    }

    private func directoryBookmark(_ record: VolumeBookmark) throws -> DirectoryBookmark {
        guard let bookmark = Data(base64Encoded: record.bookmark) else { throw CocoaError(.fileReadCorruptFile) }
        return DirectoryBookmark(id: record.id, path: record.path, bookmark: bookmark)
    }
}

/// PHPicker delegate. Each `PHPickerResult` is loaded via
/// `loadFileRepresentation`, which yields a temporary `file://` URL that is
/// invalidated once the completion handler returns. We copy each item into the
/// app temp directory (unique names to avoid collisions) before the handler
/// returns, then report the collected URLs once all loads finish.
private final class PhotoPickerDelegate: NSObject, PHPickerViewControllerDelegate {
    var onComplete: ([String]) -> Void = { _ in }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        if results.isEmpty {
            onComplete([])
            return
        }
        copyPickedPhotos(results.map(\.itemProvider)) { [onComplete] uris, error in
            onComplete(uris)
            if let error { IosFilePickerCallback.shared.onPickError(message: error.localizedDescription) }
        }
    }
}

private final class DocumentPickerDelegate: NSObject, UIDocumentPickerDelegate {
    var onComplete: ([String]) -> Void = { _ in }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        controller.dismiss(animated: true)
        onComplete(urls.map { $0.absoluteString })
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        controller.dismiss(animated: true)
        onComplete([])
    }
}
