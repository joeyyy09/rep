package app.rep.domain

import app.rep.data.LoadType
import app.rep.data.PlanDay
import app.rep.data.ProgressState
import app.rep.data.Session
import kotlin.math.floor
import kotlin.math.roundToInt

/** "25", "27.5", "2.5". */
fun fmtKg(kg: Double): String =
    if (kg == floor(kg)) kg.toInt().toString() else ((kg * 100).roundToInt() / 100.0).toString().trimEnd('0').trimEnd('.')

fun roundDownToStep(kg: Double, step: Double): Double =
    if (step <= 0) kg else (floor(kg / step + 1e-9) * step).coerceAtLeast(0.0)

/** One formula everywhere: Today, Plan, the day editor. */
object TimeModel {
    const val WARMUP_MIN = 13.0 // 10 min warm-up + 3 min for 2 warm-up sets
    const val CHANGEOVER_MIN = 1.5
    const val CAP_MIN = 55

    data class Item(val sets: Int, val restSec: Int, val perSide: Boolean)

    fun minutes(items: List<Item>): Int {
        if (items.isEmpty()) return 0
        var m = WARMUP_MIN
        for (e in items) m += e.sets * (if (e.perSide) 1.5 else 0.75) + (e.sets - 1).coerceAtLeast(0) * e.restSec / 60.0
        m += CHANGEOVER_MIN * (items.size - 1)
        return m.roundToInt()
    }

    /** "10:39 PM" for a start of 22:00 and 39 minutes. */
    fun endText(startMin: Int, minutes: Int): String {
        val t = (startMin + minutes) % (24 * 60)
        val h24 = t / 60
        val h = ((h24 + 11) % 12) + 1
        return "%d:%02d %s".format(h, t % 60, if (h24 < 12) "AM" else "PM")
    }
}

/** Program weeks: ramp-in, deload. */
object Weeks {
    fun weekNumber(mondayEpochDay: Long, programStart: Long): Int =
        if (programStart < 0) 1 else ((mondayEpochDay - programStart) / 7 + 1).toInt().coerceAtLeast(1)

    fun isRampIn(week: Int) = week <= 2
    fun isDeloadWeek(week: Int) = week % 8 == 0
    fun workingSets(planSets: Int, week: Int, deload: Boolean): Int = when {
        deload -> minOf(2, planSets)
        isRampIn(week) -> minOf(2, planSets)
        else -> planSets
    }
}

/**
 * Missed days: run the next session in order; nothing doubles up. Sunday stays rest, so when the
 * sessions left outnumber the training days left, drop the one whose muscle group was trained most recently.
 */
object Schedule {
    /**
     * @param weekday today, 1 = Monday … 7 = Sunday
     * @param doneThisWeek plan day ids finished this week, oldest first
     * @return the session to run today, or null for a rest day / week complete.
     */
    fun sessionFor(weekday: Int, days: List<PlanDay>, doneThisWeek: List<Long>, trainingDays: Set<Int>): PlanDay? {
        if (weekday !in trainingDays) return null
        val order = days.filter { it.kind != "rest" }.sortedBy { it.seq }
        val remaining = order.filter { it.id !in doneThisWeek }.toMutableList()
        val daysLeft = trainingDays.count { it >= weekday }
        val doneKinds = doneThisWeek.mapNotNull { id -> days.firstOrNull { it.id == id }?.kind }
        while (remaining.size > daysLeft && remaining.isNotEmpty()) {
            val recentKind = doneKinds.asReversed().firstOrNull { k -> remaining.any { it.kind == k } }
            val victim = if (recentKind != null) remaining.last { it.kind == recentKind } else remaining.last()
            remaining.remove(victim)
        }
        return remaining.firstOrNull()
    }

    /**
     * @param finishedToday sessions finished today, oldest first
     * @param picked the plan day picked with "Do a different day", or null
     * @return the session to show as done, or null if the picked day can still be started.
     */
    fun doneSession(finishedToday: List<Session>, picked: Long?): Session? =
        finishedToday.lastOrNull { picked == null || it.planDayId == picked }
}

/** Reps-left chip on the last set. */
object Rir {
    const val FOUR_PLUS = 0
    const val TWO_THREE = 1
    const val ZERO_ONE = 2
    val labels = listOf("4+", "2–3", "0–1")
}

