import Foundation


/// Exercise text comes from data/exercises.json, shared with the Android app. The program, short names and swap
/// groups below mirror data/Seed.kt; RepCoreChecks compares them with that file.
public enum Seed {
    /// Worked one side at a time: the time model doubles their sets and reps read "per side".
    public static let unilateral: Set<String> = ["cablelat", "cablefly", "highrow"]

    struct Meta { var short: String, muscle: String, muscles: String }

    static let meta: [String: Meta] = [
        "chestpress": Meta(short: "Chest press", muscle: "chest", muscles: "Chest, front shoulders, triceps"),
        "inclinepress": Meta(short: "Incline press", muscle: "chest", muscles: "Upper chest, front shoulders"),
        "pecdeck": Meta(short: "Pec deck", muscle: "chest", muscles: "Chest"),
        "cablefly": Meta(short: "Cable fly", muscle: "chest", muscles: "Chest, front shoulders"),
        "dipmachine": Meta(short: "Dip machine", muscle: "triceps", muscles: "Triceps, lower chest"),
        "shoulderpress": Meta(short: "Shoulder press", muscle: "shoulders", muscles: "Front shoulders, triceps"),
        "cablelat": Meta(short: "Lateral raise", muscle: "sidedelt", muscles: "Side shoulders"),
        "latraisem": Meta(short: "Lateral raise machine", muscle: "sidedelt", muscles: "Side shoulders"),
        "pushdown": Meta(short: "Rope pushdown", muscle: "triceps", muscles: "Triceps"),
        "ohext": Meta(short: "Overhead extension", muscle: "triceps", muscles: "Triceps (long head)"),
        "pulldown": Meta(short: "Lat pulldown", muscle: "lats", muscles: "Lats, biceps"),
        "cgpulldown": Meta(short: "Close-grip pulldown", muscle: "lats", muscles: "Lats, biceps"),
        "straightarm": Meta(short: "Straight-arm pulldown", muscle: "lats", muscles: "Lats"),
        "cablerow": Meta(short: "Cable row", muscle: "midback", muscles: "Mid back, lats, biceps"),
        "machinerow": Meta(short: "Chest-supported row", muscle: "midback", muscles: "Mid back, lats, rear shoulders"),
        "highrow": Meta(short: "High row", muscle: "midback", muscles: "Upper back, lats"),
        "facepull": Meta(short: "Face pull", muscle: "reardelt", muscles: "Rear shoulders, upper back"),
        "revpec": Meta(short: "Reverse pec deck", muscle: "reardelt", muscles: "Rear shoulders, upper back"),
        "preacher": Meta(short: "Preacher curl", muscle: "biceps", muscles: "Biceps"),
        "ropehammer": Meta(short: "Hammer curl", muscle: "biceps", muscles: "Biceps, forearms"),
        "cablecurl": Meta(short: "Cable curl", muscle: "biceps", muscles: "Biceps"),
        "legpress": Meta(short: "Leg press", muscle: "quads", muscles: "Quads, glutes"),
        "hacksquat": Meta(short: "Hack squat", muscle: "quads", muscles: "Quads, glutes"),
        "legext": Meta(short: "Leg extension", muscle: "quadiso", muscles: "Quads"),
        "legcurl": Meta(short: "Lying leg curl", muscle: "hams", muscles: "Hamstrings"),
        "seatcurl": Meta(short: "Seated leg curl", muscle: "hams", muscles: "Hamstrings"),
        "calf": Meta(short: "Standing calf", muscle: "calves", muscles: "Calves"),
        "seatcalf": Meta(short: "Seated calf", muscle: "calves", muscles: "Calves (soleus)"),
        "captain": Meta(short: "Knee raise", muscle: "core", muscles: "Abs, hip flexors"),
        "cablecrunch": Meta(short: "Cable crunch", muscle: "core", muscles: "Abs"),
        "backext": Meta(short: "Back extension", muscle: "lowerback", muscles: "Lower back, glutes, hamstrings"),
    ]

    /// Same-muscle alternatives, best first. Groups that are too small borrow a close neighbour.
    static let swapGroups: [String: [String]] = [
        "chest": ["chestpress", "inclinepress", "pecdeck", "cablefly", "dipmachine"],
        "shoulders": ["shoulderpress", "inclinepress", "latraisem", "cablelat"],
        "sidedelt": ["cablelat", "latraisem", "shoulderpress"],
        "triceps": ["pushdown", "ohext", "dipmachine"],
        "lats": ["pulldown", "cgpulldown", "straightarm", "highrow"],
        "midback": ["cablerow", "machinerow", "highrow", "cgpulldown"],
        "reardelt": ["facepull", "revpec", "highrow"],
        "biceps": ["preacher", "cablecurl", "ropehammer"],
        "quads": ["legpress", "hacksquat", "legext"],
        "quadiso": ["legext", "legpress", "hacksquat"],
        "hams": ["legcurl", "seatcurl", "backext"],
        "calves": ["calf", "seatcalf", "legpress"],
        "core": ["captain", "cablecrunch", "backext"],
        "lowerback": ["backext", "seatcurl", "legcurl"],
    ]

