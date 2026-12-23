package app.rep.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class HealthLogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2025, 3, 12)
    private fun at(text: String, z: ZoneId = zone): Instant = LocalDateTime.parse(text).atZone(z).toInstant()
    private fun sleep(a: String, b: String, source: String = "watch", staged: Boolean = false, awake: List<Span> = emptyList()) = SleepSpan(at(a), at(b), source, staged, awake)
    private fun min(m: Long) = Duration.ofMinutes(m)

    @Test fun dayIsLocalMidnightToMidnight() {
        val r = HealthLogic.dayRange(day, zone)
        assertEquals(Instant.parse("2025-03-11T18:30:00Z"), r.start)
        assertEquals(Instant.parse("2025-03-12T18:30:00Z"), r.end)
    }

    @Test fun clockChangeDaysAre23And25Hours() {
        val ny = ZoneId.of("America/New_York")
        fun hours(d: LocalDate) = HealthLogic.dayRange(d, ny).let { Duration.between(it.start, it.end).toHours() }
        assertEquals(23, hours(LocalDate.of(2025, 3, 9)))
        assertEquals(25, hours(LocalDate.of(2025, 11, 2)))
    }

    @Test fun lastDaysEndToday() =
        assertEquals(listOf(day.minusDays(2), day.minusDays(1), day), HealthLogic.lastDays(day, 3))

    @Test fun sleepAcrossMidnightBelongsToTheWakingDay() {
        val s = listOf(sleep("2025-03-11T23:30", "2025-03-12T07:00"))
        assertEquals(min(450), HealthLogic.nightSleep(day, s, zone))
        assertNull(HealthLogic.nightSleep(day.minusDays(1), s, zone))
        assertNull(HealthLogic.nightSleep(day.plusDays(1), s, zone))
    }

    @Test fun lateBedtimeAfterMidnightIsTheSameNight() =
        assertEquals(min(420), HealthLogic.nightSleep(day, listOf(sleep("2025-03-12T02:00", "2025-03-12T09:00")), zone))

    @Test fun afternoonNapIsNotAdded() =
        assertEquals(min(420), HealthLogic.nightSleep(day, listOf(sleep("2025-03-12T00:00", "2025-03-12T07:00"), sleep("2025-03-12T14:00", "2025-03-12T15:00")), zone))

    @Test fun shortWakingKeepsOneNight() =
        assertEquals(min(180 + 210), HealthLogic.nightSleep(day, listOf(sleep("2025-03-12T00:00", "2025-03-12T03:00"), sleep("2025-03-12T03:30", "2025-03-12T07:00")), zone))

    @Test fun phoneAndWatchAreNotAddedAndStagesWin() {
        val awake = listOf(Span(at("2025-03-12T03:00"), at("2025-03-12T03:20")))
        val s = listOf(sleep("2025-03-11T23:00", "2025-03-12T07:30", "phone"), sleep("2025-03-11T23:30", "2025-03-12T07:00", "watch", staged = true, awake = awake))
        assertEquals(min(430), HealthLogic.nightSleep(day, s, zone))
    }

    @Test fun overlappingSessionsFromOneSourceCountOnce() =
        assertEquals(min(420), HealthLogic.nightSleep(day, listOf(sleep("2025-03-12T00:00", "2025-03-12T06:00"), sleep("2025-03-12T05:00", "2025-03-12T07:00")), zone))

    @Test fun noSleepIsNullNotZero() {
        assertNull(HealthLogic.nightSleep(day, emptyList(), zone))
        val allAwake = listOf(Span(at("2025-03-12T00:00"), at("2025-03-12T01:00")))
        assertNull(HealthLogic.nightSleep(day, listOf(sleep("2025-03-12T00:00", "2025-03-12T01:00", awake = allAwake)), zone))
    }

    @Test fun readingsBucketByLocalDay() {
        val days = HealthLogic.lastDays(day, 3)
        // 00:10 local on the 12th is still the 11th in UTC.
        val r = listOf(Reading(at("2025-03-12T00:10"), 58.0), Reading(at("2025-03-12T08:00"), 60.0), Reading(at("2025-03-10T23:50"), 64.0))
        assertEquals(listOf(64.0, null, 59.0), HealthLogic.dailyAverage(days, r, zone).map { it.value })
        assertEquals(listOf(64.0, null, 60.0), HealthLogic.dailyLast(days, r, zone).map { it.value })
    }

    @Test fun averagesSkipMissingDaysAndToday() {
        val d = listOf(DayValue(day.minusDays(2), 8000.0), DayValue(day.minusDays(1), null), DayValue(day, 1000.0))
        assertEquals(4500.0, HealthLogic.average(d)!!, 0.0)
        assertEquals(8000.0, HealthLogic.averageFullDays(d, day)!!, 0.0)
        assertNull(HealthLogic.average(listOf(DayValue(day, null))))
    }

    @Test fun weightOfferedOnlyWhenNewerAndDifferent() {
        val r = Reading(Instant.ofEpochMilli(2000), 70.46)
        assertEquals(70.5, HealthLogic.weightOffer(68.0, 1000, r)!!.value, 0.0)
        assertEquals(70.5, HealthLogic.weightOffer(68.0, -1, r)!!.value, 0.0)
        assertNull(HealthLogic.weightOffer(68.0, 3000, r))
        assertNull(HealthLogic.weightOffer(68.0, 2000, r))
        assertNull(HealthLogic.weightOffer(70.5, 1000, r))
        assertNull(HealthLogic.weightOffer(68.0, 1000, null))
        assertNull(HealthLogic.weightOffer(68.0, 1000, r.copy(value = 0.0)))
    }

    @Test fun recordIdIsStablePerSession() {
        assertEquals(HealthLogic.workoutRecordId(5), HealthLogic.workoutRecordId(5))
        assertNotEquals(HealthLogic.workoutRecordId(5), HealthLogic.workoutRecordId(6))
    }
}
