package app.rep.ui.session

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rep.RepApp
import app.rep.data.Exercise
import app.rep.data.Move
import app.rep.data.PlanDay
import app.rep.data.Session
import app.rep.data.SessionExercise
import app.rep.data.SetLog
import app.rep.data.Settings
import app.rep.domain.fmtKg
import app.rep.session.RestController
import app.rep.session.RestState
import app.rep.session.SessionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ExerciseUi(
    val se: SessionExercise,
    val e: Exercise,
    val sets: List<SetLog>,
    val last: List<SetLog>,
    val setting: String,
    val pain: Boolean,
) {
    val lastSetDone get() = sets.isNotEmpty() && sets.last().done
    val needsRir get() = sets.any { it.done } && sets.lastOrNull { it.done }?.rir == -1
}

data class SessionUi(
    val session: Session,
    val day: PlanDay?,
    val items: List<ExerciseUi>,
    val settings: Settings,
    val warmup: List<Move>,
    val cooldown: List<Move>,
)

class SessionVM(private val sid: Long) : ViewModel() {
    private val app = RepApp.instance
    private val repo = app.repo
    private val db = app.db
    private val lastCache = MutableStateFlow<Map<String, List<SetLog>>>(emptyMap())
    private val dayFlow = MutableStateFlow<PlanDay?>(null)

