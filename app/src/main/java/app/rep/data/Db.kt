package app.rep.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM Exercise ORDER BY name") fun all(): Flow<List<Exercise>>
    @Query("SELECT * FROM Exercise") suspend fun allNow(): List<Exercise>
    @Query("SELECT * FROM Exercise WHERE id = :id") suspend fun get(id: String): Exercise?
    @Query("SELECT * FROM Exercise WHERE id = :id") fun observe(id: String): Flow<Exercise?>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(list: List<Exercise>)
    @Update suspend fun update(e: Exercise)
    @Query("UPDATE Exercise SET available = :available WHERE id = :id") suspend fun setAvailable(id: String, available: Boolean)
    @Query("SELECT COUNT(*) FROM Exercise") suspend fun count(): Int
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM PlanDay ORDER BY weekday") fun days(): Flow<List<PlanDay>>
    @Query("SELECT * FROM PlanDay ORDER BY weekday") suspend fun daysNow(): List<PlanDay>
    @Query("SELECT * FROM PlanDay WHERE id = :id") suspend fun day(id: Long): PlanDay?
    @Query("SELECT * FROM PlanItem ORDER BY planDayId, ord") fun allItems(): Flow<List<PlanItem>>
    @Query("SELECT * FROM PlanItem WHERE planDayId = :dayId ORDER BY ord") fun items(dayId: Long): Flow<List<PlanItem>>
    @Query("SELECT * FROM PlanItem WHERE planDayId = :dayId ORDER BY ord") suspend fun itemsNow(dayId: Long): List<PlanItem>
    @Query("SELECT * FROM PlanItem") suspend fun allItemsNow(): List<PlanItem>
    @Insert suspend fun insertDays(d: List<PlanDay>)
    @Insert suspend fun insertItems(i: List<PlanItem>)
    @Update suspend fun updateItem(i: PlanItem)
    @Insert suspend fun insertItem(i: PlanItem): Long
    @androidx.room.Delete suspend fun deleteItem(i: PlanItem)
    @Update suspend fun updateItems(i: List<PlanItem>)
    @Query("SELECT COUNT(*) FROM PlanDay") suspend fun count(): Int
}

@Dao
interface SessionDao {
    @Insert suspend fun insert(s: Session): Long
    @Update suspend fun update(s: Session)
    @Query("SELECT * FROM Session WHERE id = :id") suspend fun get(id: Long): Session?
    @Query("SELECT * FROM Session WHERE id = :id") fun observe(id: Long): Flow<Session?>
    @Query("SELECT * FROM Session WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1") suspend fun active(): Session?
    @Query("SELECT * FROM Session WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1") fun observeActive(): Flow<Session?>
    @Query("SELECT * FROM Session WHERE endedAt IS NOT NULL ORDER BY date DESC, id DESC") fun finished(): Flow<List<Session>>
    @Query("SELECT * FROM Session WHERE endedAt IS NOT NULL ORDER BY date DESC, id DESC") suspend fun finishedNow(): List<Session>
    @Query("DELETE FROM Session WHERE id = :id") suspend fun delete(id: Long)

    @Insert suspend fun insertExercises(e: List<SessionExercise>): List<Long>
    @Update suspend fun updateExercise(e: SessionExercise)
    @Query("SELECT * FROM SessionExercise WHERE sessionId = :sid ORDER BY ord") fun exercises(sid: Long): Flow<List<SessionExercise>>
    @Query("SELECT * FROM SessionExercise WHERE sessionId = :sid ORDER BY ord") suspend fun exercisesNow(sid: Long): List<SessionExercise>
    @Query("DELETE FROM SessionExercise WHERE sessionId = :sid") suspend fun deleteExercises(sid: Long)

