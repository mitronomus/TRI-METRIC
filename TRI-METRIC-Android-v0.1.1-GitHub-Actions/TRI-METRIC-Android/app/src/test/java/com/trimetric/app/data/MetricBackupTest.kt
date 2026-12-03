package com.trimetric.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricBackupTest {
    @Test
    fun roundTripPreservesAllPortableFieldsAndOmitsRawText() {
        val original = metric(
            id = 42,
            value = -123.45678901234567,
            unit = "ms Ω",
            measuredAt = -1_234_567_890_123L,
            importedAt = 1_700_000_000_123L,
            source = "health_connect/источник",
            sourceRecordId = "record:точный-id",
            confidence = 0.65000004f,
            rawText = "private OCR text"
        )

        val encoded = MetricBackupCodec.encode(listOf(original), exportedAt = 1_800_000_000_000L)
        val decoded = MetricBackupCodec.decode(encoded)

        assertFalse(encoded.contains("rawText"))
        assertFalse(encoded.contains("private OCR text"))
        assertEquals(1_800_000_000_000L, decoded.exportedAt)
        assertEquals(original.copy(rawText = null), decoded.records.single())
    }

    @Test
    fun decoderRejectsUnsupportedVersionAndDuplicateSourceIdentifiers() {
        val valid = MetricBackupCodec.encode(listOf(metric()))
        val unsupported = valid.replace("\"formatVersion\": 1", "\"formatVersion\": 99")
        assertInvalidBackup(unsupported)

        val duplicateSourceId = MetricBackupCodec.encode(
            listOf(metric(id = 1, sourceRecordId = "one"), metric(id = 2, sourceRecordId = "two"))
        ).replace("\"sourceRecordId\": \"two\"", "\"sourceRecordId\": \"one\"")
        assertInvalidBackup(duplicateSourceId)
    }

    @Test
    fun mergePlannerSkipsExactRecordsAndReportsConflictsWithoutRewritingFields() {
        val existing = metric(id = 10, rawText = "stored OCR")
        val duplicateFromBackup = existing.copy(id = 900, rawText = null)
        val newRecord = metric(id = 11, sourceRecordId = "second")
        val plan = MetricBackupMergePlanner.plan(
            listOf(duplicateFromBackup, newRecord),
            listOf(existing)
        )

        assertEquals(1, plan.duplicateCount)
        assertEquals(listOf(newRecord), plan.additions)
        assertTrue(plan.conflicts.isEmpty())

        val changedTimestamp = duplicateFromBackup.copy(measuredAt = 123L)
        val conflictPlan = MetricBackupMergePlanner.plan(
            listOf(newRecord, changedTimestamp),
            listOf(existing)
        )
        assertTrue(conflictPlan.additions.contains(newRecord))
        assertEquals(listOf("test:source-1"), conflictPlan.conflicts)
    }

    private fun assertInvalidBackup(content: String) {
        try {
            MetricBackupCodec.decode(content)
            throw AssertionError("Expected an invalid backup to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected for malformed or unsupported backup content.
        }
    }

    private fun metric(
        id: Long = 1,
        value: Double = 67.25,
        unit: String = "%",
        measuredAt: Long? = 1_700_000_000_123L,
        importedAt: Long = 1_700_000_001_456L,
        source: String = "test",
        sourceRecordId: String = "source-1",
        confidence: Float = 0.8f,
        rawText: String? = null
    ) = MetricEntity(
        id = id,
        metricKey = "recovery_score",
        value = value,
        unit = unit,
        measuredAt = measuredAt,
        importedAt = importedAt,
        source = source,
        sourceRecordId = sourceRecordId,
        confidence = confidence,
        rawText = rawText
    )
}
