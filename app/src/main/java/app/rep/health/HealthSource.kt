package app.rep.health

import java.time.Instant

enum class HealthStatus { UNAVAILABLE, NEEDS_INSTALL, NEEDS_UPDATE, READY }

data class Workout(val recordId: String, val version: Long, val title: String, val start: Instant, val end: Instant)

/** The phone's health store. Health Connect in the app, a fake in tests. Any call may throw; [HealthRepo] handles that. */
interface HealthSource {
    fun status(): HealthStatus
    suspend fun granted(): Set<HealthType>
    suspend fun canWriteWorkouts(): Boolean

    /** Steps with phone and watch overlap removed; null when there is no data. */
    suspend fun steps(range: Span): Long?
    suspend fun heart(range: Span): HeartStats?
    suspend fun resting(range: Span): List<Reading>
    suspend fun sleep(range: Span): List<SleepSpan>
    suspend fun weight(range: Span): List<Reading>

    /** Insert, or replace the record with the same id. */
    suspend fun writeWorkout(w: Workout)
    suspend fun revokeAll()
}