    @Insert suspend fun insertSets(s: List<SetLog>): List<Long>
    @Update suspend fun updateSet(s: SetLog)
    @Query("SELECT * FROM SetLog WHERE sessionId = :sid ORDER BY exerciseId, idx") fun sets(sid: Long): Flow<List<SetLog>>
    @Query("SELECT * FROM SetLog WHERE sessionId = :sid ORDER BY exerciseId, idx") suspend fun setsNow(sid: Long): List<SetLog>
    @Query("DELETE FROM SetLog WHERE sessionId = :sid AND exerciseId = :exId") suspend fun deleteSets(sid: Long, exId: String)
    @Query("DELETE FROM SetLog WHERE sessionId = :sid") suspend fun deleteAllSets(sid: Long)

    /** Last finished session's working sets for an exercise, for the "last" column. */
    @Query(
        """SELECT * FROM SetLog WHERE exerciseId = :exId AND isWarmup = 0 AND done = 1 AND sessionId = (
            SELECT s.id FROM Session s JOIN SetLog l ON l.sessionId = s.id
            WHERE l.exerciseId = :exId AND l.done = 1 AND s.endedAt IS NOT NULL AND s.id != :excludeSid
            ORDER BY s.date DESC, s.id DESC LIMIT 1) ORDER BY idx"""
    )
    suspend fun lastSets(exId: String, excludeSid: Long): List<SetLog>
}

@Dao
interface StateDao {
    @Query("SELECT * FROM ProgressState") fun all(): Flow<List<ProgressState>>
    @Query("SELECT * FROM ProgressState") suspend fun allNow(): List<ProgressState>
    @Query("SELECT * FROM ProgressState WHERE exerciseId = :id") suspend fun get(id: String): ProgressState?
    @Upsert suspend fun put(s: ProgressState)

    @Query("SELECT * FROM PainFlag") fun pain(): Flow<List<PainFlag>>
    @Query("SELECT * FROM PainFlag WHERE exerciseId = :id") suspend fun painFor(id: String): PainFlag?
    @Upsert suspend fun flag(p: PainFlag)
    @Query("DELETE FROM PainFlag WHERE exerciseId = :id") suspend fun clear(id: String)

    @Query("SELECT * FROM MachineSetting") fun settings(): Flow<List<MachineSetting>>
    @Query("SELECT * FROM MachineSetting WHERE exerciseId = :id") suspend fun setting(id: String): MachineSetting?
    @Upsert suspend fun putSetting(m: MachineSetting)
}

@Dao
interface MealDao {
    @Query("SELECT * FROM MealLog WHERE date = :date ORDER BY at") fun day(date: Long): Flow<List<MealLog>>
    @Insert suspend fun add(m: MealLog)
    @Query("DELETE FROM MealLog WHERE date = :date AND planKey = :key") suspend fun untick(date: Long, key: String)
    @Query("DELETE FROM MealLog WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT glasses FROM WaterLog WHERE date = :date") fun water(date: Long): Flow<Int?>
    @Upsert suspend fun setWater(w: WaterLog)
}

@Database(
    entities = [
        Exercise::class, PlanDay::class, PlanItem::class, Session::class, SessionExercise::class,
        SetLog::class, ProgressState::class, MachineSetting::class, PainFlag::class,
        MealLog::class, WaterLog::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)], // v2 adds MealLog + WaterLog (new tables only)
)
abstract class RepDb : RoomDatabase() {
    abstract fun exercises(): ExerciseDao
    abstract fun plan(): PlanDao
    abstract fun sessions(): SessionDao
    abstract fun state(): StateDao
    abstract fun meals(): MealDao

    companion object {
        // Never fallbackToDestructiveMigration: add written Migration objects here for every schema change.
        fun build(context: Context): RepDb =
            Room.databaseBuilder(context, RepDb::class.java, "rep.db").build()
    }
}

/** Seed on first run. [exercisesJson] is data/exercises.json. */
suspend fun RepDb.seedIfEmpty(exercisesJson: String) {
    if (exercises().count() == 0) exercises().insertAll(Seed.exercises(exercisesJson))
    if (plan().count() == 0) {
        plan().insertDays(Seed.days)
        plan().insertItems(Seed.items)
    }
}
