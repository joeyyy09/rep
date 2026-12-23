import Foundation

/// What Today shows.
public struct TodayInfo {
    public var date: Day
    public var week: Int
    /// Session to run today, or nil on a rest day or when the week is done.
    public var day: PlanDay?
    /// The session isn't today's usual one ("Tue · running Push A").
    public var shifted: Bool
    public var doneToday: Session?
    public var doneThisWeek: [Int]
    public var deloadOffer: Bool
    public var restartOffer: Bool
    public var deload: Bool
    public var restart: Bool
}

/// Today's target for one plan item.
public struct Target: Equatable {
    public var kg: Double
    public var sets: Int
    public var repLo: Int
    public var repHi: Int
    public var calibration: Bool
    public var reason: String
}

public struct Summary {
    public struct NextLine { public var name: String, day: String, change: String, up: Bool }
    public var session: Session
    public var day: PlanDay?
    public var minutes: Int
    public var workingSets: Int
    public var kgLifted: Double
    public var exercisesLogged: Int
    public var baseline: Bool
    public var records: [String]
    public var next: [NextLine]
}

/// A port of domain/Repo.kt. One difference: a session's sets are stored inside each exercise instead of being
/// matched by exercise id, so the same exercise twice in one session keeps separate sets.
public final class Repo {
    public let store: Store
    public let library: [Exercise]
    public let routines: Routines
    private let byId: [String: Exercise]
    let now: () -> Date
    private let calendar: () -> Calendar

