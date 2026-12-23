package app.rep

import android.app.Application
import app.rep.data.MealPlanStore
import app.rep.data.Prefs
import app.rep.data.RepDb
import app.rep.data.Routines
import app.rep.data.seedIfEmpty
import app.rep.domain.Repo
import app.rep.health.HealthConnectSource
import app.rep.health.HealthRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RepApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db by lazy { RepDb.build(this) }
    val prefs by lazy { Prefs(this) }
    val routines by lazy { Routines.parse(assets.open("warmup-cooldown.json").bufferedReader().readText()) }
    val repo by lazy { Repo(db, prefs) }
    val mealPlan by lazy { MealPlanStore(this) }
    val health by lazy { HealthRepo(HealthConnectSource(this), prefs.settings, prefs::update) }

    /** Sends one finished session to Health Connect if that toggle is on; does nothing otherwise. */
    fun sendWorkout(sid: Long) = scope.launch {
        val s = db.sessions().get(sid) ?: return@launch
        health.sendWorkout(s, db.plan().day(s.planDayId)?.name ?: "Gym session")
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        scope.launch {
            db.seedIfEmpty(assets.open("exercises.json").bufferedReader().readText())
        }
    }

    companion object {
        lateinit var instance: RepApp
            private set
    }
}
