package app.rep.health

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** The kinds of health data Rep reads. Each one is its own permission. */
enum class HealthType(val label: String) {
    STEPS("Steps"), HEART("Heart rate"), RESTING("Resting heart rate"), SLEEP("Sleep"), WEIGHT("Bodyweight")
}

data class Span(val start: Instant, val end: Instant)

/** One value at one moment: a resting heart rate in bpm, or a bodyweight in kg. */
data class Reading(val at: Instant, val value: Double)

/** One sleep session as one app recorded it. [awake] are the stretches marked as awake or out of bed. */
data class SleepSpan(val start: Instant, val end: Instant, val source: String, val staged: Boolean = false, val awake: List<Span> = emptyList())

/** [value] is null when there is no data for that day: never treat it as 0. */
data class DayValue(val date: LocalDate, val value: Double?)

data class HeartStats(val avg: Int, val peak: Int)

/** Pure rules for health data: local days, which sleep is "last night", averages, which bodyweight is newer. */
object HealthLogic {
    /** Sleep up to 6 PM belongs to the night before; after that it belongs to the next one. */
    private val NIGHT_CUT: LocalTime = LocalTime.of(18, 0)

    /** Waking for less than this keeps it one night's sleep; a longer gap makes it a separate nap. */
    private val NIGHT_GAP: Duration = Duration.ofMinutes(120)

    /** Local midnight to local midnight, so days with a clock change are 23 or 25 hours long. */
    fun dayRange(date: LocalDate, zone: ZoneId) =
        Span(date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant())

    /** The last [n] local days, oldest first, ending with [today]. */
    fun lastDays(today: LocalDate, n: Int): List<LocalDate> = (n - 1 downTo 0).map { today.minusDays(it.toLong()) }

    /** The stretch in which a sleep counts as the night before [date]: 6 PM to 6 PM. */
    fun nightRange(date: LocalDate, zone: ZoneId) =
        Span(date.minusDays(1).atTime(NIGHT_CUT).atZone(zone).toInstant(), date.atTime(NIGHT_CUT).atZone(zone).toInstant())

    /**
     * Time asleep in the night that ended on [date], or null if none was recorded. Naps are left out, awake stages
     * are taken off, and when a phone and a watch both recorded the night only one is used: with stages first, then the longer.
     */
    fun nightSleep(date: LocalDate, spans: List<SleepSpan>, zone: ZoneId): Duration? {
        val night = nightRange(date, zone)
        return spans
            .filter { it.end > it.start }
            .filter { s -> middle(s).let { it >= night.start && it < night.end } }
            .groupBy { it.source }.values
            .map { list -> list.any { it.staged } to mainSleep(list) }
            .filter { it.second > Duration.ZERO }
            .maxWithOrNull(compareBy({ it.first }, { it.second }))?.second
    }

    private fun middle(s: SleepSpan): Instant = s.start.plus(Duration.between(s.start, s.end).dividedBy(2))

    /** The longest block of sleep from one source, where sessions close together count as one block. */
    private fun mainSleep(list: List<SleepSpan>): Duration {
        val blocks = mutableListOf<MutableList<SleepSpan>>()
        var end = Instant.MIN
        for (s in list.sortedBy { it.start }) {
            if (blocks.isEmpty() || s.start > end.plus(NIGHT_GAP)) blocks += mutableListOf(s) else blocks.last() += s
            end = maxOf(end, s.end)
        }
        return blocks.maxOf { b -> union(b.flatMap { asleep(it) }) }
    }

    private fun asleep(s: SleepSpan): List<Span> {
        val out = mutableListOf<Span>()
        var from = s.start
        for (a in s.awake.sortedBy { it.start }) {
            if (a.start > from) out += Span(from, minOf(a.start, s.end))
            from = maxOf(from, a.end)
        }
        if (s.end > from) out += Span(from, s.end)
        return out
    }

    /** Total time covered, counting overlaps once. */
    private fun union(spans: List<Span>): Duration {
        var total = Duration.ZERO
        var end = Instant.MIN
        for (s in spans.sortedBy { it.start }) {
            val from = maxOf(s.start, end)
            if (s.end > from) { total += Duration.between(from, s.end); end = s.end }
        }
        return total
    }

    /** Average of the readings on each local day. */
    fun dailyAverage(days: List<LocalDate>, readings: List<Reading>, zone: ZoneId): List<DayValue> {
        val by = readings.groupBy { it.at.atZone(zone).toLocalDate() }
        return days.map { d -> DayValue(d, by[d]?.map { it.value }?.average()) }
    }

    /** The last reading on each local day. */
    fun dailyLast(days: List<LocalDate>, readings: List<Reading>, zone: ZoneId): List<DayValue> {
        val by = readings.groupBy { it.at.atZone(zone).toLocalDate() }
        return days.map { d -> DayValue(d, by[d]?.maxBy { it.at }?.value) }
    }

    fun latest(readings: List<Reading>): Reading? = readings.maxByOrNull { it.at }

    /** Average over the days that have data; null if none do. */
    fun average(days: List<DayValue>): Double? = days.mapNotNull { it.value }.takeIf { it.isNotEmpty() }?.average()

    /** Average steps without [today], which isn't over yet. */
    fun averageFullDays(days: List<DayValue>, today: LocalDate): Double? = average(days.filter { it.date != today })

    fun kg(value: Double): Double = (value * 10).roundToInt() / 10.0

    /** The bodyweight to offer: measured after the one in Settings was set, and different from it. Null = nothing to offer. */
    fun weightOffer(settingsKg: Double, settingsAt: Long, latest: Reading?): Reading? {
        if (latest == null || latest.value !in 20.0..400.0) return null
        if (latest.at.toEpochMilli() <= settingsAt || abs(kg(latest.value) - settingsKg) < 0.05) return null
        return latest.copy(value = kg(latest.value))
    }

    /** Same id for the same session however often it is saved; the start time keeps it unique after a reinstall. */
    fun workoutRecordId(startedAt: Long) = "rep-session-$startedAt"

    fun durationText(d: Duration): String = "${d.toMinutes() / 60} h ${d.toMinutes() % 60} min"
}
