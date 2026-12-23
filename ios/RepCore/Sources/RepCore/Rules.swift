import Foundation

// A line-for-line port of domain/Rules.kt. Change both together.

/// One formula everywhere: Today, Plan, the day editor.
public enum TimeModel {
    public static let warmupMin = 13.0 // 10 min warm-up + 3 min for 2 warm-up sets
    public static let changeoverMin = 1.5
    public static let capMin = 55

    public struct Item {
        public var sets: Int, restSec: Int, perSide: Bool
        public init(sets: Int, restSec: Int, perSide: Bool) { self.sets = sets; self.restSec = restSec; self.perSide = perSide }
    }

    public static func minutes(_ items: [Item]) -> Int {
        if items.isEmpty { return 0 }
        var m = warmupMin
        for e in items { m += Double(e.sets) * (e.perSide ? 1.5 : 0.75) + Double(max(0, e.sets - 1) * e.restSec) / 60 }
        m += changeoverMin * Double(items.count - 1)
        return Int(m.rounded())
    }

    /// "10:39 PM" for a start of 22:00 and 39 minutes.
    public static func endText(_ startMin: Int, _ minutes: Int) -> String {
        let t = (startMin + minutes).mod(24 * 60)
        let h24 = t / 60
        return String(format: "%d:%02d %@", (h24 + 11) % 12 + 1, t % 60, h24 < 12 ? "AM" : "PM")
    }
}

/// Program weeks: ramp-in, deload.
public enum Weeks {
    public static func weekNumber(monday: Day, programStart: Day?) -> Int {
        guard let s = programStart else { return 1 }
        return max(1, (monday.epoch - s.epoch) / 7 + 1)
    }
    public static func isRampIn(_ week: Int) -> Bool { week <= 2 }
    public static func isDeloadWeek(_ week: Int) -> Bool { week % 8 == 0 }
    public static func workingSets(_ planSets: Int, week: Int, deload: Bool) -> Int {
        deload || isRampIn(week) ? min(2, planSets) : planSets
    }
}

/// Missed days: run the next session in order; nothing doubles up. When the sessions left outnumber the
/// training days left, drop the one whose muscle group was trained most recently.
public enum Schedule {
    /// - Parameter doneThisWeek: plan day ids finished this week, oldest first.
    /// - Returns: the session to run today, or nil for a rest day or a finished week.
    public static func sessionFor(weekday: Int, days: [PlanDay], doneThisWeek: [Int], trainingDays: Set<Int>) -> PlanDay? {
        guard trainingDays.contains(weekday) else { return nil }
        var remaining = days.filter { $0.kind != "rest" }.sorted { $0.seq < $1.seq }.filter { !doneThisWeek.contains($0.id) }
        let daysLeft = trainingDays.filter { $0 >= weekday }.count
        let doneKinds = doneThisWeek.compactMap { id in days.first { $0.id == id }?.kind }
        while remaining.count > daysLeft && !remaining.isEmpty {
            let recent = doneKinds.reversed().first { k in remaining.contains { $0.kind == k } }
            let victim = recent.flatMap { k in remaining.lastIndex { $0.kind == k } } ?? remaining.count - 1
            remaining.remove(at: victim)
        }
        return remaining.first
    }
}

/// Reps left on a set.
public enum Rir: Int, Codable, CaseIterable, Sendable {
    case fourPlus = 0, twoThree = 1, zeroOne = 2
    public var label: String { ["4+", "2–3", "0–1"][rawValue] }
}

/// Double progression, keyed by exercise. Runs when a session is saved.
public enum Progression {
    public struct SetResult {
        public var kg: Double, reps: Int
        public init(kg: Double, reps: Int) { self.kg = kg; self.reps = reps }
    }

