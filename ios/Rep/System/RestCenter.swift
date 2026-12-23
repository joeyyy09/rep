import ActivityKit
import AVFoundation
import Observation
import RepCore
import UIKit
import UserNotifications

/// The rest timer. It keeps the time the rest ends, not a countdown, so it is right after the app was suspended or
/// killed. While Rep is open a task fires at zero; otherwise the notification scheduled in advance does.
@MainActor @Observable
final class RestCenter {
    static let shared = RestCenter()

    private(set) var state: RestState?
    /// What to do next, once a rest has reached zero. Drives the "Go" banner.
    private(set) var go: String?

    @ObservationIgnored private var sound = true
    @ObservationIgnored private var timer: Task<Void, Never>?
    @ObservationIgnored private var activityWork: Task<Void, Never>?
    @ObservationIgnored private var player: AVAudioPlayer?
    @ObservationIgnored private let defaults = UserDefaults.standard

    private struct Saved: Codable { var state: RestState, sound: Bool }
    private static let key = "rest"
    private static let noteId = "rest-end"

    private init() {
        if let d = defaults.data(forKey: Self.key), let s = try? JSONDecoder().decode(Saved.self, from: d) {
            state = s.state; sound = s.sound
        }
    }

    func start(_ s: RestState, sound: Bool) {
        self.sound = sound
        go = nil
        set(s)
    }

    func adjust(_ sec: Int) {
        guard let s = state, s.status(.now) == .running else { return }
        let new = s.adjusted(by: sec, now: .now)
        if new.status(.now) == .running { set(new) } else { finish() }
    }

    func skip() { go = nil; set(nil) }
    func clearGo() { go = nil }

    /// Called when Rep opens or comes back to the front.
    func resume() {
        switch state?.status(.now) {
        case .running: set(state)
        case .justEnded: finish(alert: false)
        case .over, nil: set(nil)
        }
    }

    /// Waits for the Live Activity to catch up, so a lock-screen button isn't cut off half way.
    func settle() async { await activityWork?.value }

    private func set(_ s: RestState?) {
        state = s
        timer?.cancel()
        let center = UNUserNotificationCenter.current()
        center.removeDeliveredNotifications(withIdentifiers: [Self.noteId])
        if let s, let data = try? JSONEncoder().encode(Saved(state: s, sound: sound)) {
            defaults.set(data, forKey: Self.key)
            schedule(s, center)
            timer = Task { [weak self] in
                try? await Task.sleep(for: .seconds(max(0, s.endsAt.timeIntervalSinceNow)))
                // In the background the notification does the alerting, and resume() tidies up later.
                if !Task.isCancelled, UIApplication.shared.applicationState != .background { self?.finish() }
            }
        } else {
            defaults.removeObject(forKey: Self.key)
            center.removePendingNotificationRequests(withIdentifiers: [Self.noteId])
        }
        syncActivity(s)
    }

    private func finish(alert: Bool = true) {
        guard let s = state else { return }
        set(nil)
        go = s.next
        guard alert else { return }
        buzz()
        if sound && headphonesConnected { playTone() }
        UIAccessibility.post(notification: .announcement, argument: "Go: \(s.next)")
    }

    // MARK: Alerts

    private func schedule(_ s: RestState, _ center: UNUserNotificationCenter) {
        let c = UNMutableNotificationContent()
        c.title = "Go: \(s.next)"
        c.body = s.nextDetail
        // With no sound at all iOS doesn't vibrate either, so "Vibrate" uses a silent file.
        c.sound = UNNotificationSound(named: .init(sound ? Self.toneFile : Self.silentFile))
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(0.1, s.endsAt.timeIntervalSinceNow), repeats: false)
        center.add(UNNotificationRequest(identifier: Self.noteId, content: c, trigger: trigger)) { _ in }
    }

    private static let toneFile = "rep-go.wav", silentFile = "rep-silent.wav"

    /// Notification sounds are looked up in Library/Sounds. Written once.
    static func installSounds() {
        guard let dir = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask).first?.appendingPathComponent("Sounds") else { return }
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        for (name, data) in [(toneFile, { Chime.tone }), (silentFile, { Chime.silence })] {
            let url = dir.appendingPathComponent(name)
            if !FileManager.default.fileExists(atPath: url.path) { try? data().write(to: url, options: .atomic) }
        }
    }

    /// Buzzes twice.
    private func buzz() {
        let g = UINotificationFeedbackGenerator()
        g.notificationOccurred(.warning)
        Task {
            try? await Task.sleep(for: .milliseconds(550))
            g.notificationOccurred(.warning)
        }
    }

    private var headphonesConnected: Bool {
        let types: Set<AVAudioSession.Port> = [.headphones, .bluetoothA2DP, .bluetoothLE, .bluetoothHFP, .usbAudio]
        return AVAudioSession.sharedInstance().currentRoute.outputs.contains { types.contains($0.portType) }
    }

    /// A short sound that turns other audio down for a moment.
    private func playTone() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, options: [.mixWithOthers, .duckOthers])
        guard let p = try? AVAudioPlayer(data: Chime.tone), (try? session.setActive(true)) != nil else { return }
        player = p
        p.play()
        Task {
            try? await Task.sleep(for: .seconds(p.duration + 0.3))
            player = nil
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            try? session.setCategory(.ambient)
        }
    }

    // MARK: Live Activity

    /// Changes run one after another, so a quick skip can't overtake the start before it.
    private func syncActivity(_ s: RestState?) {
        let before = activityWork
        activityWork = Task {
            await before?.value
            let running = Activity<RestActivityAttributes>.activities
            guard let s else {
                for a in running { await a.end(nil, dismissalPolicy: .immediate) }
                return
            }
            let content = ActivityContent(
                state: RestActivityAttributes.ContentState(startedAt: s.endsAt.addingTimeInterval(-Double(s.totalSec)), endsAt: s.endsAt, next: s.next, detail: s.nextDetail),
                staleDate: s.endsAt)
            if let a = running.first {
                await a.update(content)
                for extra in running.dropFirst() { await extra.end(nil, dismissalPolicy: .immediate) }
            } else if ActivityAuthorizationInfo().areActivitiesEnabled {
                // Only works while Rep is open. If it fails, the notification still fires.
                _ = try? Activity.request(attributes: RestActivityAttributes(), content: content, pushType: nil)
            }
        }
    }
}

/// While Rep is open the app shows "Go" itself, so the notification stays quiet.
final class NotificationDelegate: NSObject, UNUserNotificationCenterDelegate {
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions { [] }
}

/// What the rest timer needs from the phone. Checked again every time Rep comes to the front.
@MainActor @Observable
final class Permissions {
    private(set) var notifications = true
    private(set) var liveActivities = true
    @ObservationIgnored private var canAsk = false

    var toFix: Int { (notifications ? 0 : 1) + (liveActivities ? 0 : 1) }

    func refresh() async {
        let s = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        notifications = s == .authorized || s == .provisional || s == .ephemeral
        canAsk = s == .notDetermined
        liveActivities = ActivityAuthorizationInfo().areActivitiesEnabled
    }

    func fixNotifications() async {
        if canAsk { _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) }
        else { openSettings() }
        await refresh()
    }

    func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }
}
