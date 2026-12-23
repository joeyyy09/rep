package app.rep.domain

import app.rep.data.LoadType
import app.rep.data.ProgressState
import app.rep.data.Seed
import app.rep.data.Session
import app.rep.domain.Progression.Input
import app.rep.domain.Progression.SetResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeModelTest {
    private val perSide = Seed.UNILATERAL

    private fun day(id: Long, week: Int): Int = TimeModel.minutes(
        Seed.items.filter { it.planDayId == id }.map {
            TimeModel.Item(Weeks.workingSets(it.sets, week, false), it.restSec, it.exerciseId in perSide)
        }
    )

    @Test fun fullWeekMatchesSpec() {
        // Spec: Push A 53 · Pull A 48 · Legs A 47 · Push B 50 · Pull B 52 · Legs B 50
        assertEquals(listOf(53, 48, 47, 50, 52, 50), (1L..6L).map { day(it, 3) })
    }

    @Test fun week1PushA() {
        assertEquals(39, day(1, 1))
        assertEquals("10:39 PM", TimeModel.endText(22 * 60, 39))
    }

    @Test fun allUnderCap() = (1L..6L).forEach { assertTrue(day(it, 3) <= TimeModel.CAP_MIN) }
}

class ScheduleTest {
    private val days = Seed.days
    private val all = setOf(1, 2, 3, 4, 5, 6)

    @Test fun normalWeek() {
        assertEquals("Push A", Schedule.sessionFor(1, days, emptyList(), all)?.name)
        assertEquals("Pull A", Schedule.sessionFor(2, days, listOf(1), all)?.name)
    }

    @Test fun missedMondayRunsPushATuesdayAndDropsAtWeekEnd() {
        assertEquals("Push A", Schedule.sessionFor(2, days, emptyList(), all)?.name)
        // Missed Mon; did Push A, Pull A, Legs A, Push B Tue–Fri. Saturday: Pull B and Legs B left, one day.
        // Most recent group with a session left is legs (Legs A) → drop Legs B, run Pull B.
        assertEquals("Pull B", Schedule.sessionFor(6, days, listOf(1, 2, 3, 4), all)?.name)
    }

    @Test fun dropsMostRecentGroupNotAlwaysLegsB() {
        // Thursday with only Push A and Pull A done: 3 days for 4 sessions. Most recent = pull → drop Pull B.
        assertEquals("Legs A", Schedule.sessionFor(4, days, listOf(1, 2), all)?.name)
    }

    @Test fun nonTrainingDayIsRest() = assertNull(Schedule.sessionFor(7, days, emptyList(), all))
}

class ProgressionTest {
    private fun input(
        sets: List<Pair<Double, Int>>, rir: Int, prev: ProgressState? = null, lo: Int = 8, hi: Int = 10,
        step: Double = 2.5, type: String = LoadType.STACK, pain: Boolean = false, addon: Boolean = false,
    ) = Input("x", type, step, lo, hi, sets.map { SetResult(it.first, it.second) }, rir, prev, pain, addon)

    @Test fun goUpWhenAllTopAndRepsLeft() {
        val s = Progression.next(input(listOf(25.0 to 10, 25.0 to 10), Rir.TWO_THREE))!!
        assertEquals(27.5, s.nextKg, 0.0)
        assertTrue(s.up)
    }

    @Test fun stayWhenLastSetToFailure() {
        val s = Progression.next(input(listOf(25.0 to 10, 25.0 to 10), Rir.ZERO_ONE))!!
        assertEquals(25.0, s.nextKg, 0.0)
    }

    @Test fun stayWhenAnySetBelowTop() {
        val s = Progression.next(input(listOf(25.0 to 10, 25.0 to 9), Rir.FOUR_PLUS))!!
        assertEquals(25.0, s.nextKg, 0.0)
        assertEquals("Stay at 25, beat 9 reps", s.change)
    }

    @Test fun calibrationFollowsWhatHeActuallyUsed() {
        val s = Progression.next(input(listOf(25.0 to 10, 27.5 to 9), Rir.TWO_THREE))!!
        assertEquals(27.5, s.nextKg, 0.0)
    }

