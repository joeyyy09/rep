import Foundation

// What the screens show, worked out without any UI so it can be tested.

/// "25 kg", "20/side", "2.5 kg/side", "BW".
public func weightText(_ e: Exercise, _ kg: Double) -> String {
    switch e.loadType {
    case .bodyweight: "BW"
    case .plates: "\(fmtKg(kg))/side"
    case .stack: e.perSide ? "\(fmtKg(kg)) kg/side" : "\(fmtKg(kg)) kg"
    }
}

/// "1 × 10 kg each side + sled" for plate-loaded machines.
public func plateLine(_ perSideKg: Double, smallestPlate: Double, sledKg: Double) -> String {
    if perSideKg <= 0 { return sledKg > 0 ? "Empty sled (\(fmtKg(sledKg)) kg)" : "Empty sled" }
    var left = perSideKg
    var parts: [String] = []
    for p in [20, 15, 10, 5, 2.5, 1.25] where p >= smallestPlate {
        let n = Int(left / p + 1e-9)
        if n > 0 { parts.append("\(n) × \(fmtKg(p)) kg"); left -= Double(n) * p }
    }
    return parts.joined(separator: " + ") + " each side" + (sledKg > 0 ? " + \(fmtKg(sledKg)) kg sled" : " + sled")
}

/// A YouTube link or a bare id → the id.
public func parseYouTubeId(_ text: String) -> String? {
    let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
    if t.wholeMatch(of: /[A-Za-z0-9_-]{11}/) != nil { return t }
    return t.firstMatch(of: /(?:v=|youtu\.be\/|shorts\/|embed\/)([A-Za-z0-9_-]{11})/).map { String($0.1) }
}

public func loopLabel(start: Int, end: Int) -> String { end <= 0 ? "LOOP ALL" : "LOOP \(mmss(start))–\(mmss(end))" }

public struct TodayModel {
    public struct Row: Identifiable { public var id: UUID, name: String, scheme: String, kg: String }
    public struct Disc: Identifiable {
        public var date: Day, kind: String, done: Bool
        public var id: Int { date.epoch }
        public var letter: String { DayNames.letters[date.weekday - 1] }
    }
    public var info: TodayInfo
    public var rows: [Row]
    /// "12 sets · ~39 min · ends ~10:39 PM"
    public var meta: String
    public var active: Session?
    public var activeDone = 0
    public var activeTotal = 0
    public var week: [Disc]
    public var streak: Int
    public var days: [PlanDay]
}

extension Repo {
    public func todayModel(override: Int? = nil) -> TodayModel {
        let d = store.data, active = d.active
        let info = todayInfo(override: active?.planDayId ?? override)
        var rows: [TodayModel.Row] = [], time: [TimeModel.Item] = []
        for item in info.day?.items ?? [] {
            guard let e = exercise(item.exerciseId) else { continue }
            let t = target(e, item, week: info.week, deload: info.deload, restart: info.restart)
            rows.append(.init(id: item.id, name: e.name, scheme: schemeText(t.sets, t.repLo, t.repHi, item.restSec, e), kg: weightText(e, t.kg)))
            time.append(.init(sets: t.sets, restSec: item.restSec, perSide: e.unilateral))
        }
        let mins = TimeModel.minutes(time), monday = info.date.monday
        let doneDays = d.finished.map(\.day)
        let week = (0..<7).map { k in
            let kind = d.settings.trainingDays.contains(k + 1) ? d.days.first { $0.weekday == k + 1 }?.kind ?? "rest" : "rest"
            return TodayModel.Disc(date: monday.adding(k), kind: kind, done: doneDays.contains(monday.adding(k)))
        }
        let sets = active?.exercises.flatMap(\.log) ?? []
        return TodayModel(
            info: info, rows: rows,
            meta: "\(time.reduce(0) { $0 + $1.sets }) sets · ~\(mins) min · ends ~\(TimeModel.endText(d.settings.gymStartMin, mins))",
            active: active, activeDone: sets.filter(\.done).count, activeTotal: sets.count,
            week: week, streak: Self.streak(doneDays, thisMonday: monday), days: d.days)
    }

    /// Weeks in a row with at least 4 sessions; this week counts once it gets there.
    static func streak(_ days: [Day], thisMonday: Day) -> Int {
        func count(_ m: Day) -> Int { days.filter { $0 >= m && $0 <= m.adding(6) }.count }
        var n = count(thisMonday) >= 4 ? 1 : 0
        var m = thisMonday.adding(-7)
        while count(m) >= 4 { n += 1; m = m.adding(-7) }
        return n
    }

