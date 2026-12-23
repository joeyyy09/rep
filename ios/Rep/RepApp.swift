import Observation
import RepCore
import SwiftUI
import UserNotifications

@main
struct RepApp: App {
    @State private var launch = Launch()

    var body: some Scene {
        WindowGroup {
            Group {
                switch launch.result {
                case .success(let app): RootView().environment(app)
                case .failure(let error): CantOpen(error: error) { launch = Launch() }
                }
            }
            .preferredColorScheme(.dark)
            .tint(RepColor.ember)
        }
    }
}

/// Opens the saved data once. A failure is shown, never fixed by starting over with an empty file.
@MainActor
private struct Launch {
    let result: Result<AppModel, Error>
    init() { result = Result { try AppModel() } }
}

private struct CantOpen: View {
    var error: Error
    var retry: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Rep couldn't open your data").repFont(.title)
            Text("Nothing was changed or deleted. Restart your phone and try again before you reinstall: deleting the app deletes your history.").repFont(.body)
            Text(error.localizedDescription).repFont(.small).foregroundStyle(RepColor.muted)
            PrimaryButton("Try again", action: retry)
        }
        .padding(24).frame(maxWidth: .infinity, maxHeight: .infinity).background(RepColor.ground)
    }
}

/// The app's shared state: the repo, plus the parts of iOS it talks to.
@MainActor @Observable
final class AppModel {
    enum Cover: Identifiable, Equatable {
        case session(Int), summary(Int)
        var id: String { switch self { case .session(let s): "session \(s)"; case .summary(let s): "summary \(s)" } }
    }

    let repo: Repo
    let health: HealthModel
    let rest = RestCenter.shared
    let permissions = Permissions()
    let network = NetworkStatus()

    private(set) var mealPlan: MealPlan?
    private(set) var today: RepCore.Day
    var cover: Cover?
    var alert: String?
    /// Another day chosen on Today with "Do a different day".
    var otherDay: Int?

    @ObservationIgnored private let meals: MealPlanStore
    @ObservationIgnored private let notifications = NotificationDelegate()

    init() throws {
        let folder = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        func bundled(_ name: String) throws -> Data {
            guard let url = Bundle.main.url(forResource: name, withExtension: "json") else { throw CocoaError(.fileNoSuchFile) }
            return try Data(contentsOf: url)
        }
        repo = Repo(store: try Store(url: folder.appendingPathComponent("rep.db")),
                    library: try Seed.exercises(bundled("exercises")), routines: try Routines.parse(bundled("warmup-cooldown")))
        health = HealthModel(repo: repo)
        meals = MealPlanStore(folder: folder)
        mealPlan = meals.plan
        today = repo.today
        UNUserNotificationCenter.current().delegate = notifications
        RestCenter.installSounds()
        // Killed mid-session: open straight back into it.
        if repo.settings.onboarded, let s = repo.data.active { cover = .session(s.id) }
    }

    var settings: Settings { repo.settings }

    /// Runs a change that saves. If saving fails nothing changed, and the user is told.
    @discardableResult
    func save<T>(_ change: (Repo) throws -> T) -> T? {
        do { return try change(repo) } catch { alert = "That wasn't saved. \(error.localizedDescription)"; return nil }
    }
    func set(_ change: (inout Settings) -> Void) { save { try $0.updateSettings(change) } }

    /// Rep came to the front, or the day changed.
    func refresh() async {
        if today != repo.today { today = repo.today; otherDay = nil }
        rest.resume()
        await permissions.refresh()
        await health.sendWorkouts()
        await health.refreshToday()
    }

    func start(day: Int) { if let sid = save({ try $0.startSession(dayId: day) }) { cover = .session(sid) } }

    /// Saves the session, or drops it if nothing was logged.
    func end(session sid: Int) {
        guard let saved = save({ try $0.endSession(sid) }) else { return }
        rest.skip()
        otherDay = nil
        cover = saved ? .summary(sid) : nil
        if saved { Task { await health.sendWorkouts() } }
    }

    func importMealPlan(_ result: Result<URL, Error>) {
        do {
            let url = try result.get()
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            mealPlan = try meals.load(Data(contentsOf: url))
        } catch {
            alert = "Couldn't load that plan. \(error.localizedDescription)\n\nYour current plan wasn't changed."
        }
    }
}
