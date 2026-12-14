import SwiftUI
import PlainShared
import UIKit

final class ShareController: NSObject, IosShareController {
    private var documentInteractionController: UIDocumentInteractionController?

    func shareText(text: String) {
        DispatchQueue.main.async {
            guard let rootVC = UIApplication.shared.topViewController() else { return }
            let activityVC = UIActivityViewController(activityItems: [text], applicationActivities: nil)
            self.present(activityVC, from: rootVC)
        }
    }

    func shareFiles(paths: [String]) {
        DispatchQueue.main.async {
            let urls = paths.compactMap { self.resolveFileURL($0) }
            if urls.isEmpty { return }
            guard let rootVC = UIApplication.shared.topViewController() else { return }
            let activityVC = UIActivityViewController(activityItems: urls, applicationActivities: nil)
            self.present(activityVC, from: rootVC)
        }
    }

    func openFileExternal(path: String) {
        DispatchQueue.main.async {
            guard let url = self.resolveFileURL(path) else { return }
            let controller = UIDocumentInteractionController(url: url)
            controller.delegate = self
            controller.presentPreview(animated: true)
            self.documentInteractionController = controller
        }
    }

    // MARK: - Helpers

    private func resolveFileURL(_ path: String) -> URL? {
        if path.hasPrefix("http://") || path.hasPrefix("https://") || path.hasPrefix("file://") {
            return URL(string: path)
        }
        return URL(fileURLWithPath: path)
    }

    private func present(_ controller: UIActivityViewController, from rootVC: UIViewController) {
        if let popover = controller.popoverPresentationController {
            popover.sourceView = rootVC.view
            popover.sourceRect = CGRect(
                x: rootVC.view.bounds.midX,
                y: rootVC.view.bounds.midY,
                width: 0,
                height: 0
            )
            popover.permittedArrowDirections = []
        }
        rootVC.present(controller, animated: true)
    }
}

extension ShareController: UIDocumentInteractionControllerDelegate {
    func documentInteractionControllerViewControllerForPreview(
        _ controller: UIDocumentInteractionController
    ) -> UIViewController {
        return UIApplication.shared.topViewController() ?? UIViewController()
    }
}