    val ui: StateFlow<SessionUi?> = combine(
        db.sessions().observe(sid),
        db.sessions().exercises(sid),
        db.sessions().sets(sid),
        combine(db.exercises().all(), db.state().settings(), db.state().pain(), lastCache, dayFlow) { a, b, c, d, e -> Bundle(a, b, c, d, e) },
        app.prefs.settings,
    ) { session, list, sets, b, settings ->
        if (session == null) return@combine null
        val byId = b.exercises.associateBy { it.id }
        val missing = list.map { it.exerciseId }.filter { it !in b.last }
        if (missing.isNotEmpty()) loadLast(missing)
        val kind = b.day?.kind ?: "push"
        SessionUi(
            session = session,
            day = b.day,
            items = list.mapNotNull { se ->
                val e = byId[se.exerciseId] ?: return@mapNotNull null
                ExerciseUi(
                    se, e, sets.filter { it.exerciseId == se.exerciseId && !it.isWarmup }.sortedBy { it.idx },
                    b.last[se.exerciseId] ?: emptyList(),
                    b.settings.firstOrNull { it.exerciseId == e.id }?.text ?: "",
                    b.pain.any { it.exerciseId == e.id },
                )
            },
            settings = settings,
            warmup = app.routines.warmup[kind] ?: emptyList(),
            cooldown = app.routines.cooldown[kind] ?: emptyList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private data class Bundle(
        val exercises: List<Exercise>, val settings: List<app.rep.data.MachineSetting>, val pain: List<app.rep.data.PainFlag>,
        val last: Map<String, List<SetLog>>, val day: PlanDay?,
    )

    private val loading = mutableSetOf<String>()

    private fun loadLast(ids: List<String>) {
        val todo = ids.filter { loading.add(it) }
        if (todo.isEmpty()) return
        viewModelScope.launch {
            val m = lastCache.value.toMutableMap()
            for (id in todo) m[id] = db.sessions().lastSets(id, sid)
            lastCache.value = m
        }
    }

    init {
        viewModelScope.launch {
            val s = db.sessions().get(sid) ?: return@launch
            dayFlow.value = db.plan().day(s.planDayId)
            SessionService.ensureRunning(app, sid, dayFlow.value?.let { "${it.name} · session running" })
        }
    }

    val rest = RestController.state

    fun setPhase(phase: String, idx: Int? = null) = viewModelScope.launch { repo.setPhase(sid, phase, idx) }

    fun setIdx(idx: Int) = viewModelScope.launch { repo.setPhase(sid, ui.value?.session?.phase ?: "train", idx) }

    fun update(set: SetLog) = viewModelScope.launch { repo.updateSet(set) }

    /** Checking a set starts rest; unchecking cancels it. */
    fun toggle(context: Context, item: ExerciseUi, set: SetLog) = viewModelScope.launch {
        val nowDone = !set.done
        repo.updateSet(set.copy(done = nowDone))
        if (!nowDone) { RestController.skip(context); return@launch }
        val u = ui.value ?: return@launch
        val idxInSession = u.items.indexOfFirst { it.se.id == item.se.id }
        val moreSets = item.sets.filter { it.idx > set.idx && !it.done }
        val nextItem = u.items.drop(idxInSession + 1).firstOrNull { !it.se.finished }
        val (next, detail, setup, sec) = when {
            moreSets.isNotEmpty() -> {
                val n = moreSets.first()
                Quad("set ${n.idx + 1}", "${weightText(item.e, n.kg)} × ${item.se.repLo}–${item.se.repHi}", item.setting, item.se.restSec)
            }
            nextItem != null -> Quad(nextItem.e.shortName, "${weightText(nextItem.e, nextItem.se.targetKg)} × ${nextItem.se.repLo}–${nextItem.se.repHi}", nextItem.setting, 90)
            else -> return@launch // last set of the session: straight to the cool-down
        }
        RestController.start(
            context,
            RestState(
                endsAt = System.currentTimeMillis() + sec * 1000L, totalSec = sec,
                title = "${item.e.shortName} · set ${set.idx + 1} of ${item.sets.size} done",
                next = next, nextDetail = detail, setup = setup, sessionId = sid,
            ),
        )
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: Int)

    fun pickRir(item: ExerciseUi, set: SetLog, rir: Int) = viewModelScope.launch {
        if (item.se.calibration) repo.calibrate(set, rir, item.sets, item.e) else repo.updateSet(set.copy(rir = rir))
    }

    fun addSet(item: ExerciseUi) = viewModelScope.launch { repo.addSet(sid, item.se, item.sets) }

    fun finishExercise(item: ExerciseUi) = viewModelScope.launch { repo.finishExercise(item.se) }

    fun swap(item: ExerciseUi, newId: String, replaceInPlan: Boolean, pain: Boolean) =
        viewModelScope.launch { repo.swap(sid, item.se, newId, replaceInPlan, pain) }

    fun postpone(item: ExerciseUi) = viewModelScope.launch { repo.postpone(sid, item.se) }

    fun saveSetting(exId: String, text: String) = viewModelScope.launch { repo.setMachineSetting(exId, text) }

    fun replaceVideo(e: Exercise, videoId: String) = viewModelScope.launch { repo.updateExercise(e.copy(videoId = videoId, loopStart = 0, loopEnd = 0)) }

    fun setLoop(e: Exercise, start: Int, end: Int) = viewModelScope.launch { repo.updateExercise(e.copy(loopStart = start, loopEnd = end)) }

    /** Quit or finish. Saves everything; untouched exercises are skipped, not failed. */
    fun finish(context: Context, onDone: (Long) -> Unit) = viewModelScope.launch {
        RestController.skip(context)
        val anyDone = ui.value?.items?.any { it.sets.any { s -> s.done } } ?: false
        if (anyDone) {
            repo.finishSession(sid)
            app.sendWorkout(sid)
            SessionService.stop(context)
            onDone(sid)
        } else {
            repo.discardSession(sid)
            SessionService.stop(context)
            onDone(-1)
        }
    }

    companion object {
        fun weightText(e: Exercise, kg: Double): String = when {
            e.loadType == app.rep.data.LoadType.BODYWEIGHT -> "BW"
            e.loadType == app.rep.data.LoadType.PLATES -> "${fmtKg(kg)}/side"
            e.perSide -> "${fmtKg(kg)} kg/side"
            else -> "${fmtKg(kg)} kg"
        }
    }
}
