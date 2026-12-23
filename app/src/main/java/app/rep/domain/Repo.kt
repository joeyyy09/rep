package app.rep.domain

import androidx.room.withTransaction
import app.rep.data.Exercise
import app.rep.data.LoadType
import app.rep.data.MachineSetting
import app.rep.data.PainFlag
import app.rep.data.PlanDay
import app.rep.data.PlanItem
import app.rep.data.Prefs
import app.rep.data.ProgressState
import app.rep.data.RepDb
import app.rep.data.Session
import app.rep.data.SessionExercise
import app.rep.data.SetLog
import app.rep.data.Settings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** What Today shows. */
data class TodayInfo(
    val date: LocalDate,
    val week: Int,
    /** Session to run today, or null on a rest day / week done. */
    val day: PlanDay?,
    /** True when the session isn't today's usual one ("Tue · running Push A"). */
    val shifted: Boolean,
    /** Finished today. When another day was picked, only a session of that day counts. */
    val doneToday: Session?,
    val doneThisWeek: List<Long>,
    val deloadOffer: Boolean,
    val restartOffer: Boolean,
    val deload: Boolean,
    val restart: Boolean,
)

data class Summary(
    val session: Session,
    val day: PlanDay?,
    val minutes: Int,
    val workingSets: Int,
    val kgLifted: Double,
    val exercisesLogged: Int,
    val baseline: Boolean,
    val records: List<String>,
    val next: List<NextLine>,
)

data class NextLine(val name: String, val day: String, val change: String, val up: Boolean)

class Repo(val db: RepDb, val prefs: Prefs) {
    private val ex = db.exercises()
    private val plan = db.plan()
    private val sessions = db.sessions()
    private val state = db.state()

    // ---- Today ----------------------------------------------------------------------------

    suspend fun today(date: LocalDate = LocalDate.now(), override: Long? = null): TodayInfo {
        val s = prefs.now()
        val monday = date.monday().toEpochDay()
        val week = Weeks.weekNumber(monday, s.programStart)
        val finished = sessions.finishedNow()
        val thisWeek = finished.filter { it.date >= monday && it.date <= monday + 6 }.sortedBy { it.startedAt }
        val doneIds = thisWeek.map { it.planDayId }
        val days = plan.daysNow()
        val doneToday = Schedule.doneSession(thisWeek.filter { it.date == date.toEpochDay() }, override)
        val day = when {
            override != null -> days.firstOrNull { it.id == override }
            doneToday != null -> days.firstOrNull { it.id == doneToday.planDayId }
            else -> Schedule.sessionFor(date.dayOfWeek.value, days, doneIds, s.trainingDays)
        }
        val last = finished.firstOrNull()
        val longBreak = last != null && date.toEpochDay() - last.date >= 7
        val backoffs = db.state().allNow().count { it.backoffDay >= monday - 7 && it.backoffDay < monday }
        val deloadDue = s.programStart >= 0 && (Weeks.isDeloadWeek(week) || backoffs >= 3)
        val dismissed = s.dismissedOfferWeek == monday
        return TodayInfo(
            date = date, week = week, day = day,
            shifted = day != null && day.weekday != date.dayOfWeek.value,
            doneToday = doneToday, doneThisWeek = doneIds,
            deloadOffer = deloadDue && s.deloadWeek != monday && !dismissed,
            restartOffer = longBreak && s.restartWeek != monday && !dismissed,
            deload = s.deloadWeek == monday,
            restart = s.restartWeek == monday,
        )
    }

    suspend fun acceptDeload(date: LocalDate) = prefs.update { it.copy(deloadWeek = date.monday().toEpochDay()) }
    suspend fun acceptRestart(date: LocalDate) = prefs.update { it.copy(restartWeek = date.monday().toEpochDay()) }
    suspend fun dismissOffers(date: LocalDate) = prefs.update { it.copy(dismissedOfferWeek = date.monday().toEpochDay()) }

    /** Today's target for one plan item: weight, sets, reps and the reason line. */
    data class Target(val kg: Double, val sets: Int, val repLo: Int, val repHi: Int, val calibration: Boolean, val reason: String)

