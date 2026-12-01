package com.screen2sleep.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [UsageEventEntity::class, ReadLogEntity::class, DiaryEntry::class, NudgeLog::class],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    abstract fun diaryDao(): DiaryDao

    abstract fun nudgeDao(): NudgeDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "screen2sleep.db").build()
    }
}
