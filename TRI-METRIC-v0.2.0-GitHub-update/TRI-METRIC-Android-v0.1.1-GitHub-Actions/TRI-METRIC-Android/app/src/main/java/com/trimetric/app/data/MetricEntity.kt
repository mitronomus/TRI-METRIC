package com.trimetric.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One normalized observation. Missing measurement time stays null; import time is never substituted. */
@Entity(
    tableName = "metric_observations",
    indices = [Index(value = ["source", "sourceRecordId"], unique = true), Index(value = ["metricKey", "measuredAt"])]
)
data class MetricEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val metricKey: String,
    val value: Double,
    val unit: String,
    val measuredAt: Long?,
    val importedAt: Long = System.currentTimeMillis(),
    val source: String,
    val sourceRecordId: String,
    val confidence: Float = 1f,
    val rawText: String? = null
)