    suspend fun target(e: Exercise, item: PlanItem, week: Int, deload: Boolean, restart: Boolean): Target {
        val st = state.get(e.id)
        val pain = state.painFor(e.id) != null
        var kg = st?.nextKg ?: e.startKg
        val sets = Weeks.workingSets(item.sets, week, deload)
        val lo = item.repLo + (st?.repShift ?: 0)
        val hi = item.repHi + (st?.repShift ?: 0) + (st?.extraHi ?: 0)
        var reason = when {
            st == null -> "First session: pick a weight that leaves 3–4 reps in the tank"
            pain -> "Flagged: no increases until you clear it in Plan"
            st.reason.isNotBlank() -> st.reason
            Weeks.isRampIn(week) -> "Week $week: 2 sets while you learn the machines"
            else -> "Stay at ${fmtKg(kg)} kg, beat last time by a rep"
        }
        if (deload) { kg = roundDownToStep(kg * 0.6, e.step); reason = "Deload week: lighter on purpose" }
        else if (restart) { kg = roundDownToStep(kg * 0.9, e.step); reason = "Welcome back: 90% this week" }
        return Target(kg, sets, lo, hi, st == null, reason)
    }

    // ---- Session --------------------------------------------------------------------------

    suspend fun startSession(dayId: Long, date: LocalDate = LocalDate.now()): Long = db.withTransaction {
        sessions.active()?.let { return@withTransaction it.id }
        var s = prefs.now()
        val monday = date.monday().toEpochDay()
        if (s.programStart < 0) {
            prefs.update { it.copy(programStart = monday) }
            s = prefs.now()
        }
        val week = Weeks.weekNumber(monday, s.programStart)
        val deload = s.deloadWeek == monday
        val restart = s.restartWeek == monday
        val sid = sessions.insert(
            Session(date = date.toEpochDay(), planDayId = dayId, week = week, startedAt = System.currentTimeMillis(),
                deload = deload, loadFactor = if (restart) 0.9 else 1.0)
        )
        val items = plan.itemsNow(dayId)
        val list = items.mapNotNull { item ->
            val e = ex.get(item.exerciseId) ?: return@mapNotNull null
            val t = target(e, item, week, deload, restart)
            SessionExercise(sessionId = sid, exerciseId = e.id, ord = item.ord, sets = t.sets, repLo = t.repLo, repHi = t.repHi,
                restSec = item.restSec, targetKg = t.kg, calibration = t.calibration, reason = t.reason)
        }
        sessions.insertExercises(list)
        sessions.insertSets(list.flatMap { se -> prefillSets(sid, se) })
        sid
    }

    private fun prefillSets(sid: Long, se: SessionExercise) = (0 until se.sets).map { i ->
        SetLog(sessionId = sid, exerciseId = se.exerciseId, idx = i, kg = se.targetKg, reps = se.repLo)
    }

    suspend fun setPhase(sid: Long, phase: String, idx: Int? = null) {
        val s = sessions.get(sid) ?: return
        sessions.update(s.copy(phase = phase, currentIdx = idx ?: s.currentIdx))
    }

    suspend fun updateSet(set: SetLog) = sessions.updateSet(set)

    /** Calibration: the reps-left chip on set i moves the next set one step (4+ up, 0–1 down). */
    suspend fun calibrate(set: SetLog, rir: Int, all: List<SetLog>, e: Exercise) {
        sessions.updateSet(set.copy(rir = rir))
        val next = all.firstOrNull { it.idx == set.idx + 1 && !it.done } ?: return
        val delta = when (rir) { Rir.FOUR_PLUS -> e.step; Rir.ZERO_ONE -> -e.step; else -> 0.0 }
        if (delta != 0.0 && e.loadType != LoadType.BODYWEIGHT)
            sessions.updateSet(next.copy(kg = (set.kg + delta).coerceAtLeast(0.0)))
    }

    suspend fun addSet(sid: Long, se: SessionExercise, sets: List<SetLog>) {
        val last = sets.maxByOrNull { it.idx }
        sessions.insertSets(listOf(SetLog(sessionId = sid, exerciseId = se.exerciseId, idx = (last?.idx ?: -1) + 1,
            kg = last?.kg ?: se.targetKg, reps = se.repLo)))
        sessions.updateExercise(se.copy(sets = se.sets + 1))
    }

    suspend fun finishExercise(se: SessionExercise) = sessions.updateExercise(se.copy(finished = true))

