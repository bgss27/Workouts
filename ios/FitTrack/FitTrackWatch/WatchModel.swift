import Foundation
import WatchConnectivity

/// Watch side of the link to the phone: receives `WatchState`, sends
/// `WatchCommand`s.
final class WatchModel: NSObject, ObservableObject, WCSessionDelegate {
    @Published var state = WatchState()
    /// The phone can't be reached right now (out of range, app not running).
    @Published var phoneUnreachable = false

    override init() {
        super.init()
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    func send(_ command: WatchCommand) {
        let session = WCSession.default
        guard session.activationState == .activated, session.isReachable else {
            phoneUnreachable = true
            return
        }
        phoneUnreachable = false
        session.sendMessage(command.payload, replyHandler: nil) { [weak self] _ in
            DispatchQueue.main.async { self?.phoneUnreachable = true }
        }
    }

    private func apply(_ payload: [String: Any]) {
        guard let next = WatchState(payload: payload) else { return }
        DispatchQueue.main.async {
            self.state = next
            self.phoneUnreachable = false
        }
    }

    // MARK: - WCSessionDelegate

    func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        // Pick up whatever the phone last published while this app was closed.
        if activationState == .activated { apply(session.receivedApplicationContext) }
    }

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        apply(applicationContext)
    }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        apply(message)
    }

    func sessionReachabilityDidChange(_ session: WCSession) {
        DispatchQueue.main.async { if session.isReachable { self.phoneUnreachable = false } }
    }
}
