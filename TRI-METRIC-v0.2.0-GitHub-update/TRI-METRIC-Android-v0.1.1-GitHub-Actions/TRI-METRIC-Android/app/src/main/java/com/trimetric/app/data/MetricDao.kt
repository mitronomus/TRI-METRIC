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
}
