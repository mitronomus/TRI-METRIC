package com.trimetric.app.data

/** Common contract for future first-party and file-based integrations. */
interface SourceAdapter {
    val sourceId: String
    suspend fun sync(sinceEpochMillis: Long?): List<MetricEntity>
}

object SourceIds {
    const val HEALTH_CONNECT = "health_connect"
    const val GARMIN = "garmin"
    const val WHOOP = "whoop"
    const val OURA = "oura"
    const val SCREENSHOT = "screenshot"
    const val CSV_ARCHIVE = "csv_archive"
    const val FIT_ARCHIVE = "fit_archive"
}
