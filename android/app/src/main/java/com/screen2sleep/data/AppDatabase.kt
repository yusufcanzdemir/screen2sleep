package com.screen2sleep.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [UsageEventEntity::class, ReadLogEntity::class, DiaryEntry::class, NudgeLog::class, NightArm::class],
    version = 5,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    abstract fun diaryDao(): DiaryDao

    abstract fun nudgeDao(): NudgeDao

    abstract fun nightArmDao(): NightArmDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "screen2sleep.db").build()
    }
}
