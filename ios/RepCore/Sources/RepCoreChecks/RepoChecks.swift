import Foundation
@testable import RepCore

let utc: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!; return c }()
func zone(_ id: String) -> Calendar { var c = utc; c.timeZone = TimeZone(identifier: id)!; return c }
func date(_ s: String, _ c: Calendar = utc) -> Date {
    let f = DateFormatter()
    f.calendar = c; f.timeZone = c.timeZone; f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd HH:mm"
    return f.date(from: s)!
}

final class Clock { var now: Date; init(_ d: Date) { now = d } }

func makeRepo(_ clock: Clock, url: URL? = nil) throws -> Repo {
    Repo(store: try Store(url: url), library: try Seed.exercises(repoFile("data/exercises.json")),
         routines: try Routines.parse(repoFile("data/warmup-cooldown.json")), now: { clock.now }, calendar: { utc })
}

/// Logs every set of a session with the same reps above the bottom of the range, then ends it.
func runSession(_ r: Repo, _ clock: Clock, day: Int, reps: (SessionExercise) -> Int, rir: Rir = .twoThree) throws -> Int {
    let sid = try r.startSession(dayId: day)
    for se in r.data.sessions[sid]!.exercises {
        for s in se.log { try r.updateSet(sid, se.id, idx: s.idx) { $0.done = true; $0.reps = reps(se); $0.rir = rir } }
    }
    clock.now += 45 * 60
    _ = try r.endSession(sid)
    return sid
}

