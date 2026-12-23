package app.rep.health

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.ZoneId
import kotlin.reflect.KClass

/** Health Connect: part of Android from 14, a separate Play Store app on 12 and 13. */
class HealthConnectSource(private val context: Context) : HealthSource {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    override fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthStatus.READY
        // The library gives one answer for "missing" and "too old", so look for the app itself.
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
            if (Build.VERSION.SDK_INT >= 34 || installed()) HealthStatus.NEEDS_UPDATE else HealthStatus.NEEDS_INSTALL
        else -> HealthStatus.UNAVAILABLE
    }

    private fun installed() = try {
        context.packageManager.getPackageInfo(PROVIDER, 0); true
    } catch (_: PackageManager.NameNotFoundException) { false }

    override suspend fun granted(): Set<HealthType> {
        val g = client.permissionController.getGrantedPermissions()
        return READ.filterValues { it in g }.keys
    }

    override suspend fun canWriteWorkouts() = WRITE_WORKOUT in client.permissionController.getGrantedPermissions()

    // Some versions answer 0 rather than nothing for a day without data; neither is worth showing.
    override suspend fun steps(range: Span): Long? =
        client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range.filter()))[StepsRecord.COUNT_TOTAL]?.takeIf { it > 0 }

    override suspend fun heart(range: Span): HeartStats? {
        val r = client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX), range.filter()))
        val avg = r[HeartRateRecord.BPM_AVG]?.takeIf { it > 0 } ?: return null
        val peak = r[HeartRateRecord.BPM_MAX] ?: return null
        return HeartStats(avg.toInt(), peak.toInt())
    }

    override suspend fun resting(range: Span) = read(RestingHeartRateRecord::class, range).map { Reading(it.time, it.beatsPerMinute.toDouble()) }

    override suspend fun weight(range: Span) = read(WeightRecord::class, range).map { Reading(it.time, it.weight.inKilograms) }

    override suspend fun sleep(range: Span) = read(SleepSessionRecord::class, range).map { s ->
        SleepSpan(s.startTime, s.endTime, s.metadata.dataOrigin.packageName, staged = s.stages.isNotEmpty(),
            awake = s.stages.filter { it.stage in AWAKE }.map { Span(it.startTime, it.endTime) })
    }

    private suspend fun <T : Record> read(type: KClass<T>, range: Span): List<T> {
        val out = mutableListOf<T>()
        var page: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(type, range.filter(), pageToken = page))
            out += r.records
            page = r.pageToken
        } while (!page.isNullOrEmpty())
        return out
    }

    override suspend fun writeWorkout(w: Workout) {
        val rules = ZoneId.systemDefault().rules
        client.insertRecords(listOf(
            ExerciseSessionRecord(
                startTime = w.start, startZoneOffset = rules.getOffset(w.start),
                endTime = w.end, endZoneOffset = rules.getOffset(w.end),
                metadata = Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE), w.recordId, w.version),
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, title = w.title,
            )
        ))
    }

    override suspend fun revokeAll() = client.permissionController.revokeAllPermissions()

    private fun Span.filter() = TimeRangeFilter.between(start, end)

    companion object {
        /** The separate app on Android 12 and 13. */
        const val PROVIDER = "com.google.android.apps.healthdata"

        val READ: Map<HealthType, String> = mapOf(
            HealthType.STEPS to HealthPermission.getReadPermission(StepsRecord::class),
            HealthType.HEART to HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthType.RESTING to HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthType.SLEEP to HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthType.WEIGHT to HealthPermission.getReadPermission(WeightRecord::class),
        )
        val WRITE_WORKOUT: String = HealthPermission.getWritePermission(ExerciseSessionRecord::class)

        private val AWAKE = setOf(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED)
    }
}
