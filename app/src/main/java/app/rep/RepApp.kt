package app.rep

import android.app.Application
import app.rep.data.MealPlanStore
import app.rep.data.Prefs
import app.rep.data.RepDb
import app.rep.data.Routines
import app.rep.data.seedIfEmpty
import app.rep.domain.Repo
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
