package com.tarek.tekanet.di

import android.content.Context
import androidx.room.Room
import com.tarek.tekanet.data.local.db.DeviceDao
import com.tarek.tekanet.data.local.db.UsageDao
import com.tarek.tekanet.data.local.db.TekaNetDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TekaNetDatabase =
        Room.databaseBuilder(context, TekaNetDatabase::class.java, "tekanet.db")
            // Still destructive: there are no migrations for 1..3, and writing them now
            // would be guesswork about shapes that shipped. What changed is that a wipe is
            // no longer silent in the numbers: a month with no day row reads as unknown
            // (UsageRepository.monthBytes), so an emptied table cannot lift a quota cut or
            // report a measured zero, and the fill puts the recent days back.
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideDeviceDao(database: TekaNetDatabase): DeviceDao = database.deviceDao()

    @Provides
    fun provideUsageDao(database: TekaNetDatabase): UsageDao = database.usageDao()
}
