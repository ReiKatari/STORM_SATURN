package com.stormsaturn.emulator.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.stormsaturn.emulator.database.converters.InstantConverter
import com.stormsaturn.emulator.database.daos.CheatDao
import com.stormsaturn.emulator.database.daos.CheatDatabaseDao
import com.stormsaturn.emulator.database.daos.CheatFolderDao
import com.stormsaturn.emulator.database.daos.GameDao
import com.stormsaturn.emulator.database.daos.PlayStatsDao
import com.stormsaturn.emulator.database.daos.RetroAchievementsDao
import com.stormsaturn.emulator.database.entities.CheatDatabaseEntity
import com.stormsaturn.emulator.database.entities.CheatEntity
import com.stormsaturn.emulator.database.entities.CheatFolderEntity
import com.stormsaturn.emulator.database.entities.GameEntity
import com.stormsaturn.emulator.database.entities.PlaySessionEntity
import com.stormsaturn.emulator.database.entities.PlayStatsEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAAchievementEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAAchievementSetEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAGameEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAGameHashEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAGameSetMetadata
import com.stormsaturn.emulator.database.entities.retroachievements.RALeaderboardEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAPendingAchievementSubmissionEntity
import com.stormsaturn.emulator.database.entities.retroachievements.RAUserAchievementEntity

@Database(
    version = 1,
    exportSchema = true,
    entities = [
        CheatDatabaseEntity::class,
        GameEntity::class,
        CheatFolderEntity::class,
        CheatEntity::class,
        RAGameEntity::class,
        RAAchievementSetEntity::class,
        RAAchievementEntity::class,
        RAUserAchievementEntity::class,
        RALeaderboardEntity::class,
        RAGameSetMetadata::class,
        RAGameHashEntity::class,
        RAPendingAchievementSubmissionEntity::class,
        PlayStatsEntity::class,
        PlaySessionEntity::class,
    ],
)
@TypeConverters(InstantConverter::class)
abstract class StormSaturnDatabase : RoomDatabase() {
    abstract fun cheatDatabaseDao(): CheatDatabaseDao
    abstract fun gameDao(): GameDao
    abstract fun cheatFolderDao(): CheatFolderDao
    abstract fun cheatDao(): CheatDao
    abstract fun achievementsDao(): RetroAchievementsDao
    abstract fun playStatsDao(): PlayStatsDao
}