    @Test fun backOffAfterTwoSessionsBelowRangeAtSameWeight() {
        val first = Progression.next(input(listOf(25.0 to 7, 25.0 to 6), Rir.ZERO_ONE))!!
        assertEquals(25.0, first.nextKg, 0.0)
        assertEquals(1, first.belowCount)
        val second = Progression.next(input(listOf(25.0 to 7, 25.0 to 6), Rir.ZERO_ONE, prev = first))!!
        assertEquals(22.5, second.nextKg, 0.0) // 25 × 0.9 = 22.5
        assertEquals(0, second.belowCount)
    }

    @Test fun smallStepWidensRangeFirst() {
        // Cable lateral raise 2.5 kg, 12–15: next step is +100%.
        val a = Progression.next(input(listOf(2.5 to 15, 2.5 to 15), Rir.TWO_THREE, lo = 12, hi = 15))!!
        assertEquals(2.5, a.nextKg, 0.0)
        assertEquals(2, a.extraHi)
        assertEquals("2.5 kg · range 12–17", a.change)
        val b = Progression.next(input(listOf(2.5 to 17, 2.5 to 15), Rir.TWO_THREE, prev = a, lo = 12, hi = 15))!!
        assertEquals(2.5, b.nextKg, 0.0)
        val c = Progression.next(input(listOf(2.5 to 17, 2.5 to 17), Rir.TWO_THREE, prev = b, lo = 12, hi = 15))!!
        assertEquals(5.0, c.nextKg, 0.0)
        assertEquals(0, c.extraHi)
    }

    @Test fun smallStepUsesAddonWhenOwned() {
        val a = Progression.next(input(listOf(2.5 to 15, 2.5 to 15), Rir.TWO_THREE, lo = 12, hi = 15, addon = true))!!
        assertEquals(3.75, a.nextKg, 0.0)
    }

    @Test fun painFlagBlocksIncrease() {
        val s = Progression.next(input(listOf(25.0 to 10, 25.0 to 10), Rir.FOUR_PLUS, pain = true))!!
        assertEquals(25.0, s.nextKg, 0.0)
    }

    @Test fun bodyweightAddsARep() {
        val s = Progression.next(input(listOf(0.0 to 15, 0.0 to 15), Rir.TWO_THREE, lo = 10, hi = 15, step = 0.0, type = LoadType.BODYWEIGHT))!!
        assertEquals(1, s.repShift)
    }

    @Test fun platesSmallStepWidensFirst() {
        // Leg press 20/side, step 5 = 25% of the load → widen the range first.
        val s = Progression.next(input(listOf(20.0 to 12, 20.0 to 12), Rir.TWO_THREE, lo = 10, hi = 12, step = 5.0, type = LoadType.PLATES))!!
        assertEquals(20.0, s.nextKg, 0.0)
        assertEquals(2, s.extraHi)
    }

    @Test fun skippedExerciseKeepsState() {
        val prev = ProgressState("x", 30.0)
        assertEquals(prev, Progression.next(input(emptyList(), -1, prev = prev)))
    }

    @Test fun pickingAnotherDayAfterASessionOffersThatDay() {
        fun done(day: Long) = Session(id = day, date = 0, planDayId = day, week = 1, startedAt = day, endedAt = day + 1)
        assertNull(Schedule.doneSession(emptyList(), null))
        assertEquals(1L, Schedule.doneSession(listOf(done(1)), null)?.planDayId)
        assertNull(Schedule.doneSession(listOf(done(1)), 2))
        assertEquals(1L, Schedule.doneSession(listOf(done(1), done(2)), 1)?.planDayId)
        assertEquals(2L, Schedule.doneSession(listOf(done(1), done(2)), null)?.planDayId)
    }

    @Test fun formatting() {
        assertEquals("25", fmtKg(25.0)); assertEquals("27.5", fmtKg(27.5)); assertEquals("3.75", fmtKg(3.75))
        assertEquals(22.5, roundDownToStep(23.0, 2.5), 0.0)
    }
}
