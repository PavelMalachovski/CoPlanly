import Shared
import UIKit

/// The app's one window (MON-24 phase 3), in the scene life cycle iOS asks apps to adopt: the
/// window belongs to its scene, and its root is the shared code's native shell (`IosApp`), which
/// `AppDelegate` has started before any scene connects.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        window.rootViewController = IosApp.shared.rootViewController()
        window.makeKeyAndVisible()
        self.window = window
        // A link the app was launched with arrives here rather than in `openURLContexts`.
        open(connectionOptions.urlContexts)
    }

    /// A link opened while the app runs.
    func scene(_ scene: UIScene, openURLContexts URLContexts: Set<UIOpenURLContext>) {
        open(URLContexts)
    }

    /// The cover over the window while the app is in the background, or nil.
    private var privacyCover: UIView?

    /// Covers the window before iOS takes the snapshot the app switcher shows and keeps (security
    /// audit, December 2026): the last screen may be a child's medical details or the chat, as
    /// Android blanks its recents thumbnail. On entering the background, not on resigning active,
    /// so an alert or Control Center over the running app does not hide it. Screenshots stay
    /// allowed, as on Android.
    func sceneDidEnterBackground(_ scene: UIScene) {
        guard let window, privacyCover == nil else { return }
        let cover = UIView(frame: window.bounds)
        cover.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        cover.backgroundColor = .systemBackground
        cover.isAccessibilityElement = false
        window.addSubview(cover)
        privacyCover = cover
    }

    /// Takes the cover away as the app comes back.
    func sceneWillEnterForeground(_ scene: UIScene) {
        privacyCover?.removeFromSuperview()
        privacyCover = nil
    }

    /// Hands each URL to Google's sign-in first, which its sheet returns through
    /// (`GoogleSignInBridge`), and to the app's own `coplanly://` links (`IosApp.openUrl`) when
    /// Google did not take it.
    private func open(_ contexts: Set<UIOpenURLContext>) {
        for context in contexts {
            if GoogleSignInBridge.handle(context.url) { continue }
            _ = IosApp.shared.openUrl(url: context.url.absoluteString)
        }
    }
}
