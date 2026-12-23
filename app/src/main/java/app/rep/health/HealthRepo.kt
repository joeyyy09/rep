package app.rep.health

import app.rep.data.Session
import app.rep.data.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Where the connection stands. [connected] is the user's choice in Rep; [granted] is what the phone allows right now. */
data class HealthAccess(
    val status: HealthStatus,
    val connected: Boolean = false,
    val granted: Set<HealthType> = emptySet(),
    val canSend: Boolean = false,
    /** The last Connect came back with nothing allowed. */
    val refused: Boolean = false,
    /** Disconnected, but Android only takes the permissions back a minute after Rep leaves the screen. Connecting before that wouldn't last. */
    val leaving: Boolean = false,
) {
    val reading: Boolean get() = connected && status == HealthStatus.READY && granted.isNotEmpty()
}

data class HealthToday(val date: LocalDate, val steps: Long? = null, val sleep: Duration? = null, val resting: Int? = null) {
    val empty: Boolean get() = steps == null && sleep == null && resting == null
}

data class HealthTrends(
    val today: LocalDate,
    val steps: List<DayValue> = emptyList(),
    /** Minutes asleep, on the day you woke up. */
    val sleep: List<DayValue> = emptyList(),
    val resting: List<DayValue> = emptyList(),
    val weight: List<DayValue> = emptyList(),
)

/**
 * Everything the screens know about health. Reads only after Connect, only what is allowed, and only while a screen is open.
 * Values are held in memory and never stored or logged. A failed read counts as no data, so health can't get in the way of training.
 */