    public func planMinutes(_ items: [PlanItem]) -> Int {
        TimeModel.minutes(items.map { .init(sets: $0.sets, restSec: $0.restSec, perSide: exercise($0.exerciseId)?.unilateral == true) })
    }
}

/// "3 × 12–15 per side · rest 1 min"
public func schemeText(_ sets: Int, _ lo: Int, _ hi: Int, _ rest: Int, _ e: Exercise?) -> String {
    "\(sets) × \(lo)–\(hi)\(e?.unilateral == true ? " per side" : "") · rest \(restText(rest))"
}

/// One exercise page of a running session.
public struct SessionItem: Identifiable {
    public var se: SessionExercise
    public var e: Exercise
    public var last: [SetLog]
    public var setting: String
    public var pain: Bool
    public var id: UUID { se.id }
    /// Something was logged, but the last done set has no reps-left rating.
    public var needsRir: Bool { se.log.last(where: \.done).map { $0.rir == nil } ?? false }
}

public struct WarmupSet: Equatable { public var title: String, note: String }

extension Repo {
    public func sessionItems(_ sid: Int) -> [SessionItem] {
        let d = store.data
        guard let s = d.sessions[sid] else { return [] }
        return s.exercises.compactMap { se in
            guard let e = exercise(se.exerciseId) else { return nil }
            return SessionItem(se: se, e: e, last: d.lastSets(e.id, excluding: sid), setting: d.machineSettings[e.id] ?? "", pain: d.pain[e.id] != nil)
        }
    }

    public func warmup(_ sid: Int) -> [Move] { routines.warmup[kind(sid)] ?? [] }
    public func cooldown(_ sid: Int) -> [Move] { routines.cooldown[kind(sid)] ?? [] }
    private func kind(_ sid: Int) -> String { store.data.sessions[sid].flatMap { store.data.planDays[$0.planDayId]?.kind } ?? "push" }

    public func warmupSets(_ item: SessionItem) -> [WarmupSet] {
        if item.e.loadType == .bodyweight { return [.init(title: "Easy × 6", note: "Slow, half range"), .init(title: "Easy × 6", note: "Full range")] }
        let half = roundDownToStep(item.se.targetKg / 2, item.e.step > 0 ? item.e.step : 2.5)
        return [.init(title: "Empty × 12", note: item.e.loadType == .plates ? "Empty sled" : "Pin at the top plate"),
                .init(title: "\(weightText(item.e, half)) × 8", note: "Half of today's \(fmtKg(item.se.targetKg))")]
    }

    /// Ticks or unticks a set. Returns the rest to start, or nil when unticking or after the last set of the session.
    public func toggleSet(_ sid: Int, _ seId: UUID, idx: Int) throws -> RestState? {
        var done = false
        try updateSet(sid, seId, idx: idx) { $0.done.toggle(); done = $0.done }
        let items = sessionItems(sid)
        guard done, let i = items.firstIndex(where: { $0.id == seId }) else { return nil }
        let item = items[i]
        func rest(_ sec: Int, _ next: String, _ detail: String, _ setup: String) -> RestState {
            RestState(endsAt: now().addingTimeInterval(Double(sec)), totalSec: sec,
                      title: "\(item.e.shortName) · set \(idx + 1) of \(item.se.log.count) done",
                      next: next, nextDetail: detail, setup: setup, sessionId: sid)
        }
        if let n = item.se.log.first(where: { $0.idx > idx && !$0.done }) {
            return rest(item.se.restSec, "set \(n.idx + 1)", "\(weightText(item.e, n.kg)) × \(item.se.repLo)–\(item.se.repHi)", item.setting)
        }
        guard let n = items.dropFirst(i + 1).first(where: { !$0.se.finished }) else { return nil }
        return rest(90, n.e.shortName, "\(weightText(n.e, n.se.targetKg)) × \(n.se.repLo)–\(n.se.repHi)", n.setting)
    }

    /// The page to go to after finishing an exercise: the next unfinished one, wrapping round; nil = cool-down.
    public static func nextPage(_ items: [SessionItem], after i: Int) -> Int? {
        items.indices.first { $0 > i && !items[$0].se.finished } ?? items.indices.first { $0 != i && !items[$0].se.finished }
    }
}
