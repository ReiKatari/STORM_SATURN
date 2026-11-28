package com.stormsaturn.emulator.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.stormsaturn.emulator.database.StormSaturnDatabase
import com.stormsaturn.emulator.database.callback.CustomCheatCreationCallback
import com.stormsaturn.emulator.database.daos.PlayStatsDao
import com.stormsaturn.emulator.database.daos.RetroAchievementsDao
import com.stormsaturn.emulator.impl.retroachievements.NoCacheRetroAchievementsDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private const val DB_NAME = "storm-saturn-database"

    @Provides
    @IntoSet
    fun provideCustomCheatDatabaseCreationCallback(): RoomDatabase.Callback {
        return CustomCheatCreationCallback()
    }

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        callbacks: Set<@JvmSuppressWildcards RoomDatabase.Callback>,
    ): StormSaturnDatabase {
        return Room.databaseBuilder(context, StormSaturnDatabase::class.java, DB_NAME)
            .apply {
                callbacks.forEach { addCallback(it) }
            }
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideRAAchievementsDao(database: StormSaturnDatabase): RetroAchievementsDao {
        return NoCacheRetroAchievementsDao(database.achievementsDao())
    }

    @Provides
    fun providePlayStatsDao(database: StormSaturnDatabase): PlayStatsDao {
        return database.playStatsDao()
    }
}