class HealthRepo(
    private val source: HealthSource,
    private val settings: Flow<Settings>,
    private val update: suspend ((Settings) -> Settings) -> Unit,
    private val clock: () -> Clock = { Clock.systemDefaultZone() },
) {
    private val _access = MutableStateFlow<HealthAccess?>(null)
    val access: StateFlow<HealthAccess?> = _access
    private val _today = MutableStateFlow<HealthToday?>(null)
    val today: StateFlow<HealthToday?> = _today
    private val _trends = MutableStateFlow<HealthTrends?>(null)
    val trends: StateFlow<HealthTrends?> = _trends
    private val _weight = MutableStateFlow<Reading?>(null)
    val latestWeight: StateFlow<Reading?> = _weight

    private var refused = false
    private var leaving = false

    suspend fun refreshAccess(): HealthAccess {
        val status = attempt { source.status() } ?: HealthStatus.UNAVAILABLE
        // Allowed from Health Connect's own screen after a refused Connect: that still counts as connecting.
        if (refused && status == HealthStatus.READY && attempt { source.granted() }.orEmpty().isNotEmpty()) {
            refused = false
            update { it.copy(healthConnected = true) }
        }
        val s = settings.first()
        val ready = status == HealthStatus.READY && s.healthConnected
        val a = HealthAccess(
            status = status, connected = s.healthConnected,
            granted = if (ready) attempt { source.granted() } ?: emptySet() else emptySet(),
            canSend = ready && s.healthSendSince >= 0 && attempt { source.canWriteWorkouts() } == true,
            refused = refused, leaving = leaving,
        )
        _access.value = a
        return a
    }

    /** After the permission screen closes: connected if at least one type was allowed. */
    suspend fun onConnectResult() {
        val any = attempt { source.granted() }.orEmpty().isNotEmpty()
        refused = !any
        if (any) update { it.copy(healthConnected = true) }
        refreshAccess()
    }

    /** Stops reading and sending, and gives every permission back. Workouts already sent stay in the health store. */
    suspend fun disconnect() {
        update { it.copy(healthConnected = false, healthSendSince = -1, healthRowDismissed = true) }
        refused = false
        _today.value = null; _trends.value = null; _weight.value = null
        attempt { source.revokeAll() }
        leaving = attempt { source.granted() }.orEmpty().isNotEmpty()
        refreshAccess()
    }

    suspend fun refreshToday() {
        val a = refreshAccess()
        if (!a.reading) { _today.value = null; return }
        val c = clock(); val zone = c.zone; val date = LocalDate.now(c)
        _today.value = HealthToday(
            date = date,
            steps = a.read(HealthType.STEPS) { source.steps(HealthLogic.dayRange(date, zone)) },
            sleep = a.read(HealthType.SLEEP) { source.sleep(HealthLogic.nightRange(date, zone)) }?.let { HealthLogic.nightSleep(date, it, zone) },
            resting = a.read(HealthType.RESTING) { source.resting(days(7)) }?.let { HealthLogic.latest(it) }?.value?.toInt(),
        )
    }

    suspend fun refreshTrends() {
        val a = refreshAccess()
        if (!a.reading) { _trends.value = null; _weight.value = null; return }
        val c = clock(); val zone = c.zone; val date = LocalDate.now(c)
        val week = HealthLogic.lastDays(date, 7)
        val nights = Span(HealthLogic.nightRange(week.first(), zone).start, HealthLogic.nightRange(date, zone).end)
        val weights = a.read(HealthType.WEIGHT) { source.weight(days(30)) }.orEmpty()
        _weight.value = HealthLogic.latest(weights)
        _trends.value = HealthTrends(
            today = date,
            // One total per local day, so days with a clock change come out right.
            steps = week.map { d -> DayValue(d, a.read(HealthType.STEPS) { source.steps(HealthLogic.dayRange(d, zone)) }?.toDouble()) },
            sleep = a.read(HealthType.SLEEP) { source.sleep(nights) }.orEmpty()
                .let { s -> week.map { d -> DayValue(d, HealthLogic.nightSleep(d, s, zone)?.toMinutes()?.toDouble()) } },
            resting = HealthLogic.dailyAverage(week, a.read(HealthType.RESTING) { source.resting(days(7)) }.orEmpty(), zone),
            weight = HealthLogic.dailyLast(HealthLogic.lastDays(date, 30), weights, zone),
        )
    }

    suspend fun refreshWeight() {
        val a = refreshAccess()
        _weight.value = if (a.reading) a.read(HealthType.WEIGHT) { source.weight(days(30)) }?.let { HealthLogic.latest(it) } else null
    }

    suspend fun useWeight(r: Reading) = update { it.copy(bodyweight = r.value, bodyweightAt = r.at.toEpochMilli()) }

    /** Average and peak over a finished session; null until a watch has synced (or if heart rate isn't allowed). */
    suspend fun sessionHeart(s: Session): HeartStats? {
        val end = s.endedAt ?: return null
        if (end <= s.startedAt) return null
        val a = refreshAccess()
        if (!a.reading) return null
        return a.read(HealthType.HEART) { source.heart(Span(Instant.ofEpochMilli(s.startedAt), Instant.ofEpochMilli(end))) }
    }

    suspend fun setSendWorkouts(on: Boolean) {
        val can = on && attempt { source.canWriteWorkouts() } == true
        update { it.copy(healthSendSince = if (can) clock().millis() else -1) }
        refreshAccess()
    }

    /** Sends a session finished after the toggle was turned on. Safe to repeat: the same session replaces itself. */
    suspend fun sendWorkout(s: Session, title: String): Boolean {
        val end = s.endedAt ?: return false
        val since = settings.first().healthSendSince
        if (since < 0 || end < since || end <= s.startedAt) return false
        if (!refreshAccess().canSend) return false
        return attempt {
            source.writeWorkout(Workout(HealthLogic.workoutRecordId(s.startedAt), end, title, Instant.ofEpochMilli(s.startedAt), Instant.ofEpochMilli(end)))
            true
        } == true
    }

    private fun days(n: Int): Span {
        val c = clock(); val date = LocalDate.now(c)
        return Span(HealthLogic.dayRange(date.minusDays(n - 1L), c.zone).start, HealthLogic.dayRange(date, c.zone).end)
    }

    private suspend fun <T> HealthAccess.read(type: HealthType, block: suspend () -> T?): T? = if (type in granted) attempt(block) else null

    private suspend fun <T> attempt(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
