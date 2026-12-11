package app.rep.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** stack | platePerSide | bodyweight */
object LoadType {
    const val STACK = "stack"
    const val PLATES = "platePerSide"
    const val BODYWEIGHT = "bodyweight"
}

@Entity
data class Exercise(
    @PrimaryKey val id: String,
    val name: String,
    /** Short name used on the rest screen and summary ("Chest press"). */
    val shortName: String,
    /** Primary muscle group key used for swaps: chest, shoulders, triceps, back, biceps, reardelt, quads, hams, calves, core, lowerback. */
    val muscle: String,
    /** Muscles shown to him ("Chest, front shoulders, triceps"). */
    val muscles: String,
    /** Display equipment: stack, cable, plates, bodyweight. */
    val equipment: String,
    val loadType: String,
    /** Weight step for this machine in its unit (2.5 stack/cable, 5 per side plates, 0 bodyweight). */
    val step: Double,
    /** kg | lb | pin */
    val unit: String = "kg",
    val sledKg: Double = 0.0,
    /** Load is per side (plates on each side, or one handle each arm). */
    val perSide: Boolean = false,
    /** Done one side at a time, so each set takes twice as long ("12–15 per side"). */
    val unilateral: Boolean = false,
    val startKg: Double,
    val videoId: String,
    val loopStart: Int = 0,
    /** 0 = play the whole video. */
    val loopEnd: Int = 0,
    val ownClipUri: String? = null,
    /** Generic setup cue (the editable "my setting" lives in MachineSetting). */
    val setup: String,
    /** Newline-separated steps. */
    val steps: String,
    /** Newline-separated mistakes. */
    val mistakes: String,
    val feel: String,
    val breathing: String,
    /** Comma-separated exercise ids that work the same muscles. */
    val swaps: String,
    /** Confirmed at onboarding that his gym has it. */
    val available: Boolean = true,
)

@Entity
data class PlanDay(
    @PrimaryKey val id: Long,
    /** 1 = Monday … 7 = Sunday (default weekday for this session). */
    val weekday: Int,
    val name: String,
    /** push | pull | legs | rest */
    val kind: String,
    val focus: String,
    /** Order in the week's rotation (0..5). */
    val seq: Int,
)

@Entity(indices = [Index("planDayId")])
data class PlanItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planDayId: Long,
    val exerciseId: String,
    val ord: Int,
    val sets: Int,
    val repLo: Int,
    val repHi: Int,
    val restSec: Int,
)

@Entity
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** LocalDate.toEpochDay() of the session. */
    val date: Long,
    val planDayId: Long,
    val week: Int,
    val startedAt: Long,
    val endedAt: Long? = null,
    /** Free text log of swaps made ("chestpress→inclinepress"). */
    val swaps: String = "",
    val deload: Boolean = false,
    /** 1.0, or 0.9 for a long-break restart week. */
    val loadFactor: Double = 1.0,
    /** Index of the exercise he's on, for restoring after the app is killed. */
    val currentIdx: Int = 0,
    /** warmup | train | cooldown | done */
    val phase: String = "warmup",
)

/** The exercises of one session, in order, after ramp-in, deload and swaps are applied. */
@Entity(indices = [Index("sessionId")])
data class SessionExercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val ord: Int,
    val sets: Int,
    val repLo: Int,
    val repHi: Int,
    val restSec: Int,
    val targetKg: Double,
    /** Plan exercise this replaces for today only (null if not swapped). */
    val replacedId: String? = null,
    val calibration: Boolean = false,
    val reason: String = "",
    val finished: Boolean = false,
)

@Entity(indices = [Index("sessionId"), Index("exerciseId")])
data class SetLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val idx: Int,
    val kg: Double,
    val reps: Int,
    /** Reps left chip: 0 = "4+", 1 = "2–3", 2 = "0–1", -1 = not set. */
    val rir: Int = -1,
    val isWarmup: Boolean = false,
    val done: Boolean = false,
    val note: String = "",
)

/** Where progression has got to for one exercise: what to load next time it comes up on any day. */
@Entity
data class ProgressState(
    @PrimaryKey val exerciseId: String,
    val nextKg: Double,
    /** Extra reps added to the top of the range by the small-step rule (12–15 → 12–17). */
    val extraHi: Int = 0,
    /** Bodyweight moves progress by shifting the whole range up. */
    val repShift: Int = 0,
    /** Sessions in a row below the bottom of the range at the same weight. */
    val belowCount: Int = 0,
    val reason: String = "",
    /** Short form for the summary ("+2.5 kg → 22.5"). */
    val change: String = "",
    val up: Boolean = false,
    val lastSessionId: Long = 0,
    /** Epoch day of the last back-off, for "3+ back-offs in one week → offer a deload". */
    val backoffDay: Long = -1,
)

@Entity
data class MachineSetting(@PrimaryKey val exerciseId: String, val text: String)

@Entity
data class PainFlag(@PrimaryKey val exerciseId: String, val since: Long)

/** Something eaten: a ticked plan meal ([planKey] = "slot|name") or a Quick add ([planKey] = null). */
@Entity(indices = [Index("date")])
data class MealLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: Long,
    val planKey: String?,
    val name: String,
    val kcal: Int,
    val protein: Double,
    val at: Long,
)

@Entity
data class WaterLog(@PrimaryKey val date: Long, val glasses: Int)
