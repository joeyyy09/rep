package app.rep.health

import app.rep.data.Session
import app.rep.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

private class FakeHealth : HealthSource {
    var status = HealthStatus.READY
    var allowed = HealthType.entries.toSet()
    var canWrite = false
    var broken = false
    var reads = 0
    var heart: HeartStats? = null
    val workouts = mutableMapOf<String, Workout>()

    private fun <T> read(type: HealthType, v: T): T {
        reads++
        check(!broken)
        if (type !in allowed) throw SecurityException()
        return v
    }

    override fun status() = status
    override suspend fun granted() = allowed
    override suspend fun canWriteWorkouts() = canWrite
    override suspend fun steps(range: Span): Long? = read(HealthType.STEPS, 4000L)
    override suspend fun heart(range: Span) = read(HealthType.HEART, heart)
    override suspend fun resting(range: Span) = read(HealthType.RESTING, listOf(Reading(range.start, 60.0), Reading(range.start.plusSeconds(60), 57.0)))
    override suspend fun sleep(range: Span) = read(HealthType.SLEEP, emptyList<SleepSpan>())
    override suspend fun weight(range: Span) = read(HealthType.WEIGHT, listOf(Reading(range.start, 70.0)))
    override suspend fun writeWorkout(w: Workout) { if (!canWrite) throw SecurityException(); workouts[w.recordId] = w }
    /** Android keeps the permissions until Rep has been off screen for a minute. */
    var revokeIsLate = false
    override suspend fun revokeAll() { if (!revokeIsLate) { allowed = emptySet(); canWrite = false } }
}

class HealthRepoTest {
    private val source = FakeHealth()
    private val settings = MutableStateFlow(Settings())
    private val now = Instant.parse("2025-03-12T12:00:00Z")
    private val repo = HealthRepo(source, settings, { f -> settings.value = f(settings.value) }, { Clock.fixed(now, ZoneId.of("Asia/Kolkata")) })
    private val session = Session(id = 1, date = 0, planDayId = 1, week = 1, startedAt = now.toEpochMilli() - 3_600_000, endedAt = now.toEpochMilli())

    @Test fun readsNothingBeforeConnect() = runBlocking {
        repo.refreshToday(); repo.refreshTrends()
        assertNull(repo.today.value); assertNull(repo.trends.value); assertNull(repo.sessionHeart(session))
        assertEquals(0, source.reads)
    }

    @Test fun refusedStaysOff() = runBlocking {
        source.allowed = emptySet()
        repo.onConnectResult()
        assertFalse(settings.value.healthConnected)
        assertTrue(repo.access.value!!.refused)
    }

    @Test fun allowedLaterFromHealthConnectCounts() = runBlocking {
        source.allowed = emptySet(); repo.onConnectResult()
        source.allowed = setOf(HealthType.STEPS); repo.refreshToday()
        assertTrue(settings.value.healthConnected)
        assertEquals(4000L, repo.today.value!!.steps)
    }

    @Test fun partialAccessReadsOnlyWhatIsAllowed() = runBlocking {
        source.allowed = setOf(HealthType.STEPS)
        repo.onConnectResult(); repo.refreshToday()
        val t = repo.today.value!!
        assertEquals(4000L, t.steps); assertNull(t.sleep); assertNull(t.resting)
        assertEquals(1, source.reads)
    }

    @Test fun latestRestingAndMissingSleep() = runBlocking {
        repo.onConnectResult(); repo.refreshToday()
        assertEquals(57, repo.today.value!!.resting)
        assertNull(repo.today.value!!.sleep)
    }

    @Test fun failingStoreIsNoData() = runBlocking {
        repo.onConnectResult(); source.broken = true
        repo.refreshToday(); repo.refreshTrends()
        assertTrue(repo.today.value!!.empty)
        assertTrue(repo.trends.value!!.steps.all { it.value == null })
        assertNull(repo.sessionHeart(session))
    }

    @Test fun unavailablePhoneIsQuiet() = runBlocking {
        settings.value = Settings(healthConnected = true); source.status = HealthStatus.UNAVAILABLE
        repo.refreshToday()
        assertNull(repo.today.value); assertEquals(0, source.reads)
    }

    @Test fun heartArrivesAfterASync() = runBlocking {
        repo.onConnectResult()
        assertNull(repo.sessionHeart(session))
        source.heart = HeartStats(125, 150)
        assertEquals(HeartStats(125, 150), repo.sessionHeart(session))
    }

    @Test fun weightIsOnlyChangedByUsingIt() = runBlocking {
        val before = settings.value.bodyweight
        repo.onConnectResult(); repo.refreshTrends()
        assertEquals(before, settings.value.bodyweight, 0.0)
        repo.useWeight(repo.latestWeight.value!!)
        assertEquals(70.0, settings.value.bodyweight, 0.0)
        assertNull(HealthLogic.weightOffer(settings.value.bodyweight, settings.value.bodyweightAt, repo.latestWeight.value))
    }

    @Test fun workoutsAreOffByDefaultAndNeverDoubled() = runBlocking {
        source.canWrite = true
        repo.onConnectResult()
        assertFalse(repo.sendWorkout(session, "Push A"))
        repo.setSendWorkouts(true)
        assertTrue(repo.sendWorkout(session, "Push A"))
        assertTrue(repo.sendWorkout(session.copy(endedAt = session.endedAt!! + 60_000), "Push A"))
        assertEquals(1, source.workouts.size)
        assertEquals(Duration.ofMinutes(61), source.workouts.values.first().let { Duration.between(it.start, it.end) })
    }

    @Test fun oldSessionsAreNotSent() = runBlocking {
        source.canWrite = true
        repo.onConnectResult(); repo.setSendWorkouts(true)
        assertFalse(repo.sendWorkout(session.copy(endedAt = now.toEpochMilli() - 1), "Push A"))
    }

    @Test fun toggleStaysOffWithoutPermission() = runBlocking {
        repo.onConnectResult(); repo.setSendWorkouts(true)
        assertEquals(-1L, settings.value.healthSendSince)
    }

    @Test fun disconnectWaitsForAndroidToTakeAccessBack() = runBlocking {
        source.revokeIsLate = true
        repo.onConnectResult(); repo.disconnect(); repo.refreshToday()
        assertTrue(repo.access.value!!.leaving)
        assertNull(repo.today.value)
    }

    @Test fun disconnectClearsEverything() = runBlocking {
        source.canWrite = true
        repo.onConnectResult(); repo.setSendWorkouts(true); repo.refreshToday(); repo.refreshTrends()
        repo.disconnect()
        assertNull(repo.today.value); assertNull(repo.trends.value); assertNull(repo.latestWeight.value)
        assertFalse(settings.value.healthConnected); assertEquals(-1L, settings.value.healthSendSince)
        assertTrue(source.allowed.isEmpty())
        assertFalse(repo.sendWorkout(session, "Push A"))
    }
}
