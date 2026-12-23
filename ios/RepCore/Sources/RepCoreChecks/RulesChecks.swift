import Foundation
@testable import RepCore

/// Every case in app/src/test/java/app/rep/domain/RulesTest.kt, under the same names.
func rulesChecks() {
    print("RulesTest.kt: TimeModelTest")
    func day(_ id: Int, _ week: Int) -> Int {
        TimeModel.minutes(Seed.days.first { $0.id == id }!.items.map {
            .init(sets: Weeks.workingSets($0.sets, week: week, deload: false), restSec: $0.restSec, perSide: Seed.unilateral.contains($0.exerciseId))
        })
    }
    test("fullWeekMatchesSpec") { equal((1...6).map { day($0, 3) }, [53, 48, 47, 50, 52, 50]) }
    test("week1PushA") {
        equal(day(1, 1), 39)
        equal(TimeModel.endText(22 * 60, 39), "10:39 PM")
    }
    test("allUnderCap") { for d in 1...6 { check(day(d, 3) <= TimeModel.capMin) } }

    print("RulesTest.kt: ScheduleTest")
    let all: Set = [1, 2, 3, 4, 5, 6]
    func run(_ weekday: Int, _ done: [Int]) -> String? {
        Schedule.sessionFor(weekday: weekday, days: Seed.days, doneThisWeek: done, trainingDays: all)?.name
    }
    test("normalWeek") { equal(run(1, []), "Push A"); equal(run(2, [1]), "Pull A") }
    test("missedMondayRunsPushATuesdayAndDropsAtWeekEnd") { equal(run(2, []), "Push A"); equal(run(6, [1, 2, 3, 4]), "Pull B") }
    test("dropsMostRecentGroupNotAlwaysLegsB") { equal(run(4, [1, 2]), "Legs A") }
    test("nonTrainingDayIsRest") { equal(run(7, []), nil) }

    print("RulesTest.kt: ProgressionTest")
    func next(_ sets: [(Double, Int)], _ rir: Rir?, prev: ProgressState? = nil, lo: Int = 8, hi: Int = 10, step: Double = 2.5,
              type: LoadType = .stack, pain: Bool = false, addon: Bool = false) -> ProgressState? {
        Progression.next(.init(exerciseId: "x", loadType: type, step: step, repLo: lo, repHi: hi, sets: sets.map { .init(kg: $0.0, reps: $0.1) },
                               lastRir: rir, prev: prev, pain: pain, hasAddon: addon))
    }
    test("goUpWhenAllTopAndRepsLeft") {
        let s = next([(25, 10), (25, 10)], .twoThree)!
        equal(s.nextKg, 27.5); check(s.up)
    }
    test("stayWhenLastSetToFailure") { equal(next([(25, 10), (25, 10)], .zeroOne)!.nextKg, 25) }
    test("stayWhenAnySetBelowTop") {
        let s = next([(25, 10), (25, 9)], .fourPlus)!
        equal(s.nextKg, 25); equal(s.change, "Stay at 25, beat 9 reps")
    }
    test("calibrationFollowsWhatHeActuallyUsed") { equal(next([(25, 10), (27.5, 9)], .twoThree)!.nextKg, 27.5) }
    test("backOffAfterTwoSessionsBelowRangeAtSameWeight") {
        let first = next([(25, 7), (25, 6)], .zeroOne)!
        equal(first.nextKg, 25); equal(first.belowCount, 1)
        let second = next([(25, 7), (25, 6)], .zeroOne, prev: first)!
        equal(second.nextKg, 22.5); equal(second.belowCount, 0)
    }
    test("smallStepWidensRangeFirst") {
        let a = next([(2.5, 15), (2.5, 15)], .twoThree, lo: 12, hi: 15)!
        equal(a.nextKg, 2.5); equal(a.extraHi, 2); equal(a.change, "2.5 kg · range 12–17")
        let b = next([(2.5, 17), (2.5, 15)], .twoThree, prev: a, lo: 12, hi: 15)!
        equal(b.nextKg, 2.5)
        let c = next([(2.5, 17), (2.5, 17)], .twoThree, prev: b, lo: 12, hi: 15)!
        equal(c.nextKg, 5); equal(c.extraHi, 0)
    }
    test("smallStepUsesAddonWhenOwned") { equal(next([(2.5, 15), (2.5, 15)], .twoThree, lo: 12, hi: 15, addon: true)!.nextKg, 3.75) }
    test("painFlagBlocksIncrease") { equal(next([(25, 10), (25, 10)], .fourPlus, pain: true)!.nextKg, 25) }
    test("bodyweightAddsARep") { equal(next([(0, 15), (0, 15)], .twoThree, lo: 10, hi: 15, step: 0, type: .bodyweight)!.repShift, 1) }
    test("platesSmallStepWidensFirst") {
        let s = next([(20, 12), (20, 12)], .twoThree, lo: 10, hi: 12, step: 5, type: .plates)!
        equal(s.nextKg, 20); equal(s.extraHi, 2)
    }
    test("skippedExerciseKeepsState") {
        let prev = ProgressState(exerciseId: "x", nextKg: 30)
        equal(next([], nil, prev: prev), prev)
    }
    test("formatting") {
        equal(fmtKg(25), "25"); equal(fmtKg(27.5), "27.5"); equal(fmtKg(3.75), "3.75")
        equal(roundDownToStep(23, 2.5), 22.5)
    }
}