func repoChecks() throws {
    print("Today, sessions and plan")
    let monday = date("2026-01-05 22:00") // a Monday

    test("day arithmetic") {
        equal(Day(monday, calendar: utc).weekday, 1)
        equal(Day(monday, calendar: utc).epoch, Int(monday.timeIntervalSince1970) / 86400)
        equal(Day(epoch: 0).weekday, 4)
        equal(Day(date("2028-02-29 10:00"), calendar: utc).dayOfMonth, 29)
        equal(Day(date("2026-01-11 10:00"), calendar: utc).monday, Day(monday, calendar: utc))
        for e in stride(from: -1000, to: 40000, by: 37) { equal(Day(Day(epoch: e).at(hour: 12, utc), calendar: utc).epoch, e) }
        // 1 AM UTC on Tuesday is still Monday in New York.
        equal(Day(date("2026-01-06 01:00"), calendar: zone("America/New_York")).weekday, 1)
    }
    test("defaults are neutral") {
        let s = Settings()
        equal(s.bodyweight, 70); equal(s.goal, 70); check(!s.healthConnected && s.healthSendSince == nil)
    }
    test("first day: Push A at start weights, 2 sets each") {
        let r = try makeRepo(Clock(monday)), m = r.todayModel()
        equal(m.info.day?.name, "Push A"); equal(m.info.week, 1); check(!m.info.shifted)
        equal(m.meta, "12 sets · ~39 min · ends ~10:39 PM")
        equal(m.rows.map(\.kg), ["25 kg", "15 kg", "20 kg", "2.5 kg/side", "15 kg", "10 kg"])
        equal(m.rows[3].scheme, "2 × 12–15 per side · rest 1 min")
        equal(m.week.map(\.kind), ["push", "pull", "legs", "push", "pull", "legs", "rest"])
        equal(m.streak, 0)
    }
    test("a missed Monday shifts the week") {
        let r = try makeRepo(Clock(date("2026-01-06 21:00")))
        equal(r.todayInfo().day?.name, "Push A"); check(r.todayInfo().shifted)
    }
    test("starting twice resumes the same session") {
        let r = try makeRepo(Clock(monday)), a = try r.startSession(dayId: 1)
        equal(try r.startSession(dayId: 2), a)
        equal(r.data.settings.programStart, Day(monday, calendar: utc))
        equal(r.todayModel().activeTotal, 12)
    }
    test("a finished session moves weights on, and shows in the summary") {
        let clock = Clock(monday), r = try makeRepo(clock)
        let sid = try runSession(r, clock, day: 1, reps: \.repHi)
        equal(r.data.progress["chestpress"]?.nextKg, 27.5)
        let s = r.summary(sid)!
        equal(s.minutes, 45); equal(s.workingSets, 12); equal(s.exercisesLogged, 6); check(s.baseline); equal(s.records, [])
        equal(s.next.first?.change, "+2.5 kg → 27.5"); equal(s.next.first?.day, "Mon"); equal(s.next[1].day, "Thu")
        // 25×10 + 15×10 + 20×15 + 2.5×15×2 sides + 15×12 + 10×15, two sets each
        equal(s.kgLifted, 2 * (250 + 150 + 300 + 75 + 180 + 150))
        let t = r.todayInfo()
        equal(t.doneToday?.id, sid); equal(t.day?.name, "Push A")
        // Choosing another day afterwards offers that day, instead of calling it done.
        equal(r.todayInfo(override: 2).doneToday, nil); equal(r.todayInfo(override: 2).day?.name, "Pull A")
    }
    test("a heavier second session is a record, with last time's sets alongside") {
        let clock = Clock(monday), r = try makeRepo(clock)
        _ = try runSession(r, clock, day: 1, reps: \.repHi)
        clock.now = date("2026-01-06 22:00")
        let sid = try r.startSession(dayId: 1), first = r.sessionItems(sid)[0]
        equal(first.se.targetKg, 27.5); check(!first.se.calibration); equal(first.last.map(\.kg), [25, 25])
        try r.updateSet(sid, first.id, idx: 0) { $0.done = true }
        _ = try r.endSession(sid)
        equal(r.summary(sid)?.records, ["Chest press: 27.5 kg"])
        equal(r.data.progress["pecdeck"]?.lastSessionId, 1, "untouched exercises are skipped")
    }
    test("ending with nothing logged discards the session") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1)
        equal(try r.endSession(sid), false); check(r.data.sessions.isEmpty)
    }
    test("rating a set moves the next one only while calibrating") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1), se = r.sessionItems(sid)[0].id
        try r.rate(sid, se, idx: 0, .fourPlus); equal(r.sessionItems(sid)[0].se.log[1].kg, 27.5)
        try r.rate(sid, se, idx: 0, .zeroOne); equal(r.sessionItems(sid)[0].se.log[1].kg, 22.5)
        try r.updateSet(sid, se, idx: 1) { $0.done = true }
        try r.rate(sid, se, idx: 0, .fourPlus); equal(r.sessionItems(sid)[0].se.log[1].kg, 22.5, "a done set stays put")
    }
    test("ticking sets starts the right rest") {
        let clock = Clock(monday), r = try makeRepo(clock), sid = try r.startSession(dayId: 1), items = r.sessionItems(sid)
        try r.setMachineSetting("shoulderpress", "Seat 3")
        let a = try r.toggleSet(sid, items[0].id, idx: 0)!
        equal(a.totalSec, 120); equal(a.next, "set 2"); equal(a.nextDetail, "25 kg × 8–10"); equal(a.title, "Chest press · set 1 of 2 done")
        equal(a.endsAt, monday.addingTimeInterval(120))
        let b = try r.toggleSet(sid, items[0].id, idx: 1)!
        equal(b.totalSec, 90); equal(b.next, "Shoulder press"); equal(b.setup, "Seat 3")
        equal(try r.toggleSet(sid, items[0].id, idx: 1), nil, "unticking")
        _ = try r.toggleSet(sid, items[5].id, idx: 0)
        equal(try r.toggleSet(sid, items[5].id, idx: 1), nil, "last set of the session")
        check(r.sessionItems(sid)[0].needsRir)
    }
    test("page order after finishing exercises") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1)
        for i in [1, 2, 5] { try r.finishExercise(sid, r.sessionItems(sid)[i].id) }
        equal(Repo.nextPage(r.sessionItems(sid), after: 0), 3); equal(Repo.nextPage(r.sessionItems(sid), after: 5), 0)
        for i in [0, 3, 4] { try r.finishExercise(sid, r.sessionItems(sid)[i].id) }
        equal(Repo.nextPage(r.sessionItems(sid), after: 4), nil)
    }
    test("swap for today, with a pain flag") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1)
        try r.swap(sid, r.sessionItems(sid)[0].id, to: "inclinepress", replaceInPlan: false, pain: true)
        let i = r.sessionItems(sid)[0]
        equal(i.e.id, "inclinepress"); equal(i.se.replacedId, "chestpress"); equal(i.se.log.count, 2); equal(i.se.log[0].kg, i.e.startKg)
        check(r.data.pain["chestpress"] != nil); equal(r.data.planDays[1]?.items[0].exerciseId, "chestpress")
        equal(r.data.sessions[sid]?.swaps, ["chestpress→inclinepress"])
        try r.clearPain("chestpress"); check(r.data.pain.isEmpty)
    }
    test("replace in plan, after an earlier swap") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1), id = r.sessionItems(sid)[0].id
        try r.swap(sid, id, to: "inclinepress", replaceInPlan: false, pain: false)
        try r.swap(sid, id, to: "pecdeck", replaceInPlan: true, pain: false)
        equal(r.data.planDays[1]?.items[0].exerciseId, "pecdeck"); equal(r.sessionItems(sid)[0].se.replacedId, nil)
        // Pec deck is now in the session twice; each keeps its own sets.
        try r.updateSet(sid, id, idx: 0) { $0.done = true }
        equal(r.sessionItems(sid).filter { $0.e.id == "pecdeck" }.map { $0.se.log.filter(\.done).count }, [1, 0])
    }
    test("postpone swaps with the next exercise") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1)
        try r.postpone(sid, r.sessionItems(sid)[0].id)
        equal(r.sessionItems(sid).prefix(2).map(\.e.id), ["shoulderpress", "chestpress"])
        try r.postpone(sid, r.sessionItems(sid)[5].id); equal(r.sessionItems(sid)[5].e.id, "ohext")
    }
    test("deload is offered in week 8, lightens the week and doesn't change progression") {
        let clock = Clock(monday), r = try makeRepo(clock)
        _ = try runSession(r, clock, day: 1, reps: \.repHi)
        clock.now = date("2026-02-23 22:00")
        check(r.todayInfo().deloadOffer); equal(r.todayInfo().week, 8); check(r.todayInfo().restartOffer)
        try r.acceptDeload()
        let sid = try r.startSession(dayId: 1), se = r.sessionItems(sid)[0].se
        equal(se.targetKg, 15); equal(se.sets, 2); equal(se.reason, "Deload week: lighter on purpose") // 27.5 × 0.6 = 16.5 → 15
        try r.updateSet(sid, se.id, idx: 0) { $0.done = true; $0.reps = 10; $0.rir = .fourPlus }
        _ = try r.endSession(sid)
        equal(r.data.progress["chestpress"]?.nextKg, 27.5)
    }
    test("restart offer after a week off, once per week") {
        let clock = Clock(monday), r = try makeRepo(clock)
        _ = try runSession(r, clock, day: 1, reps: \.repHi)
        clock.now = date("2026-01-12 22:00")
        check(r.todayInfo().restartOffer && !r.todayInfo().deloadOffer)
        try r.dismissOffers(); check(!r.todayInfo().restartOffer)
        try r.acceptRestart(); equal(r.todayModel().rows[0].kg, "22.5 kg") // 27.5 × 0.9 = 24.75
    }
    test("three back-offs last week offer a deload") {
        let clock = Clock(date("2026-01-14 22:00")), r = try makeRepo(clock)
        try r.store.write { d in
            d.settings.programStart = Day(monday, calendar: utc)
            for id in ["a", "b", "c"] { d.progress[id] = ProgressState(exerciseId: id, nextKg: 1, backoffDay: Day(date("2026-01-08 12:00"), calendar: utc)) }
        }
        check(r.todayInfo().deloadOffer)
    }
    test("full sets from week 3, and the streak counts weeks of 4") {
        let clock = Clock(monday), r = try makeRepo(clock)
        for w in 0..<2 { for d in 0..<4 {
            clock.now = date("2026-01-05 22:00").addingTimeInterval(Double(w * 7 + d) * 86400)
            _ = try runSession(r, clock, day: d + 1, reps: \.repLo)
        } }
        clock.now = date("2026-01-19 20:00")
        let m = r.todayModel()
        equal(m.info.week, 3); equal(m.streak, 2); equal(m.rows[0].scheme, "4 × 8–10 · rest 2 min")
        equal(m.meta, "18 sets · ~53 min · ends ~10:53 PM")
    }
    test("missing machines are swapped out of the plan and the swap lists") {
        let r = try makeRepo(Clock(monday))
        try r.applyAvailability(missing: ["chestpress", "inclinepress"])
        equal(r.data.planDays[1]?.items[0].exerciseId, "pecdeck"); equal(r.data.planDays[4]?.items[0].exerciseId, "pecdeck")
        equal(r.exercise("chestpress")?.available, false); equal(r.exercise("pecdeck")?.available, true)
    }
    test("warm-up sets on the first machine") {
        let r = try makeRepo(Clock(monday)), sid = try r.startSession(dayId: 1)
        equal(r.warmupSets(r.sessionItems(sid)[0]), [.init(title: "Empty × 12", note: "Pin at the top plate"), .init(title: "12.5 kg × 8", note: "Half of today's 25")])
        equal(r.warmup(sid).first?.name, "Easy cardio"); equal(r.cooldown(sid).count, 2)
    }
    test("own video and loop") {
        let r = try makeRepo(Clock(monday))
        try r.setLoop("calf", start: 5, end: 20); equal(r.exercise("calf")?.loopEnd, 20)
        try r.replaceVideo("calf", with: "abcdefghijk"); equal(r.exercise("calf")?.videoId, "abcdefghijk"); equal(r.exercise("calf")?.loopEnd, 0)
    }

    print("Storage")
    test("everything survives closing and reopening the file") {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rep-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        let url = dir.appendingPathComponent("rep.db"), clock = Clock(monday)
        var saved: RepData
        do {
            let r = try makeRepo(clock, url: url)
            _ = try runSession(r, clock, day: 1, reps: \.repLo)
            let sid = try r.startSession(dayId: 2)
            try r.setPhase(sid, .train, idx: 3)
            try r.updateSettings { $0.trainingDays = [1, 3, 5]; $0.bodyweight = 72 }
            try r.quickAdd(.init(name: "Egg", kcal: 72, protein: 6), r.today)
            try r.addWater(3, r.today); try r.toggleShopping("Eggs", week: r.today.monday)
            try r.setMachineSetting("calf", "Pin 4"); try r.setLoop("calf", start: 1, end: 9)
            try r.editDay(3) { $0.items.removeLast() }
            try r.swap(sid, r.sessionItems(sid)[0].id, to: "straightarm", replaceInPlan: false, pain: true)
            saved = r.data
        }
        let again = try Store(url: url)
        equal(again.data, saved)
        equal(again.data.active?.currentIdx, 3)
        equal(again.data.settings.bodyweightAt, clock.now)
        // Deleting is saved too.
        try again.write { d in d.meals = [:]; d.pain = [:] }
        equal(try Store(url: url).data, again.data)
    }
    test("a change that throws leaves nothing behind") {
        let r = try makeRepo(Clock(monday)), before = r.data
        struct Stop: Error {}
        check(message { try r.store.write { d in d.settings.goal = 99; throw Stop() } } != nil)
        equal(r.data, before)
    }
    test("a file that isn't a database is reported, not wiped") {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("rep-\(UUID().uuidString).db")
        defer { try? FileManager.default.removeItem(at: url) }
        let junk = Data(repeating: 65, count: 4096)
        try junk.write(to: url)
        check(message { _ = try Store(url: url) } != nil)
        equal(try Data(contentsOf: url), junk)
    }
}
