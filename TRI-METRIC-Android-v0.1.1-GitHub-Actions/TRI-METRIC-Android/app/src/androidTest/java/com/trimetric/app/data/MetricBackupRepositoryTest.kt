package com.trimetric.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MetricBackupRepositoryTest {
    @Test
    fun mergeSkipsIdenticalRowsAndAbortsAllWritesWhenAKeyConflicts() = runBlocking {
        val database = inMemoryDatabase()
        try {
            val dao = database.metricDao()
            val stored = metric(id = 1, sourceRecordId = "existing", rawText = "private OCR")
            dao.insertAllStrict(listOf(stored))
            val repository = MetricBackupRepository(dao)

            val newRow = metric(id = 3, sourceRecordId = "new")
            val changedDuplicate = stored.copy(id = 2, measuredAt = 123L, rawText = null)
            val conflictBackup = MetricBackupCodec.decode(
                MetricBackupCodec.encode(listOf(changedDuplicate, newRow))
            )
            val conflict = repository.merge(conflictBackup)

            assertTrue(conflict is BackupMergeResult.Conflicts)
            assertEquals(1, dao.count())
            assertEquals(stored, dao.getAllForBackup().single())

            val exactDuplicate = stored.copy(id = 20, rawText = null)
            val successfulBackup = MetricBackupCodec.decode(
                MetricBackupCodec.encode(listOf(exactDuplicate, newRow))
            )
            val merged = repository.merge(successfulBackup)

            assertEquals(BackupMergeResult.Merged(1, 1), merged)
            assertEquals(2, dao.count())
            assertEquals("private OCR", dao.getAllForBackup().first().rawText)
            assertEquals(null, dao.getAllForBackup().last().rawText)
        } finally {
            database.close()
        }
    }

    @Test
    fun fullRestoreReplacesRowsAndExportOmitsRawText() = runBlocking {
        val database = inMemoryDatabase()
        try {
            val dao = database.metricDao()
            dao.insertAllStrict(listOf(metric(id = 1, rawText = "private OCR")))
            val repository = MetricBackupRepository(dao)
            val original = metric(
                id = 15,
                metricKey = "hrv_rmssd",
                value = -8.125,
                unit = "ms Ω",
                measuredAt = null,
                importedAt = -1_700_000_000_123L,
                source = "health_connect/источник",
                sourceRecordId = "id:исходный",
                confidence = 0.65000004f,
                rawText = "must not leave the database"
            )
            val backup = MetricBackupCodec.decode(MetricBackupCodec.encode(listOf(original)))

            repository.restore(backup)
            val restored = dao.getAllForBackup().single()
            assertEquals(original.copy(rawText = null), restored)

            database.openHelper.writableDatabase.execSQL(
                "UPDATE metric_observations SET rawText = ? WHERE id = ?",
                arrayOf("private OCR again", restored.id)
            )
            val storedWithRawText = dao.getAllForBackup().single()
            val exported = ByteArrayOutputStream()
            repository.exportTo(exported)
            val json = exported.toString(Charsets.UTF_8.name())
            assertFalse(json.contains("rawText"))
            assertFalse(json.contains("private OCR"))
            assertEquals(restored.copy(rawText = null), MetricBackupCodec.decode(json).records.single())
            assertEquals("private OCR again", storedWithRawText.rawText)
        } finally {
            database.close()
        }
    }

    private fun inMemoryDatabase(): TriMetricDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.inMemoryDatabaseBuilder(context, TriMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun metric(
        id: Long,
        metricKey: String = "recovery_score",
        value: Double = 67.25,
        unit: String = "%",
        measuredAt: Long? = 1_700_000_000_123L,
        importedAt: Long = 1_700_000_001_456L,
        source: String = "test",
        sourceRecordId: String,
        confidence: Float = 0.8f,
        rawText: String? = null
    ) = MetricEntity(
        id = id,
        metricKey = metricKey,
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
