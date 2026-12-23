import Foundation
@testable import RepCore

private let sample = """
{ "format": "rep-meal-plan", "name": "Sample", "targets": { "kcal": 2000, "protein": 100 },
  "days": [ { "weekday": 1, "note": "Hi", "meals": [
    { "slot": "Breakfast", "time": "8:30 AM", "name": "Oats", "kcal": 520, "protein": 18.5 },
    { "slot": "Dinner", "name": "Rice and eggs", "kcal": 860, "protein": 41, "recipe": "eggs", "tag": "eggs" },
    { "slot": "Lunch", "name": "Eating out", "logLater": true } ] } ],
  "recipes": [ { "id": "eggs", "name": "Eggs", "when": "Fresh", "serving": "4 eggs", "kcal": 355, "protein": 25, "minutes": 8,
    "ingredients": [ { "what": "4 eggs", "kcal": 288, "protein": 24 }, { "what": "1 onion" } ], "steps": [ "Cook." ] } ],
  "quickAdd": [ { "name": "Egg", "kcal": 72, "protein": 6 } ],
  "shopping": [ { "item": "Eggs", "why": "dinner" } ] }
"""

func eatChecks() {
    print("Eat")
    func parse(_ s: String) throws -> MealPlan { try MealPlanParser.parse(Data(s.utf8)) }
    func fails(_ from: String, _ to: String) -> String? { message { _ = try parse(sample.replacingOccurrences(of: from, with: to)) } }

    test("a good plan loads") {
        let p = try parse(sample)
        equal(p.name, "Sample"); equal(p.kcalTarget, 2000); equal(p.days[1]?.meals.count, 3)
        equal(p.days[1]?.meals[0].protein, 18.5); equal(p.days[1]?.meals[0].recipe, nil); equal(p.days[1]?.meals[2].logLater, true)
        equal(p.recipe("eggs")?.ingredients[1], .init(what: "1 onion", kcal: nil, protein: nil))
        equal(try parse("\u{FEFF}" + sample), p, "with a byte-order mark")
    }
    test("the example in README.md loads") {
        let md = String(decoding: try repoFile("README.md"), as: UTF8.self)
        guard let start = md.range(of: "```json\n"), let end = md.range(of: "\n```", range: start.upperBound..<md.endIndex) else { return check(false, "no example") }
        _ = try parse(String(md[start.upperBound..<end.lowerBound]))
    }
    test("bad plans are refused with the reason") {
        equal(message { _ = try parse("hello") }, "That file isn't JSON.")
        equal(message { _ = try parse("[1]") }, "That file isn't JSON.")
        equal(fails("rep-meal-plan", "x"), "That JSON isn't a Rep meal plan (\"format\": \"rep-meal-plan\" is missing).")
        equal(fails("\"days\"", "\"dayz\""), "The plan has no \"days\" list.")
        equal(fails("\"meals\"", "\"mealz\""), "The plan has no \"meals\" list.")
        equal(fails("\"weekday\": 1", "\"weekday\": 8"), "Day 8: weekday must be 1 (Mon) to 7 (Sun).")
        equal(fails("\"recipe\": \"eggs\"", "\"recipe\": \"nope\""), "A meal points to recipe \"nope\", which isn't in \"recipes\".")
        equal(fails("\"slot\": \"Breakfast\", ", ""), "Couldn't read that file: No value for slot")
    }
    test("missing optional parts use defaults, and silly numbers don't crash") {
        let p = try parse(#"{"format":"rep-meal-plan","days":[{"weekday":"2","meals":[{"slot":"A","name":"B","kcal":1e300}]}]}"#)
        equal(p.name, "Meal plan"); equal(p.kcalTarget, 2800); equal(p.proteinTarget, 120); equal(p.days[2]?.meals[0].kcal, 2_147_483_647)
    }
    test("a bad file never replaces a good plan") {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rep-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        let s = MealPlanStore(folder: dir)
        equal(s.plan, nil)
        try s.load(Data(sample.utf8))
        check(message { try s.load(Data("{}".utf8)) } != nil); equal(s.plan?.name, "Sample")
        equal(MealPlanStore(folder: dir).plan, s.plan)
    }
    test("ticks, quick add, eating out and water") {
        let r = try makeRepo(Clock(date("2026-01-05 13:00"))), p = try parse(sample), d = r.today, meals = p.days[1]!.meals
        try r.toggleMeal(meals[0], d)
        try r.quickAdd(.init(name: "Egg", kcal: 72, protein: 6), d)
        var m = r.eatModel(p, d)
        equal(m.kcal, 592); equal(m.protein, 24.5); check(m.eaten(meals[0]) && !m.eaten(meals[1])); equal(m.extras.map(\.name), ["Egg"])
        equal(m.remainingKcal, 2000 - 1380 - 72); equal(m.remainingProtein, 100 - 59.5 - 6)
        try r.toggleMeal(meals[0], d); try r.removeMeal(m.extras[0].id)
        m = r.eatModel(p, d); equal(m.kcal, 0)
        try r.addWater(-1, d); equal(r.eatModel(p, d).water, 0)
        for _ in 0..<25 { try r.addWater(1, d) }
        equal(r.eatModel(p, d).water, 20); equal(r.eatModel(p, d.adding(1)).water, 0); equal(r.eatModel(p, d.adding(1)).meals, [])
        try r.toggleShopping("Eggs", week: d.monday); equal(r.data.shopping[d.monday.epoch], ["Eggs"])
        try r.toggleShopping("Eggs", week: d.monday); equal(r.data.shopping[d.monday.epoch], [])
    }
}

func healthChecks() {
    print("Health")
    let d = Day(date("2026-01-06 12:00"), calendar: utc)
    func s(_ a: String, _ b: String, _ k: SleepSample.Kind = .stage, _ src: String = "watch") -> SleepSample {
        .init(start: date(a), end: date(b), kind: k, source: src)
    }
    func night(_ l: [SleepSample]) -> Double? { HealthMath.nightSleep(d, l, utc).map { $0 / 60 } }

    test("sleep across midnight belongs to the day you wake up") {
        let l = [s("2026-01-05 23:00", "2026-01-06 06:30")]
        equal(night(l), 450); equal(HealthMath.nightSleep(d.adding(-1), l, utc), nil)
        equal(HealthMath.durationText(450 * 60), "7 h 30 min")
    }
    test("no sleep data is nil, not 0") { equal(night([]), nil); equal(night([s("2026-01-06 01:00", "2026-01-06 02:00", .awake)]), nil) }
    test("overlapping samples count once and time awake comes off") {
        equal(night([s("2026-01-05 23:00", "2026-01-06 03:00"), s("2026-01-06 02:00", "2026-01-06 06:00")]), 420)
        equal(night([s("2026-01-05 23:00", "2026-01-06 03:00"), s("2026-01-06 03:00", "2026-01-06 03:20", .awake), s("2026-01-06 03:20", "2026-01-06 06:00")]), 400)
        equal(night([s("2026-01-05 23:00", "2026-01-06 07:00", .asleep), s("2026-01-06 03:00", "2026-01-06 03:30", .awake)]), 450)
    }
    test("phone and watch are not added together; the one with stages wins") {
        equal(night([s("2026-01-05 22:00", "2026-01-06 07:00", .asleep, "phone"), s("2026-01-05 23:00", "2026-01-06 06:00")]), 420)
        equal(night([s("2026-01-05 22:00", "2026-01-06 07:00", .asleep, "a"), s("2026-01-05 23:00", "2026-01-06 06:00", .asleep, "b")]), 540)
    }
    test("naps are left out") {
        equal(night([s("2026-01-05 23:00", "2026-01-06 06:00"), s("2026-01-06 14:00", "2026-01-06 15:00")]), 420)
        equal(night([s("2026-01-05 23:00", "2026-01-06 06:00"), s("2026-01-06 20:00", "2026-01-06 21:00")]), 420)
    }
    test("days follow the local clock, including clock changes") {
        let ny = zone("America/New_York")
        let spring = Day(date("2026-03-08 12:00", ny), calendar: ny), autumn = Day(date("2026-11-01 12:00", ny), calendar: ny)
        equal(HealthMath.dayRange(spring, ny).duration, 23 * 3600); equal(HealthMath.dayRange(autumn, ny).duration, 25 * 3600)
        equal(HealthMath.dayRange(spring, ny).start, date("2026-03-08 00:00", ny))
        equal(HealthMath.nightRange(spring, ny).duration, 23 * 3600)
        // Cairo's clocks go forward at midnight, so the day starts at 1 AM.
        let cairo = zone("Africa/Cairo"), c = Day(date("2026-04-24 12:00", cairo), calendar: cairo)
        equal(HealthMath.dayRange(c, cairo).duration, 23 * 3600)
        equal(HealthMath.lastDays(d, 3), [d.adding(-2), d.adding(-1), d])
    }
    test("daily values leave gaps as nil and averages skip them") {
        let r = [Reading(at: date("2026-01-05 08:00"), value: 60), .init(at: date("2026-01-05 20:00"), value: 64), .init(at: date("2026-01-06 08:00"), value: 58)]
        let days = HealthMath.lastDays(d, 3)
        equal(HealthMath.dailyAverage(days, r, utc).map(\.value), [nil, 62, 58]); equal(HealthMath.dailyLast(days, r, utc).map(\.value), [nil, 64, 58])
        equal(HealthMath.average(HealthMath.dailyAverage(days, r, utc)), 60)
        equal(HealthMath.average(HealthMath.dailyAverage(days, r, utc), except: d), 62)
        equal(HealthMath.average([.init(day: d, value: nil)]), nil)
    }
    test("bodyweight is offered only when newer and different") {
        let at = date("2026-01-06 07:00")
        func offer(_ kg: Double, _ set: Date?, _ have: Double = 70) -> Double? { HealthMath.weightOffer(settingsKg: have, settingsAt: set, latest: .init(at: at, value: kg))?.value }
        equal(offer(70.46, nil), 70.5); equal(offer(70.5, at.addingTimeInterval(-1)), 70.5); equal(offer(70.5, at), nil); equal(offer(70.5, at.addingTimeInterval(60)), nil)
        equal(offer(70.02, nil), nil); equal(offer(3, nil), nil); equal(HealthMath.weightOffer(settingsKg: 70, settingsAt: nil, latest: nil), nil)
        let r = try makeRepo(Clock(date("2026-01-06 09:00")))
        try r.useWeight(.init(at: at, value: 70.5)); equal(r.settings.bodyweight, 70.5); equal(r.settings.bodyweightAt, at)
        try r.updateSettings { $0.bodyweight = 71 }; equal(r.settings.bodyweightAt, date("2026-01-06 09:00"))
    }
    test("workouts: only ones finished after the toggle, each once, with a steady id") {
        let clock = Clock(date("2026-01-05 22:00")), r = try makeRepo(clock)
        _ = try runSession(r, clock, day: 1, reps: \.repLo)
        equal(HealthMath.unsent(r.data).count, 0, "off by default")
        clock.now += 60
        try r.updateSettings { $0.healthSendSince = clock.now }
        equal(HealthMath.unsent(r.data).count, 0, "older sessions stay out")
        clock.now = date("2026-01-06 22:00")
        let sid = try runSession(r, clock, day: 2, reps: \.repLo)
        equal(HealthMath.unsent(r.data).map(\.id), [sid])
        equal(HealthMath.workoutId(r.data.sessions[sid]!), "rep-session-\(Int(date("2026-01-06 22:00").timeIntervalSince1970) * 1000)")
        try r.markSentToHealth(sid); equal(HealthMath.unsent(r.data).count, 0)
    }
}

func miscChecks() {
    print("Rest timer and text")
    test("rest counts from its end time") {
        let t = date("2026-01-05 22:00")
        let r = RestState(endsAt: t + 120, totalSec: 120, title: "", next: "set 2", nextDetail: "", setup: "", sessionId: 1)
        equal(r.leftSec(t), 120); equal(r.leftSec(t + 0.4), 120); equal(r.leftSec(t + 119.5), 1); equal(r.leftSec(t + 500), 0)
        equal(r.adjusted(by: 15, now: t + 60).leftSec(t + 60), 75); equal(r.adjusted(by: 15, now: t + 60).totalSec, 120)
        equal(r.adjusted(by: 15, now: t).totalSec, 135); equal(r.adjusted(by: -15, now: t + 110).leftSec(t + 110), 0)
        equal(r.status(t + 119), .running); equal(r.status(t + 120), .justEnded); equal(r.status(t + 181), .over)
        equal(try JSONDecoder().decode(RestState.self, from: JSONEncoder().encode(r)), r)
    }
    test("plate line") {
        equal(plateLine(10, smallestPlate: 2.5, sledKg: 0), "1 × 10 kg each side + sled")
        equal(plateLine(47.5, smallestPlate: 2.5, sledKg: 45), "2 × 20 kg + 1 × 5 kg + 1 × 2.5 kg each side + 45 kg sled")
        equal(plateLine(0, smallestPlate: 2.5, sledKg: 0), "Empty sled"); equal(plateLine(0, smallestPlate: 2.5, sledKg: 45), "Empty sled (45 kg)")
    }
    test("YouTube links") {
        for l in ["dQw4w9WgXcQ", " https://youtu.be/dQw4w9WgXcQ?t=3 ", "https://www.youtube.com/watch?app=x&v=dQw4w9WgXcQ", "https://youtube.com/shorts/dQw4w9WgXcQ", "https://www.youtube.com/embed/dQw4w9WgXcQ"] {
            equal(parseYouTubeId(l), "dQw4w9WgXcQ", l)
        }
        for l in ["", "hello", "https://example.com", "');alert(1)//"] { equal(parseYouTubeId(l), nil, l) }
    }
    test("text") {
        equal([120, 90, 60, 30, 75].map(restText), ["2 min", "1½ min", "1 min", "30 s", "1:15"])
        equal(loopLabel(start: 5, end: 65), "LOOP 0:05–1:05"); equal(loopLabel(start: 5, end: 0), "LOOP ALL")
        equal(fmtG(18), "18 g"); equal(fmtG(7.5), "7.5 g"); equal(TimeModel.endText(1430, 30), "12:20 AM")
    }
    test("sounds are valid WAV files") {
        for w in [Chime.tone, Chime.silence] {
            equal(String(decoding: w.prefix(4), as: UTF8.self), "RIFF"); equal(w.count % 2, 0)
            let size = w[4..<8].enumerated().reduce(0) { $0 + Int($1.element) << (8 * $1.offset) }
            equal(size, w.count - 8)
        }
        check(Chime.silence.dropFirst(44).allSatisfy { $0 == 0 }); check(Chime.tone.dropFirst(44).contains { $0 != 0 })
    }
}
