package com.trimetric.app.importer

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

 data class ParsedMetric(val key: String, val label: String, val value: Double, val unit: String, val matchedText: String)

data class ScreenshotParseResult(val sourceGuess: String, val fullText: String, val metrics: List<ParsedMetric>)

class ScreenshotOcr {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun scan(context: Context, uri: Uri): ScreenshotParseResult {
        val image = InputImage.fromFilePath(context, uri)
        val text = recognizer.process(image).await().text
        val lower = text.lowercase()
        val source = when {
            "whoop" in lower || "recovery" in lower && "strain" in lower -> "WHOOP"
            "garmin" in lower || "body battery" in lower || "training readiness" in lower -> "Garmin"
            "oura" in lower || "readiness score" in lower -> "Oura"
            else -> "Не определён"
        }
        val parsed = text.lines().mapNotNull(::parseLine)
        return ScreenshotParseResult(source, text, parsed)
    }

    private fun parseLine(line: String): ParsedMetric? {
        val s = line.trim()
        if (s.isEmpty()) return null
        val patterns = listOf(
            Triple(Regex("(?i)\\b(HRV|heart rate variability)\\b.*?([0-9]+(?:[.,][0-9]+)?)\\s*(ms)?"), "hrv_rmssd", "ms"),
            Triple(Regex("(?i)\\b(resting heart rate|resting hr|rhr)\\b.*?([0-9]+(?:[.,][0-9]+)?)\\s*(bpm)?"), "resting_heart_rate", "bpm"),
            Triple(Regex("(?i)\\b(recovery|readiness)\\b.*?([0-9]+(?:[.,][0-9]+)?)\\s*%?"), "recovery_score", "%"),
            Triple(Regex("(?i)\\b(sleep score|sleep performance)\\b.*?([0-9]+(?:[.,][0-9]+)?)\\s*%?"), "sleep_score", "%"),
            Triple(Regex("(?i)\\b(strain)\\b.*?([0-9]+(?:[.,][0-9]+)?)"), "strain", "score"),
            Triple(Regex("(?i)\\b(body battery)\\b.*?([0-9]+(?:[.,][0-9]+)?)"), "body_battery", "score")
        )
        for ((regex, key, unit) in patterns) {
            val match = regex.find(s) ?: continue
            val label = match.groupValues[1]
            val number = match.groupValues[2].replace(',', '.').toDoubleOrNull() ?: continue
            if (number < 0 || number > 1000) return null
            return ParsedMetric(key, label, number, unit, s)
        }
        return null
    }

    fun close() = recognizer.close()
}