    /** Swap sheet. Just today, or Replace in plan; Hurts also flags the original. */
    suspend fun swap(sid: Long, se: SessionExercise, newId: String, replaceInPlan: Boolean, pain: Boolean) = db.withTransaction {
        val session = sessions.get(sid) ?: return@withTransaction
        val original = se.replacedId ?: se.exerciseId
        if (pain) state.flag(PainFlag(se.exerciseId, System.currentTimeMillis()))
        val e = ex.get(newId) ?: return@withTransaction
        val planItem = plan.itemsNow(session.planDayId).firstOrNull { it.exerciseId == original }
            ?: PlanItem(planDayId = session.planDayId, exerciseId = newId, ord = se.ord, sets = se.sets, repLo = se.repLo, repHi = se.repHi, restSec = se.restSec)
        val t = target(e, planItem, session.week, session.deload, session.loadFactor < 1.0)
        sessions.deleteSets(sid, se.exerciseId)
        val updated = se.copy(exerciseId = newId, targetKg = t.kg, repLo = t.repLo, repHi = t.repHi, calibration = t.calibration,
            reason = t.reason, replacedId = if (replaceInPlan) null else original, finished = false)
        sessions.updateExercise(updated)
        sessions.insertSets(prefillSets(sid, updated))
        sessions.update(session.copy(swaps = (session.swaps + " ${se.exerciseId}→$newId").trim()))
        if (replaceInPlan) replaceInPlanEverywhere(session.planDayId, original, newId)
    }

    /** Move an exercise to after the next one ("come back to chest press after the next exercise"). */
    suspend fun postpone(sid: Long, se: SessionExercise) = db.withTransaction {
        val list = sessions.exercisesNow(sid)
        val i = list.indexOfFirst { it.id == se.id }
        if (i < 0 || i >= list.lastIndex) return@withTransaction
        val a = list[i]; val b = list[i + 1]
        sessions.updateExercise(a.copy(ord = b.ord))
        sessions.updateExercise(b.copy(ord = a.ord))
    }

    private suspend fun replaceInPlanEverywhere(dayId: Long, oldId: String, newId: String) {
        plan.itemsNow(dayId).filter { it.exerciseId == oldId }.forEach { plan.updateItem(it.copy(exerciseId = newId)) }
    }

    /** Quit or finish: save, run progression on every exercise with done sets; untouched ones are skipped. */
    suspend fun finishSession(sid: Long): Long = db.withTransaction {
        val session = sessions.get(sid) ?: return@withTransaction sid
        val s = prefs.now()
        val sets = sessions.setsNow(sid)
        for (se in sessions.exercisesNow(sid)) {
            val e = ex.get(se.exerciseId) ?: continue
            val done = sets.filter { it.exerciseId == se.exerciseId && it.done && !it.isWarmup }.sortedBy { it.idx }
            if (done.isEmpty()) continue
            // Deload and restart weeks are lighter on purpose: don't let them drive progression.
            if (session.deload || session.loadFactor < 1.0) continue
            val prev = state.get(e.id)
            val shift = prev?.repShift ?: 0
            val extra = prev?.extraHi ?: 0
            val next = Progression.next(
                Progression.Input(
                    exerciseId = e.id, loadType = e.loadType, step = e.step,
                    repLo = se.repLo - shift, repHi = se.repHi - shift - extra,
                    sets = done.map { Progression.SetResult(it.kg, it.reps) },
                    lastRir = done.last().rir, prev = prev, pain = state.painFor(e.id) != null,
                    hasAddon = s.hasAddon, sessionId = sid, today = session.date,
                )
            )
            if (next != null) state.put(next)
        }
        sessions.update(session.copy(endedAt = System.currentTimeMillis(), phase = "done"))
        sid
    }

    /** Discard a session that was started by mistake (no sets logged). */
    suspend fun discardSession(sid: Long) = db.withTransaction {
        sessions.deleteAllSets(sid); sessions.deleteExercises(sid); sessions.delete(sid)
    }

