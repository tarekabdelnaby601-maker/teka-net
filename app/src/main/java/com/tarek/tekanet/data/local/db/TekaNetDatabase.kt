package com.tarek.tekanet.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        DeviceEntity::class,
        UsageDayEntity::class,
        AppUsageEntity::class,
        SettingsCacheEntity::class,
        AppIconEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class TekaNetDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun usageDao(): UsageDao
}
