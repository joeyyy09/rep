import Foundation

// Stored as JSON, one row each (see Database.swift). When adding a field to a stored type later, make it
// optional, or old rows will stop decoding.

public enum LoadType: String, Codable, Sendable {
    case stack, plates = "platePerSide", bodyweight
}

/// An exercise from data/exercises.json with the user's edits (own video, loop, availability) applied.
public struct Exercise: Identifiable, Equatable, Sendable {
    public var id: String
    public var name: String
    /// Used on the rest screen and summary ("Chest press").
    public var shortName: String
    /// Muscle group key used for swaps.
    public var muscle: String
    /// Muscles shown on screen ("Chest, front shoulders, triceps").
    public var muscles: String
    public var equipment: String
    public var loadType: LoadType
    /// Smallest weight change on this machine (2.5 stack or cable, 5 per side plates, 0 bodyweight).
    public var step: Double
    /// The load is per side (plates on each side, or one handle each arm).
    public var perSide: Bool
    /// Done one side at a time, so each set takes twice as long.
    public var unilateral: Bool
    public var startKg: Double
    public var videoId: String
    public var loopStart: Int = 0
    /// 0 = play the whole video.
    public var loopEnd: Int = 0
    public var setup: String
    public var steps: [String]
    public var mistakes: [String]
    public var feel: String
    public var breathing: String
    /// Ids that work the same muscles, best first.
    public var swaps: [String]
    /// The user's gym has it.
    public var available: Bool = true
}

/// What the user changed about a library exercise. Everything else always comes from the bundled JSON.
public struct ExerciseEdit: Codable, Equatable, Sendable {
    public var videoId: String?
    public var loopStart: Int = 0
    public var loopEnd: Int = 0
    public var available: Bool = true
}

public struct PlanDay: Identifiable, Codable, Equatable, Sendable {
    public var id: Int
    /// 1 = Monday … 7 = Sunday (the usual weekday for this session).
    public var weekday: Int
    public var name: String
    /// push | pull | legs | rest
    public var kind: String
    public var focus: String
    /// Order in the week's rotation.
    public var seq: Int
    public var items: [PlanItem] = []
}

public struct PlanItem: Identifiable, Codable, Equatable, Sendable {
    public var id = UUID()
    public var exerciseId: String
    public var sets: Int
    public var repLo: Int
    public var repHi: Int
    public var restSec: Int
    public init(exerciseId: String, sets: Int, repLo: Int, repHi: Int, restSec: Int) {
        self.exerciseId = exerciseId; self.sets = sets; self.repLo = repLo; self.repHi = repHi; self.restSec = restSec
    }
}

public enum Phase: String, Codable, Sendable { case warmup, train, cooldown, done }

public struct Session: Identifiable, Codable, Equatable, Sendable {
    public var id: Int
    public var day: Day
    public var planDayId: Int
    public var week: Int
    public var startedAt: Date
    public var endedAt: Date?
    /// Log of swaps made ("chestpress→inclinepress").
    public var swaps: [String] = []
    public var deload = false
    /// 1, or 0.9 in a restart week.
    public var loadFactor = 1.0
    /// The exercise on screen, for restoring after the app is killed.
    public var currentIdx = 0
    public var phase = Phase.warmup
    public var exercises: [SessionExercise] = []
    /// Set once the workout is in Apple Health.
    public var healthSavedAt: Date?
}

/// One exercise of a session, after ramp-in, deload and swaps are applied. Its sets live inside it.
public struct SessionExercise: Identifiable, Codable, Equatable, Sendable {
    public var id = UUID()
    public var exerciseId: String
    public var sets: Int
    public var repLo: Int
    public var repHi: Int
    public var restSec: Int
    public var targetKg: Double
    /// Plan exercise this replaces for today only.
    public var replacedId: String?
    public var calibration = false
    public var reason = ""
    public var finished = false
    public var log: [SetLog] = []
}

public struct SetLog: Codable, Equatable, Sendable {
    public var idx: Int
    public var kg: Double
    public var reps: Int
    /// Reps left on this set, nil until rated.
    public var rir: Rir?
    public var done = false
    public init(idx: Int, kg: Double, reps: Int, rir: Rir? = nil, done: Bool = false) {
        self.idx = idx; self.kg = kg; self.reps = reps; self.rir = rir; self.done = done
    }
}

/// Where progression has got to for one exercise: what to load next time, on any day.
public struct ProgressState: Codable, Equatable, Sendable {
    public var exerciseId: String
    public var nextKg: Double
    /// Extra reps on top of the range from the small-step rule (12–15 → 12–17).
    public var extraHi = 0
    /// Bodyweight moves progress by shifting the whole range up.
    public var repShift = 0
    /// Sessions in a row below the range at the same weight.
    public var belowCount = 0
    public var reason = ""
    /// Short form for the summary ("+2.5 kg → 22.5").
    public var change = ""
    public var up = false
    public var lastSessionId = 0
    /// Day of the last back-off, for "3 or more back-offs in one week → offer a deload".
    public var backoffDay: Day?
    public init(exerciseId: String, nextKg: Double, extraHi: Int = 0, repShift: Int = 0, belowCount: Int = 0,
                reason: String = "", change: String = "", up: Bool = false, lastSessionId: Int = 0, backoffDay: Day? = nil) {
        self.exerciseId = exerciseId; self.nextKg = nextKg; self.extraHi = extraHi; self.repShift = repShift
        self.belowCount = belowCount; self.reason = reason; self.change = change; self.up = up
        self.lastSessionId = lastSessionId; self.backoffDay = backoffDay
    }
}

/// Something eaten: a ticked plan meal (`planKey` = "slot|name") or a Quick add (`planKey` = nil).
public struct MealLog: Identifiable, Codable, Equatable, Sendable {
    public var id = UUID()
    public var day: Day
    public var planKey: String?
    public var name: String
    public var kcal: Int
    public var protein: Double
    public var at: Date
}

public struct Settings: Codable, Equatable, Sendable {
    public var onboarded = false
    /// Minutes after midnight the gym session starts.
    public var gymStartMin = 22 * 60
    /// 1 = Monday … 7 = Sunday.
    public var trainingDays: Set<Int> = [1, 2, 3, 4, 5, 6]
    /// Rest-end alert: buzz only, or buzz and sound.
    public var alertSound = true
    public var videoOnData = true
    /// Monday that starts week 1; nil until the first session.
    public var programStart: Day?
    public var bodyweight = 70.0
    /// When `bodyweight` was last set. A newer reading from Apple Health is offered, never applied.
    public var bodyweightAt: Date?
    public var goal = 70.0
    public var smallestPlate = 2.5
    public var sledKg = 0.0
    public var hasAddon = false
    /// Mondays of the weeks a restart or deload was accepted, or the offers dismissed.
    public var restartWeek: Day?
    public var deloadWeek: Day?
    public var dismissedOfferWeek: Day?
    /// The user tapped Connect.
    public var healthConnected = false
    public var healthRowDismissed = false
    /// Sessions finished after this moment are saved to Apple Health; nil = off.
    public var healthSendSince: Date?
    public init() {}
}