    suspend fun summary(sid: Long): Summary? {
        val session = sessions.get(sid) ?: return null
        val day = plan.day(session.planDayId)
        val sets = sessions.setsNow(sid).filter { it.done && !it.isWarmup }
        val list = sessions.exercisesNow(sid)
        val exercises = ex.allNow().associateBy { it.id }
        val logged = list.filter { se -> sets.any { it.exerciseId == se.exerciseId } }
        val baseline = logged.all { it.calibration }
        val records = mutableListOf<String>()
        if (!baseline) for (se in logged) {
            val best = sets.filter { it.exerciseId == se.exerciseId }.maxOfOrNull { it.kg } ?: continue
            val prevBest = sessions.lastSets(se.exerciseId, sid).maxOfOrNull { it.kg } ?: continue
            if (best > prevBest) records += "${exercises[se.exerciseId]?.shortName}: ${fmtKg(best)} kg"
        }
        val days = plan.daysNow()
        val items = plan.allItemsNow()
        val next = logged.mapNotNull { se ->
            val st = state.get(se.exerciseId) ?: return@mapNotNull null
            val e = exercises[se.exerciseId] ?: return@mapNotNull null
            NextLine(e.shortName, nextDayFor(e.id, session.planDayId, days, items), st.change, st.up)
        }
        val end = session.endedAt ?: System.currentTimeMillis()
        return Summary(
            session = session, day = day, minutes = ((end - session.startedAt) / 60000).toInt(),
            workingSets = sets.size, kgLifted = sets.sumOf { setLoad(it, exercises[it.exerciseId]) },
            exercisesLogged = logged.size, baseline = baseline, records = records, next = next,
        )
    }

    /** Volume counts both sides for per-side cable and plate moves. */
    private fun setLoad(s: SetLog, e: Exercise?): Double {
        val mult = if (e?.perSide == true) 2 else 1
        return s.kg * s.reps * mult
    }

    private fun nextDayFor(exId: String, afterDayId: Long, days: List<PlanDay>, items: List<PlanItem>): String {
        val order = days.filter { it.kind != "rest" }.sortedBy { it.seq }
        val start = order.indexOfFirst { it.id == afterDayId }
        for (k in 1..order.size) {
            val d = order[(start + k).mod(order.size)]
            if (items.any { it.planDayId == d.id && it.exerciseId == exId }) return DayNames.short(d.weekday)
        }
        return ""
    }

    // ---- Plan editing ---------------------------------------------------------------------

    suspend fun saveItems(list: List<PlanItem>) = plan.updateItems(list.mapIndexed { i, it -> it.copy(ord = i) })
    suspend fun clearPain(exId: String) = state.clear(exId)
    suspend fun setMachineSetting(exId: String, text: String) = state.putSetting(MachineSetting(exId, text))
    suspend fun updateExercise(e: Exercise) = ex.update(e)

    /** Onboarding: machines he doesn't have are swapped in the plan for the first available alternative. */
    suspend fun applyAvailability(missing: Set<String>) = db.withTransaction {
        val all = ex.allNow()
        all.forEach { ex.setAvailable(it.id, it.id !in missing) }
        val byId = all.associateBy { it.id }
        for (item in plan.allItemsNow()) {
            if (item.exerciseId !in missing) continue
            val alt = byId[item.exerciseId]?.swaps?.split(",")?.firstOrNull { it.isNotBlank() && it !in missing } ?: continue
            plan.updateItem(item.copy(exerciseId = alt))
        }
    }
}

object DayNames {
    private val short = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val long = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    val letters = listOf("M", "T", "W", "T", "F", "S", "S")
    fun short(weekday: Int) = short[(weekday - 1).mod(7)]
    fun long(weekday: Int) = long[(weekday - 1).mod(7)]
}

/** "1 × 10 kg each side + sled" for plate-loaded machines. */
fun plateLine(perSideKg: Double, smallestPlate: Double, sledKg: Double): String {
    if (perSideKg <= 0) return if (sledKg > 0) "Empty sled (${fmtKg(sledKg)} kg)" else "Empty sled"
    val plates = listOf(20.0, 15.0, 10.0, 5.0, 2.5, 1.25).filter { it >= smallestPlate }
    var left = perSideKg
    val parts = mutableListOf<String>()
    for (p in plates) {
        val n = (left / p + 1e-9).toInt()
        if (n > 0) { parts += "$n × ${fmtKg(p)} kg"; left -= n * p }
    }
    val sled = if (sledKg > 0) " + ${fmtKg(sledKg)} kg sled" else " + sled"
    return parts.joinToString(" + ") + " each side" + sled
}

fun Settings.isTrainingDay(weekday: Int) = weekday in trainingDays