    public struct Input {
        public var exerciseId: String
        public var loadType: LoadType
        public var step: Double
        public var repLo: Int
        public var repHi: Int
        /// Done working sets, in order.
        public var sets: [SetResult]
        public var lastRir: Rir?
        public var prev: ProgressState?
        public var pain: Bool
        public var hasAddon: Bool
        public var sessionId = 0
        public var today = Day(epoch: 0)
        public init(exerciseId: String, loadType: LoadType, step: Double, repLo: Int, repHi: Int, sets: [SetResult], lastRir: Rir?,
                    prev: ProgressState?, pain: Bool, hasAddon: Bool, sessionId: Int = 0, today: Day = Day(epoch: 0)) {
            self.exerciseId = exerciseId; self.loadType = loadType; self.step = step; self.repLo = repLo; self.repHi = repHi
            self.sets = sets; self.lastRir = lastRir; self.prev = prev; self.pain = pain; self.hasAddon = hasAddon
            self.sessionId = sessionId; self.today = today
        }
    }

    public static func next(_ i: Input) -> ProgressState? {
        guard let last = i.sets.last else { return i.prev } // skipped, not failed
        let prev = i.prev
        let shift = prev?.repShift ?? 0
        let extra = prev?.extraHi ?? 0
        let lo = i.repLo + shift
        let hi = i.repHi + shift + extra
        let base = last.kg
        let allTop = i.sets.allSatisfy { $0.reps >= hi }
        let anyBelow = i.sets.contains { $0.reps < lo }
        let rirOk = i.lastRir == .fourPlus || i.lastRir == .twoThree
        let bw = i.loadType == .bodyweight
        let w = fmtKg(base)

        func state(_ kg: Double, _ reason: String, _ change: String, up: Bool = false, extraHi: Int? = nil,
                   repShift: Int? = nil, below: Int = 0, backoff: Day? = nil) -> ProgressState {
            ProgressState(exerciseId: i.exerciseId, nextKg: kg, extraHi: extraHi ?? extra, repShift: repShift ?? shift, belowCount: below,
                          reason: reason, change: change, up: up, lastSessionId: i.sessionId, backoffDay: backoff ?? prev?.backoffDay)
        }

        if allTop && rirOk {
            if i.pain { return state(base, "Flagged: no increases until you clear it in Plan", "Stay at \(w) (flagged)") }
            if bw {
                let n = hi + 1
                return state(base, "Up a rep: \(hi) on every set with reps to spare. Aim for \(lo + 1)–\(n)", "+1 rep → \(lo + 1)–\(n)",
                             up: true, repShift: shift + 1)
            }
            if base > 0 && i.step > 0.10 * base {
                if i.hasAddon {
                    let addon = i.step / 2
                    let kg = base + addon
                    return state(kg, "Add the \(fmtKg(addon)) kg add-on: \(fmtKg(kg)) kg", "+\(fmtKg(addon)) kg add-on → \(fmtKg(kg))", up: true)
                }
                if extra == 0 {
                    let newHi = hi + 2
                    return state(base, "Stay at \(w) kg: aim for \(newHi) before the jump to \(fmtKg(base + i.step))",
                                 "\(w) kg · range \(lo)–\(newHi)", extraHi: 2)
                }
            }
            let kg = base + i.step
            return state(kg, "Up \(fmtKg(i.step)) kg: \(hi) on every set with reps to spare", "+\(fmtKg(i.step)) kg → \(fmtKg(kg))", up: true, extraHi: 0)
        }

        if anyBelow {
            let below = prev?.nextKg == base ? prev!.belowCount + 1 : 1
            if below >= 2 && !bw {
                let kg = roundDownToStep(base * 0.9, i.step)
                return state(kg, "Two tough sessions: drop to \(fmtKg(kg)) kg and rebuild", "−10% → \(fmtKg(kg))", extraHi: 0, below: 0, backoff: i.today)
            }
            return state(base, bw ? "Stay: beat \(last.reps) reps on one set" : "Stay at \(w) kg, beat last time by a rep",
                         "Stay at \(w), beat \(last.reps) reps", below: below)
        }

        if allTop {
            // Top of the range everywhere, but the last set was at 0–1 reps left (or not rated).
            return state(base, "Stay at \(w) kg: that was close to max, own it first", "Stay at \(w)")
        }
        let weakest = i.sets.map(\.reps).filter { $0 < hi }.min()!
        return state(base, bw ? "Stay: beat \(weakest) reps on one set" : "Stay at \(w) kg, beat last time by a rep",
                     bw ? "Stay, beat \(weakest) reps" : "Stay at \(w), beat \(weakest) reps")
    }
}
