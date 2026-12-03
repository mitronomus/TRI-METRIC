package com.trimetric.app.data

import java.io.InputStream
import java.io.OutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MetricBackupRepository(private val dao: MetricDao) {
    suspend fun exportTo(output: OutputStream): Int = withContext(Dispatchers.IO) {
        OutputStreamWriter(output, StandardCharsets.UTF_8).buffered().use { writer ->
            val records = dao.getAllForBackup()
            writer.write(MetricBackupCodec.encode(records))
            records.size
        }
    }

    suspend fun readBackup(input: InputStream): MetricBackup = withContext(Dispatchers.IO) {
        InputStreamReader(input, StandardCharsets.UTF_8).buffered().use { reader ->
            MetricBackupCodec.decode(reader.readText())
        }
    }

    suspend fun restore(backup: MetricBackup) {
        dao.restoreAll(backup.records.map { it.copy(rawText = null) })
    }

    suspend fun merge(backup: MetricBackup): BackupMergeResult =
        dao.mergeBackup(backup.records.map { it.copy(rawText = null) })
}