/** Double progression, keyed by exercise. Runs when a session is saved. */
object Progression {
    data class SetResult(val kg: Double, val reps: Int)

    data class Input(
        val exerciseId: String,
        val loadType: String,
        val step: Double,
        val repLo: Int,
        val repHi: Int,
        /** Done working sets, in order. */
        val sets: List<SetResult>,
        val lastRir: Int,
        val prev: ProgressState?,
        val pain: Boolean,
        val hasAddon: Boolean,
        val sessionId: Long = 0,
        val today: Long = 0,
    )

    fun next(i: Input): ProgressState? {
        if (i.sets.isEmpty()) return i.prev // skipped, not failed
        val prev = i.prev
        val shift = prev?.repShift ?: 0
        val extra = prev?.extraHi ?: 0
        val lo = i.repLo + shift
        val hi = i.repHi + shift + extra
        val base = i.sets.last().kg
        val allTop = i.sets.all { it.reps >= hi }
        val anyBelow = i.sets.any { it.reps < lo }
        val rirOk = i.lastRir == Rir.FOUR_PLUS || i.lastRir == Rir.TWO_THREE
        val bw = i.loadType == LoadType.BODYWEIGHT
        val w = fmtKg(base)
        val lastReps = i.sets.last().reps

        fun state(kg: Double, reason: String, change: String, up: Boolean = false, extraHi: Int = extra,
                  repShift: Int = shift, below: Int = 0, backoff: Long = prev?.backoffDay ?: -1) =
            ProgressState(i.exerciseId, kg, extraHi, repShift, below, reason, change, up, i.sessionId, backoff)

        if (allTop && rirOk) {
            if (i.pain) return state(base, "Flagged: no increases until you clear it in Plan", "Stay at $w (flagged)")
            if (bw) {
                val n = hi + 1
                return state(base, "Up a rep: $hi on every set with reps to spare. Aim for ${lo + 1}–$n", "+1 rep → ${lo + 1}–$n", up = true, repShift = shift + 1)
            }
            val bigStep = base > 0 && i.step > 0.10 * base
            if (bigStep) {
                val addon = i.step / 2
                if (i.hasAddon) {
                    val kg = base + addon
                    return state(kg, "Add the ${fmtKg(addon)} kg add-on: ${fmtKg(kg)} kg", "+${fmtKg(addon)} kg add-on → ${fmtKg(kg)}", up = true)
                }
                if (extra == 0) {
                    val newHi = hi + 2
                    return state(base, "Stay at $w kg: aim for $newHi before the jump to ${fmtKg(base + i.step)}", "$w kg · range $lo–$newHi", extraHi = 2)
                }
            }
            val kg = base + i.step
            return state(kg, "Up ${fmtKg(i.step)} kg: $hi on every set with reps to spare", "+${fmtKg(i.step)} kg → ${fmtKg(kg)}", up = true, extraHi = 0)
        }

        if (anyBelow) {
            val sameWeight = prev != null && prev.nextKg == base
            val below = if (sameWeight) prev!!.belowCount + 1 else 1
            if (below >= 2 && !bw) {
                val kg = roundDownToStep(base * 0.9, i.step)
                return state(kg, "Two tough sessions: drop to ${fmtKg(kg)} kg and rebuild", "−10% → ${fmtKg(kg)}", extraHi = 0, below = 0, backoff = i.today)
            }
            return state(base, if (bw) "Stay: beat $lastReps reps on one set" else "Stay at $w kg, beat last time by a rep", "Stay at $w, beat $lastReps reps", below = below)
        }

        if (allTop) {
            // Top of the range everywhere but the last set was at 0–1 reps left (or not rated).
            return state(base, "Stay at $w kg: that was close to max, own it first", "Stay at $w")
        }
        val weakest = i.sets.filter { it.reps < hi }.minOf { it.reps }
        val reason = if (bw) "Stay: beat $weakest reps on one set" else "Stay at $w kg, beat last time by a rep"
        return state(base, reason, if (bw) "Stay, beat $weakest reps" else "Stay at $w, beat $weakest reps")
    }
}
