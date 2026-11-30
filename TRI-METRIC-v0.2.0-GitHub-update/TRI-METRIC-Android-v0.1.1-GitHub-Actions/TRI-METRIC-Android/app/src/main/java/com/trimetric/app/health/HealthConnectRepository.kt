package com.trimetric.app.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.trimetric.app.data.MetricDao
import com.trimetric.app.data.MetricEntity
import java.time.Instant
import java.time.temporal.ChronoUnit

class HealthConnectRepository(private val context: Context, private val dao: MetricDao) {
    companion object {
        val permissions: Set<String> = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
        )
    }

    fun availability(): Int = HealthConnectClient.getSdkStatus(context)

    suspend fun syncRecent(days: Long = 30): Int {
        if (availability() != HealthConnectClient.SDK_AVAILABLE) return 0
        val client = HealthConnectClient.getOrCreate(context)
        val end = Instant.now()
        val start = end.minus(days, ChronoUnit.DAYS)
        val range = TimeRangeFilter.between(start, end)
        val rows = mutableListOf<MetricEntity>()

        val steps = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range))[StepsRecord.COUNT_TOTAL]
        if (steps != null) rows += MetricEntity(
            metricKey = "steps_period_total", value = steps.toDouble(), unit = "steps",
            measuredAt = end.toEpochMilli(), source = "health_connect", sourceRecordId = "steps:$days:${end.epochSecond}"
        )

        val resting = client.readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, timeRangeFilter = range))
        resting.records.forEach { r -> rows += MetricEntity(
            metricKey = "resting_heart_rate", value = r.beatsPerMinute.toDouble(), unit = "bpm",
            measuredAt = r.time.toEpochMilli(), source = "health_connect", sourceRecordId = "rhr:${r.metadata.id}"
        ) }

        val hrv = client.readRecords(ReadRecordsRequest(HeartRateVariabilityRmssdRecord::class, timeRangeFilter = range))
        hrv.records.forEach { r -> rows += MetricEntity(
            metricKey = "hrv_rmssd", value = r.heartRateVariabilityMillis, unit = "ms",
            measuredAt = r.time.toEpochMilli(), source = "health_connect", sourceRecordId = "hrv:${r.metadata.id}"
        ) }

        val sleep = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, timeRangeFilter = range))
        sleep.records.forEach { r -> rows += MetricEntity(
            metricKey = "sleep_duration", value = (r.endTime.epochSecond - r.startTime.epochSecond) / 3600.0,
            unit = "h", measuredAt = r.endTime.toEpochMilli(), source = "health_connect", sourceRecordId = "sleep:${r.metadata.id}"
        ) }

        dao.insertAll(rows)
        return rows.size
    }
}