    public init(store: Store, library: [Exercise], routines: Routines,
                now: @escaping () -> Date = { Date() }, calendar: @escaping () -> Calendar = { .current }) {
        self.store = store; self.library = library; self.routines = routines
        self.byId = Dictionary(library.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        self.now = now; self.calendar = calendar
    }

    public var data: RepData { store.data }
    public var settings: Settings { store.data.settings }
    public var today: Day { Day(now(), calendar: calendar()) }

    // MARK: Exercises

    public func exercise(_ id: String) -> Exercise? { byId[id].map { applying(store.data.edits[$0.id], to: $0) } }
    public var exercises: [Exercise] {
        library.map { applying(store.data.edits[$0.id], to: $0) }.sorted { $0.name < $1.name }
    }
    private func applying(_ edit: ExerciseEdit?, to e: Exercise) -> Exercise {
        guard let edit else { return e }
        var e = e
        if let v = edit.videoId { e.videoId = v }
        e.loopStart = edit.loopStart; e.loopEnd = edit.loopEnd; e.available = edit.available
        return e
    }

    public func replaceVideo(_ id: String, with videoId: String) throws {
        try store.write { $0.edits[id, default: .init()].videoId = videoId; $0.edits[id]!.loopStart = 0; $0.edits[id]!.loopEnd = 0 }
    }
    public func setLoop(_ id: String, start: Int, end: Int) throws {
        try store.write { $0.edits[id, default: .init()].loopStart = start; $0.edits[id]!.loopEnd = end }
    }
    public func setMachineSetting(_ id: String, _ text: String) throws {
        try store.write { $0.machineSettings[id] = text.isEmpty ? nil : text }
    }
    public func clearPain(_ id: String) throws { try store.write { $0.pain[id] = nil } }

    // MARK: Settings

    /// Setting a new bodyweight also records when, unless the change says so itself.
    public func updateSettings(_ change: (inout Settings) -> Void) throws {
        try store.write { d in
            let old = d.settings
            change(&d.settings)
            if d.settings.bodyweight != old.bodyweight && d.settings.bodyweightAt == old.bodyweightAt { d.settings.bodyweightAt = now() }
        }
    }

    // MARK: Today

    public func todayInfo(override: Int? = nil) -> TodayInfo {
        let d = store.data, s = d.settings, date = today, monday = date.monday
        let week = Weeks.weekNumber(monday: monday, programStart: s.programStart)
        let finished = d.finished
        let thisWeek = finished.filter { $0.day >= monday && $0.day <= monday.adding(6) }.sorted { $0.startedAt < $1.startedAt }
        let doneIds = thisWeek.map(\.planDayId)
        // Choosing another day after finishing one means the user wants to train again.
        let doneToday = thisWeek.last { $0.day == date && (override == nil || $0.planDayId == override) }
        let day: PlanDay?
        if let override { day = d.planDays[override] }
        else if let doneToday { day = d.planDays[doneToday.planDayId] }
        else { day = Schedule.sessionFor(weekday: date.weekday, days: d.days, doneThisWeek: doneIds, trainingDays: s.trainingDays) }
        let longBreak = finished.first.map { date.epoch - $0.day.epoch >= 7 } ?? false
        let backoffs = d.progress.values.filter { p in p.backoffDay.map { $0 >= monday.adding(-7) && $0 < monday } ?? false }.count
        let deloadDue = s.programStart != nil && (Weeks.isDeloadWeek(week) || backoffs >= 3)
        let dismissed = s.dismissedOfferWeek == monday
        return TodayInfo(
            date: date, week: week, day: day, shifted: day != nil && day!.weekday != date.weekday,
            doneToday: doneToday, doneThisWeek: doneIds,
            deloadOffer: deloadDue && s.deloadWeek != monday && !dismissed,
            restartOffer: longBreak && s.restartWeek != monday && !dismissed,
            deload: s.deloadWeek == monday, restart: s.restartWeek == monday)
    }

    public func acceptDeload() throws { try store.write { $0.settings.deloadWeek = today.monday } }
    public func acceptRestart() throws { try store.write { $0.settings.restartWeek = today.monday } }
    public func dismissOffers() throws { try store.write { $0.settings.dismissedOfferWeek = today.monday } }

    public func target(_ e: Exercise, _ item: PlanItem, week: Int, deload: Bool, restart: Bool) -> Target {
        target(e, item, week: week, deload: deload, restart: restart, in: store.data)
    }

    private func target(_ e: Exercise, _ item: PlanItem, week: Int, deload: Bool, restart: Bool, in d: RepData) -> Target {
        let st = d.progress[e.id]
        var kg = st?.nextKg ?? e.startKg
        var reason: String
        if st == nil { reason = "First session: pick a weight that leaves 3–4 reps in the tank" }
        else if d.pain[e.id] != nil { reason = "Flagged: no increases until you clear it in Plan" }
        else if let r = st?.reason, !r.isEmpty { reason = r }
        else if Weeks.isRampIn(week) { reason = "Week \(week): 2 sets while you learn the machines" }
        else { reason = "Stay at \(fmtKg(kg)) kg, beat last time by a rep" }
        if deload { kg = roundDownToStep(kg * 0.6, e.step); reason = "Deload week: lighter on purpose" }
        else if restart { kg = roundDownToStep(kg * 0.9, e.step); reason = "Welcome back: 90% this week" }
        let shift = st?.repShift ?? 0
        return Target(kg: kg, sets: Weeks.workingSets(item.sets, week: week, deload: deload), repLo: item.repLo + shift,
                      repHi: item.repHi + shift + (st?.extraHi ?? 0), calibration: st == nil, reason: reason)
    }

    // MARK: Session

    /// Starts a session, or returns the one already running.
    @discardableResult
    public func startSession(dayId: Int) throws -> Int {
        try store.write { d in
            if let a = d.active { return a.id }
            let date = today, monday = date.monday
            if d.settings.programStart == nil { d.settings.programStart = monday }
            let week = Weeks.weekNumber(monday: monday, programStart: d.settings.programStart)
            let deload = d.settings.deloadWeek == monday, restart = d.settings.restartWeek == monday
            let id = (d.sessions.keys.max() ?? 0) + 1
            var s = Session(id: id, day: date, planDayId: dayId, week: week, startedAt: now(), deload: deload, loadFactor: restart ? 0.9 : 1)
            s.exercises = (d.planDays[dayId]?.items ?? []).compactMap { item in
                guard let e = exercise(item.exerciseId) else { return nil }
                let t = target(e, item, week: week, deload: deload, restart: restart, in: d)
                var se = SessionExercise(exerciseId: e.id, sets: t.sets, repLo: t.repLo, repHi: t.repHi, restSec: item.restSec,
                                         targetKg: t.kg, calibration: t.calibration, reason: t.reason)
                se.prefill()
                return se
            }
            d.sessions[id] = s
            return id
        }
    }

    private func edit(_ sid: Int, _ change: (inout Session) -> Void) throws {
        try store.write { d in if d.sessions[sid] != nil { change(&d.sessions[sid]!) } }
    }
    private func edit(_ sid: Int, _ seId: UUID, _ change: (inout SessionExercise) -> Void) throws {
        try edit(sid) { s in if let i = s.exercises.firstIndex(where: { $0.id == seId }) { change(&s.exercises[i]) } }
    }

    public func setPhase(_ sid: Int, _ phase: Phase, idx: Int? = nil) throws {
        try edit(sid) { $0.phase = phase; if let idx { $0.currentIdx = idx } }
    }
    public func setIndex(_ sid: Int, _ idx: Int) throws { try edit(sid) { $0.currentIdx = idx } }

    public func updateSet(_ sid: Int, _ seId: UUID, idx: Int, _ change: (inout SetLog) -> Void) throws {
        try edit(sid, seId) { se in if let i = se.log.firstIndex(where: { $0.idx == idx }) { change(&se.log[i]) } }
    }

    /// Rates a set. In a first session (calibration) it also moves the next set one step: up for 4+, down for 0–1.
    public func rate(_ sid: Int, _ seId: UUID, idx: Int, _ rir: Rir) throws {
        try edit(sid, seId) { se in
            guard let i = se.log.firstIndex(where: { $0.idx == idx }), let e = exercise(se.exerciseId) else { return }
            se.log[i].rir = rir
            guard se.calibration, e.loadType != .bodyweight,
                  let n = se.log.firstIndex(where: { $0.idx == idx + 1 && !$0.done }) else { return }
            switch rir {
            case .fourPlus: se.log[n].kg = se.log[i].kg + e.step
            case .zeroOne: se.log[n].kg = max(0, se.log[i].kg - e.step)
            case .twoThree: break
            }
        }
    }

    public func finishExercise(_ sid: Int, _ seId: UUID) throws { try edit(sid, seId) { $0.finished = true } }

    /// Swap for today, or in the plan too. `pain` also flags the original.
    public func swap(_ sid: Int, _ seId: UUID, to newId: String, replaceInPlan: Bool, pain: Bool) throws {
        try store.write { d in
            guard var s = d.sessions[sid], let i = s.exercises.firstIndex(where: { $0.id == seId }), let e = exercise(newId) else { return }
            var se = s.exercises[i]
            let old = se.exerciseId, original = se.replacedId ?? old
            if pain { d.pain[old] = now() }
            let planItem = d.planDays[s.planDayId]?.items.first { $0.exerciseId == original }
                ?? PlanItem(exerciseId: newId, sets: se.sets, repLo: se.repLo, repHi: se.repHi, restSec: se.restSec)
            let t = target(e, planItem, week: s.week, deload: s.deload, restart: s.loadFactor < 1, in: d)
            se.exerciseId = newId; se.targetKg = t.kg; se.repLo = t.repLo; se.repHi = t.repHi
            se.calibration = t.calibration; se.reason = t.reason
            se.replacedId = replaceInPlan ? nil : original
            se.finished = false
            se.prefill()
            s.exercises[i] = se
            s.swaps.append("\(old)→\(newId)")
            d.sessions[sid] = s
            if replaceInPlan, var day = d.planDays[s.planDayId] {
                for k in day.items.indices where day.items[k].exerciseId == original { day.items[k].exerciseId = newId }
                d.planDays[day.id] = day
            }
        }
    }

    /// Moves an exercise to after the next one.
    public func postpone(_ sid: Int, _ seId: UUID) throws {
        try edit(sid) { s in
            if let i = s.exercises.firstIndex(where: { $0.id == seId }), i < s.exercises.count - 1 { s.exercises.swapAt(i, i + 1) }
        }
    }

    /// Ends the session. Exercises with done sets move progression on; untouched ones are skipped, not failed.
    /// A session with nothing logged is discarded.
    /// - Returns: true if it was saved.
    public func endSession(_ sid: Int) throws -> Bool {
        try store.write { d in
            guard var s = d.sessions[sid], s.endedAt == nil else { return d.sessions[sid] != nil }
            guard s.exercises.contains(where: { $0.log.contains(where: \.done) }) else { d.sessions[sid] = nil; return false }
            var seen: Set<String> = []
            for se in s.exercises {
                guard let e = exercise(se.exerciseId) else { continue }
                let done = se.log.filter(\.done).sorted { $0.idx < $1.idx }
                if done.isEmpty { continue }
                // Deload and restart weeks are lighter on purpose: don't let them drive progression.
                if s.deload || s.loadFactor < 1 { continue }
                // The same exercise twice in one session counts once.
                if !seen.insert(e.id).inserted { continue }
                let prev = d.progress[e.id]
                let shift = prev?.repShift ?? 0, extra = prev?.extraHi ?? 0
                d.progress[e.id] = Progression.next(.init(
                    exerciseId: e.id, loadType: e.loadType, step: e.step, repLo: se.repLo - shift, repHi: se.repHi - shift - extra,
                    sets: done.map { .init(kg: $0.kg, reps: $0.reps) }, lastRir: done.last?.rir, prev: prev,
                    pain: d.pain[e.id] != nil, hasAddon: d.settings.hasAddon, sessionId: sid, today: s.day))
            }
            s.endedAt = now()
            s.phase = .done
            d.sessions[sid] = s
            return true
        }
    }

    public func summary(_ sid: Int) -> Summary? {
        let d = store.data
        guard let s = d.sessions[sid] else { return nil }
        let logged = s.exercises.filter { $0.log.contains(where: \.done) }
        let baseline = logged.allSatisfy(\.calibration)
        var records: [String] = []
        if !baseline {
            for se in logged {
                guard let best = se.log.filter(\.done).map(\.kg).max(),
                      let before = d.lastSets(se.exerciseId, excluding: sid).map(\.kg).max(), best > before else { continue }
                records.append("\(exercise(se.exerciseId)?.shortName ?? se.exerciseId): \(fmtKg(best)) kg")
            }
        }
        let next = logged.compactMap { se -> Summary.NextLine? in
            guard let st = d.progress[se.exerciseId], let e = exercise(se.exerciseId) else { return nil }
            return .init(name: e.shortName, day: nextDay(for: e.id, after: s.planDayId, d.days), change: st.change, up: st.up)
        }
        let sets = logged.flatMap { se in se.log.filter(\.done).map { (exercise(se.exerciseId), $0) } }
        return Summary(
            session: s, day: d.planDays[s.planDayId], minutes: Int((s.endedAt ?? now()).timeIntervalSince(s.startedAt) / 60),
            workingSets: sets.count,
            // Volume counts both sides for per-side cable and plate moves.
            kgLifted: sets.reduce(0) { $0 + $1.1.kg * Double($1.1.reps) * ($1.0?.perSide == true ? 2 : 1) },
            exercisesLogged: logged.count, baseline: baseline, records: records, next: next)
    }

    private func nextDay(for id: String, after dayId: Int, _ days: [PlanDay]) -> String {
        let order = days.filter { $0.kind != "rest" }.sorted { $0.seq < $1.seq }
        if order.isEmpty { return "" }
        let start = order.firstIndex { $0.id == dayId } ?? -1
        for k in 1...order.count {
            let d = order[(start + k).mod(order.count)]
            if d.items.contains(where: { $0.exerciseId == id }) { return DayNames.short(d.weekday) }
        }
        return ""
    }

    // MARK: Plan

    public func editDay(_ id: Int, _ change: (inout PlanDay) -> Void) throws {
        try store.write { d in if d.planDays[id] != nil { change(&d.planDays[id]!) } }
    }

    /// Setup: machines the gym doesn't have are swapped in the plan for the first available alternative.
    public func applyAvailability(missing: Set<String>) throws {
        try store.write { d in
            for e in library where missing.contains(e.id) || d.edits[e.id] != nil {
                d.edits[e.id, default: .init()].available = !missing.contains(e.id)
            }
            for (id, day) in d.planDays {
                var day = day
                for k in day.items.indices where missing.contains(day.items[k].exerciseId) {
                    if let alt = byId[day.items[k].exerciseId]?.swaps.first(where: { !missing.contains($0) }) { day.items[k].exerciseId = alt }
                }
                d.planDays[id] = day
            }
        }
    }
}

extension SessionExercise {
    mutating func prefill() { log = (0..<max(0, sets)).map { SetLog(idx: $0, kg: targetKg, reps: repLo) } }
}
