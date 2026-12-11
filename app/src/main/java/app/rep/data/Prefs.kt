package app.rep.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("rep")

data class Settings(
    val onboarded: Boolean = false,
    /** Minutes after midnight the gym session starts (22:00). */
    val gymStartMin: Int = 22 * 60,
    /** 1 = Monday … 7 = Sunday. */
    val trainingDays: Set<Int> = setOf(1, 2, 3, 4, 5, 6),
    /** 0 = vibrate, 1 = vibrate + sound (sound only with headphones). */
    val alertMode: Int = 1,
    val videoOnData: Boolean = true,
    /** Epoch day of the Monday that starts week 1; -1 until the first session. */
    val programStart: Long = -1,
    val bodyweight: Double = 59.0,
    val goal: Double = 65.0,
    val smallestPlate: Double = 2.5,
    val sledKg: Double = 0.0,
    val hasAddon: Boolean = false,
    /** Epoch day of the Monday of a week he accepted a 90% restart / deload for. */
    val restartWeek: Long = -1,
    val deloadWeek: Long = -1,
    /** Mondays on which the offers were dismissed, so they aren't shown again that week. */
    val dismissedOfferWeek: Long = -1,
)

class Prefs(private val context: Context) {
    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val gymStart = intPreferencesKey("gymStartMin")
        val days = stringPreferencesKey("trainingDays")
        val alert = intPreferencesKey("alertMode")
        val video = booleanPreferencesKey("videoOnData")
        val programStart = longPreferencesKey("programStart")
        val bw = doublePreferencesKey("bodyweight")
        val goal = doublePreferencesKey("goal")
        val plate = doublePreferencesKey("smallestPlate")
        val sled = doublePreferencesKey("sledKg")
        val addon = booleanPreferencesKey("hasAddon")
        val restart = longPreferencesKey("restartWeek")
        val deload = longPreferencesKey("deloadWeek")
        val dismissed = longPreferencesKey("dismissedOfferWeek")
    }

    val settings: Flow<Settings> = context.store.data.map { it.toSettings() }

    suspend fun now(): Settings = settings.first()

    private fun Preferences.toSettings() = Settings(
        onboarded = this[K.onboarded] ?: false,
        gymStartMin = this[K.gymStart] ?: 22 * 60,
        trainingDays = this[K.days]?.split(",")?.mapNotNull { it.toIntOrNull() }?.toSet() ?: setOf(1, 2, 3, 4, 5, 6),
        alertMode = this[K.alert] ?: 1,
        videoOnData = this[K.video] ?: true,
        programStart = this[K.programStart] ?: -1,
        bodyweight = this[K.bw] ?: 59.0,
        goal = this[K.goal] ?: 65.0,
        smallestPlate = this[K.plate] ?: 2.5,
        sledKg = this[K.sled] ?: 0.0,
        hasAddon = this[K.addon] ?: false,
        restartWeek = this[K.restart] ?: -1,
        deloadWeek = this[K.deload] ?: -1,
        dismissedOfferWeek = this[K.dismissed] ?: -1,
    )

    suspend fun update(f: (Settings) -> Settings) {
        context.store.edit { p ->
            val s = f(p.toSettings())
            p[K.onboarded] = s.onboarded
            p[K.gymStart] = s.gymStartMin
            p[K.days] = s.trainingDays.sorted().joinToString(",")
            p[K.alert] = s.alertMode
            p[K.video] = s.videoOnData
            p[K.programStart] = s.programStart
            p[K.bw] = s.bodyweight
            p[K.goal] = s.goal
            p[K.plate] = s.smallestPlate
            p[K.sled] = s.sledKg
            p[K.addon] = s.hasAddon
            p[K.restart] = s.restartWeek
            p[K.deload] = s.deloadWeek
            p[K.dismissed] = s.dismissedOfferWeek
        }
    }
}
