package com.trimetric.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [MetricEntity::class], version = 1, exportSchema = true)
abstract class TriMetricDatabase : RoomDatabase() {
    abstract fun metricDao(): MetricDao

    companion object {
        @Volatile private var INSTANCE: TriMetricDatabase? = null
        fun get(context: Context): TriMetricDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                TriMetricDatabase::class.java,
                "tri_metric_local.db"
            ).build().also { INSTANCE = it }
        }
    }
}
