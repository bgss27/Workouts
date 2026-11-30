import Combine
import Foundation
import WatchConnectivity

/// Phone side of the Apple Watch companion. Pushes the active workout's
/// state to the watch and publishes the watch's commands for the workout
/// screen. A silent no-op when no watch is paired or the watch app isn't
/// installed. Mirrors Android's `WearLink`.
final class WatchLink: NSObject, WCSessionDelegate {
    static let shared = WatchLink()

    /// Commands from the watch, delivered on the main thread.
    let commands = PassthroughSubject<WatchCommand, Never>()

    private var lastSent: WatchState?
    private var pendingState: WatchState?

    func activate() {
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    /// Latest-wins: application context survives the watch app being closed,
    /// and a direct message makes the update immediate when it is open.
    func push(_ state: WatchState) {
        guard WCSession.isSupported() else { return }
        let session = WCSession.default
        guard session.activationState == .activated else { pendingState = state; return }
        guard session.isPaired, session.isWatchAppInstalled else { return }
        guard state != lastSent else { return }
        lastSent = state
        let payload = state.payload
        try? session.updateApplicationContext(payload)
        if session.isReachable {
            session.sendMessage(payload, replyHandler: nil, errorHandler: nil)
        }
    }

    // MARK: - WCSessionDelegate

    func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        guard activationState == .activated else { return }
        DispatchQueue.main.async {
            if let state = self.pendingState {
                self.pendingState = nil
                self.push(state)
            }
        }
    }

    func sessionDidBecomeInactive(_ session: WCSession) {}

    func sessionDidDeactivate(_ session: WCSession) {
        // A different watch was paired: start a fresh session with it.
        WCSession.default.activate()
    }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        guard let command = WatchCommand(payload: message) else { return }
        DispatchQueue.main.async { self.commands.send(command) }
    }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any], replyHandler: @escaping ([String: Any]) -> Void) {
        replyHandler([:])
        guard let command = WatchCommand(payload: message) else { return }
        DispatchQueue.main.async { self.commands.send(command) }
    }

    func sessionReachabilityDidChange(_ session: WCSession) {
        // The watch app just opened: make sure it has the current state.
        guard session.isReachable else { return }
        DispatchQueue.main.async {
            if let state = self.lastSent {
                session.sendMessage(state.payload, replyHandler: nil, errorHandler: nil)
            }
        }
    }
}
