package com.trimetric.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MetricDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<MetricEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: MetricEntity): Long

    @Query("SELECT * FROM metric_observations ORDER BY importedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<MetricEntity>>

    @Query("SELECT COUNT(*) FROM metric_observations")
    suspend fun count(): Int

    @Query("SELECT * FROM metric_observations ORDER BY id")
    suspend fun getAllForBackup(): List<MetricEntity>

    @Query("DELETE FROM metric_observations")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAllStrict(items: List<MetricEntity>)

    @androidx.room.Transaction
    suspend fun restoreAll(items: List<MetricEntity>) {
        deleteAll()
        insertAllStrict(items)
    }

    @androidx.room.Transaction
    suspend fun mergeBackup(items: List<MetricEntity>): BackupMergeResult {
        val plan = MetricBackupMergePlanner.plan(items, getAllForBackup())
        if (plan.conflicts.isNotEmpty()) {
            return BackupMergeResult.Conflicts(plan.conflicts)
        }
        if (plan.additions.isNotEmpty()) {
            insertAllStrict(plan.additions.map { it.copy(id = 0, rawText = null) })
        }
        return BackupMergeResult.Merged(plan.additions.size, plan.duplicateCount)
    }
}
