import Foundation
@testable import RepCore

func seedChecks() throws {
    print("Seed data")
    let library = try Seed.exercises(repoFile("data/exercises.json"))
    let routines = try Routines.parse(repoFile("data/warmup-cooldown.json"))
    let kotlin = String(decoding: try repoFile("app/src/main/java/app/rep/data/Seed.kt"), as: UTF8.self)

    test("library loads, with a usable video and swaps for every exercise") {
        equal(library.count, 31)
        let ids = Set(library.map(\.id))
        equal(ids.count, 31)
        for e in library {
            equal(parseYouTubeId(e.videoId), e.videoId, e.id)
            check(e.muscle != "other" && !e.muscles.isEmpty, "\(e.id) has no metadata")
            check(!e.steps.isEmpty && !e.setup.isEmpty && !e.mistakes.isEmpty, "\(e.id) has no instructions")
            check(!e.swaps.isEmpty && e.swaps.allSatisfy(ids.contains) && !e.swaps.contains(e.id), "\(e.id) swaps")
            check(e.step > 0 || e.loadType == .bodyweight, "\(e.id) step")
        }
        for d in Seed.days { for i in d.items { check(ids.contains(i.exerciseId), i.exerciseId) } }
    }
    test("weekly program is the one in Seed.kt") {
        let parts = kotlin.matches(of: /listOf\("(\w+)", (\d+), (\d+), (\d+), (\d+)\)/).map { "\($0.1) \($0.2) \($0.3) \($0.4) \($0.5)" }
        equal(Seed.days.flatMap(\.items).map { "\($0.exerciseId) \($0.sets) \($0.repLo) \($0.repHi) \($0.restSec)" }, parts)
        let days = kotlin.matches(of: /PlanDay\((\d), (\d), "([^"]*)", "([^"]*)", "([^"]*)", (\d)\)/).map { "\($0.1) \($0.2) \($0.3) \($0.4) \($0.5) \($0.6)" }
        equal(Seed.days.map { "\($0.id) \($0.weekday) \($0.name) \($0.kind) \($0.focus) \($0.seq)" }, days)
    }
    test("names, muscles and swaps are the ones in Seed.kt") {
        let meta = kotlin.matches(of: /"(\w+)" to Meta\("([^"]*)", "([^"]*)", "([^"]*)"\)/)
        equal(meta.count, library.count)
        for m in meta {
            let e = library.first { $0.id == String(m.1) }
            equal([e?.shortName, e?.muscle, e?.muscles], [String(m.2), String(m.3), String(m.4)], String(m.1))
        }
        for g in kotlin.matches(of: /"(\w+)" to listOf\(("[^)]*)\)/) {
            let ids = g.2.split(separator: ",").map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " \"")) }
            for e in library where e.muscle == String(g.1) { equal(e.swaps, ids.filter { $0 != e.id }, e.id) }
        }
        let uni = kotlin.firstMatch(of: /UNILATERAL = setOf\(([^)]*)\)/)!.1
        equal(Seed.unilateral, Set(uni.split(separator: ",").map { $0.trimmingCharacters(in: CharacterSet(charactersIn: " \"")) }))
    }
    test("routines load, and timed moves are read as seconds") {
        for k in ["push", "pull", "legs"] {
            equal(routines.warmup[k]?.first?.seconds, 300, k)
            check(routines.cooldown[k]!.allSatisfy { $0.seconds > 0 }, k)
        }
        func move(_ a: String) -> Move { Move(name: "", amount: a, how: "") }
        equal(move("30 s each side").seconds, 30); check(move("30 s each leg").perSide)
        equal(move("2 × 20 s").seconds, 0); equal(move("15 reps").seconds, 0)
    }
}
