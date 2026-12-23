package app.rep.health

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Mass
import app.rep.RepApp
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Debug builds only. Made-up records for checking the health screens on an emulator:
 * `adb shell am broadcast -n app.rep/.health.HealthSeedReceiver -a seed` (or `-a heart` for the last finished session, `-a clear`).
 * Allow the writes first in Health Connect → App permissions → Rep. `pm grant` lets the records in too, but doesn't make
 * Rep a source for the Activity totals, so steps would stay empty.
 */
class HealthSeedReceiver : BroadcastReceiver() {
    private val zone = ZoneId.systemDefault()
    private fun off(t: Instant) = zone.rules.getOffset(t)
    private fun id(s: String) = Metadata.manualEntry("rep-test-$s")

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val client = HealthConnectClient.getOrCreate(context)
        RepApp.instance.scope.launch {
            val result = runCatching {
                when (intent.action) {
                    "seed" -> client.insertRecords(days())
                    "heart" -> client.insertRecords(heart())
                    "clear" -> clear(client)
                    else -> error("unknown action")
                }
            }
            Log.i("HealthSeed", "${intent.action}: ${result.exceptionOrNull() ?: "ok"}")
            pending.finish()
        }
    }

    private fun days(): List<Record> {
        val today = LocalDate.now()
        val now = Instant.now()
        val out = mutableListOf<Record>()
        val steps = listOf(6200L, 8450, 5100, 9900, 7300, 4800, 3240)
        val sleepMin = listOf(430L, 395, 465, 410, 380, 450, 440)
        val resting = listOf(61L, 60, 62, 59, 60, 58, 58)
        for (i in 0..6) {
            val d = today.minusDays(6L - i)
            val start = d.atStartOfDay(zone).toInstant()
            val end = minOf(start.plus(Duration.ofHours(20)), now)
            if (i != 2) out += StepsRecord(start, off(start), end, off(end), steps[i], id("steps-$d")) // one day left empty
            val bed = d.minusDays(1).atTime(23, 30).atZone(zone).toInstant()
            val up = bed.plus(Duration.ofMinutes(sleepMin[i] + 20))
            val awake = bed.plus(Duration.ofHours(3))
            out += SleepSessionRecord(bed, off(bed), up, off(up), id("sleep-$d"), stages = listOf(
                SleepSessionRecord.Stage(bed, awake, SleepSessionRecord.STAGE_TYPE_LIGHT),
                SleepSessionRecord.Stage(awake, awake.plusSeconds(1200), SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepSessionRecord.Stage(awake.plusSeconds(1200), up, SleepSessionRecord.STAGE_TYPE_DEEP),
            ))
            val r = minOf(start.plusSeconds(60), now)
            out += RestingHeartRateRecord(r, off(r), resting[i], id("resting-$d"))
        }
        for (k in 0..9) {
            val t = now.minus(Duration.ofDays(27L - 3 * k)).minusSeconds(60)
            out += WeightRecord(t, off(t), Mass.kilograms(69.0 + k * 0.15 + (k % 2) * 0.15), id("weight-$k"))
        }
        return out
    }

    /** 90 to 150 bpm across the last finished session. */
    private suspend fun heart(): List<Record> {
        val s = RepApp.instance.db.sessions().finishedNow().first()
        val a = Instant.ofEpochMilli(s.startedAt); val b = Instant.ofEpochMilli(s.endedAt!!)
        val gap = Duration.between(a, b).dividedBy(7)
        val samples = listOf(90L, 120, 150, 140, 130, 120).mapIndexed { i, bpm -> HeartRateRecord.Sample(a.plus(gap.multipliedBy(i + 1L)), bpm) }
        return listOf(HeartRateRecord(a, off(a), b, off(b), samples, id("heart-${s.id}")))
    }

    private suspend fun clear(client: HealthConnectClient) {
        val all = androidx.health.connect.client.time.TimeRangeFilter.between(Instant.EPOCH, Instant.now().plusSeconds(86400))
        // Health Connect only ever deletes the calling app's own records.
        listOf(StepsRecord::class, SleepSessionRecord::class, RestingHeartRateRecord::class, WeightRecord::class, HeartRateRecord::class, ExerciseSessionRecord::class).forEach { client.deleteRecords(it, all) }
    }
}