    public static let days: [PlanDay] = [
        PlanDay(id: 1, weekday: 1, name: "Push A", kind: "push", focus: "Chest, shoulders, triceps", seq: 0, items: [
            item("chestpress", 4, 8, 10, 120),
            item("shoulderpress", 3, 8, 10, 120),
            item("pecdeck", 3, 12, 15, 60),
            item("cablelat", 3, 12, 15, 60),
            item("pushdown", 3, 10, 12, 60),
            item("ohext", 2, 12, 15, 60),
        ]),
        PlanDay(id: 2, weekday: 2, name: "Pull A", kind: "pull", focus: "Back, biceps", seq: 1, items: [
            item("pulldown", 4, 8, 10, 120),
            item("cablerow", 3, 10, 12, 90),
            item("straightarm", 2, 12, 15, 60),
            item("facepull", 3, 12, 15, 60),
            item("preacher", 3, 10, 12, 60),
            item("ropehammer", 2, 10, 12, 60),
        ]),
        PlanDay(id: 3, weekday: 3, name: "Legs A", kind: "legs", focus: "Quads, hamstrings, calves", seq: 2, items: [
            item("legpress", 4, 10, 12, 120),
            item("legext", 3, 12, 15, 60),
            item("legcurl", 3, 10, 12, 60),
            item("calf", 4, 10, 15, 60),
            item("captain", 3, 10, 15, 60),
        ]),
        PlanDay(id: 4, weekday: 4, name: "Push B", kind: "push", focus: "Upper chest, shoulders, triceps", seq: 3, items: [
            item("inclinepress", 4, 8, 10, 120),
            item("latraisem", 3, 12, 15, 60),
            item("cablefly", 3, 12, 15, 60),
            item("shoulderpress", 3, 8, 10, 120),
            item("dipmachine", 3, 8, 12, 90),
        ]),
        PlanDay(id: 5, weekday: 5, name: "Pull B", kind: "pull", focus: "Back thickness, rear delts, biceps", seq: 4, items: [
            item("cgpulldown", 4, 8, 10, 120),
            item("machinerow", 4, 8, 12, 120),
            item("highrow", 3, 10, 12, 60),
            item("revpec", 3, 12, 15, 60),
            item("cablecurl", 3, 10, 12, 60),
        ]),
        PlanDay(id: 6, weekday: 6, name: "Legs B", kind: "legs", focus: "Quads, hamstrings, glutes, core", seq: 5, items: [
            item("hacksquat", 3, 8, 10, 120),
            item("seatcurl", 3, 10, 12, 60),
            item("legext", 3, 12, 15, 60),
            item("backext", 3, 10, 12, 60),
            item("seatcalf", 4, 12, 15, 60),
            item("cablecrunch", 3, 12, 15, 60),
        ]),
        PlanDay(id: 7, weekday: 7, name: "Rest day", kind: "rest", focus: "Walk, eat, sleep", seq: 6, items: []),
    ]

    /// Exercise id, full sets, reps from, reps to, rest seconds.
    private static func item(_ id: String, _ sets: Int, _ lo: Int, _ hi: Int, _ rest: Int) -> PlanItem {
        PlanItem(exerciseId: id, sets: sets, repLo: lo, repHi: hi, restSec: rest)
    }

    private struct Row: Decodable {
        var id: String, name: String, equipment: String
        var startKg: Double, perSide: Bool, increment: Double
        var youtubeId: String, setup: String, steps: [String]
        var feelIt: String?, breathing: String?
        var mistakes: [String]
    }

    /// Reads data/exercises.json.
    public static func exercises(_ json: Data) throws -> [Exercise] {
        try JSONDecoder().decode([Row].self, from: json).map { r in
            let m = meta[r.id] ?? Meta(short: r.name, muscle: "other", muscles: "")
            return Exercise(
                id: r.id, name: r.name, shortName: m.short, muscle: m.muscle, muscles: m.muscles,
                equipment: r.equipment == "bw" ? "bodyweight" : r.equipment,
                loadType: r.equipment == "plates" ? .plates : r.equipment == "bw" ? .bodyweight : .stack,
                step: r.increment, perSide: r.perSide, unilateral: unilateral.contains(r.id), startKg: r.startKg,
                videoId: r.youtubeId, setup: r.setup, steps: r.steps, mistakes: r.mistakes,
                feel: r.feelIt ?? "", breathing: r.breathing ?? "",
                swaps: (swapGroups[m.muscle] ?? []).filter { $0 != r.id })
        }
    }
}

/// One warm-up or cool-down move.
public struct Move: Codable, Equatable, Sendable {
    public var name: String
    public var amount: String
    public var how: String

    /// Seconds for a timed move ("5 min", "30 s each side"); 0 if it's counted in reps.
    public var seconds: Int {
        if let m = amount.firstMatch(of: /(\d+)\s*min/) { return (Int(m.1) ?? 0) * 60 }
        if let m = amount.firstMatch(of: /^(\d+)\s*s\b/) { return Int(m.1) ?? 0 }
        return 0
    }
    public var perSide: Bool { amount.contains("each side") || amount.contains("each leg") }
}

/// Warm-up and cool-down by day kind, from data/warmup-cooldown.json.
public struct Routines: Codable, Sendable {
    public var warmup: [String: [Move]]
    public var cooldown: [String: [Move]]
    public static func parse(_ json: Data) throws -> Routines { try JSONDecoder().decode(Routines.self, from: json) }
}
