package com.stormsaturn.emulator.ui.settings.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.database.StormSaturnDatabase
import com.stormsaturn.emulator.domain.model.CheatGameSearchResult
import com.stormsaturn.emulator.domain.model.CheatImportProgress
import com.stormsaturn.emulator.domain.repositories.CheatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed class OnlineCheatsDownloadResult {
    data object OnlineUsrCheatImportStarted : OnlineCheatsDownloadResult()
    data class EmbeddedFallbackLoaded(val gamesCount: Int) : OnlineCheatsDownloadResult()
    data object Failed : OnlineCheatsDownloadResult()
}

@HiltViewModel
class CheatsPreferencesViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val cheatsRepository: CheatsRepository,
    private val database: StormSaturnDatabase,
) : ViewModel() {

    companion object {
        const val PREF_CHEATS_DOWNLOAD_MIRROR = "cheats_download_mirror"
        const val PREF_CHEATS_DB_LAST_UPDATED_MS = "cheats_db_last_updated_ms"

        const val MIRROR_AUTO = "auto"
        const val MIRROR_GITHUB_RAW = "github_raw"
        const val MIRROR_JSDELIVR = "jsdelivr"
        const val MIRROR_GHPROXY = "ghproxy"
    }

    fun importCheatsDatabase(databaseUri: Uri) {
        cheatsRepository.importCheats(databaseUri)
    }

    suspend fun getDatabaseStats(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        runCatching {
            val games = database.gameDao().getGameCount()
            val cheats = database.cheatDao().getCheatCount()
            games to cheats
        }.getOrDefault(0 to 0)
    }

    suspend fun clearCheatDatabase() = withContext(Dispatchers.IO) {
        cheatsRepository.clearAllCheatDatabases()
        PreferenceManager.getDefaultSharedPreferences(appContext)
            .edit()
            .remove(PREF_CHEATS_DB_LAST_UPDATED_MS)
            .apply()
    }

    suspend fun searchGames(query: String, limit: Int = 50): List<CheatGameSearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            cheatsRepository.searchGames(query.trim(), limit)
        }.getOrDefault(emptyList())
    }

    fun getDatabaseLastUpdatedMs(): Long {
        return PreferenceManager.getDefaultSharedPreferences(appContext)
            .getLong(PREF_CHEATS_DB_LAST_UPDATED_MS, 0L)
    }

    fun saveDatabaseUpdatedNow() {
        PreferenceManager.getDefaultSharedPreferences(appContext)
            .edit()
            .putLong(PREF_CHEATS_DB_LAST_UPDATED_MS, System.currentTimeMillis())
            .apply()
    }

    suspend fun downloadAndImportOnlineCheats(mirrorKey: String? = null): OnlineCheatsDownloadResult =
        withContext(Dispatchers.IO) {
            val (games, _) = getDatabaseStats()
            if (games > 0) OnlineCheatsDownloadResult.EmbeddedFallbackLoaded(games)
            else OnlineCheatsDownloadResult.Failed
        }

    fun areCheatsBeingImported(): Boolean = cheatsRepository.isCheatImportOngoing()

    fun observeCheatsImportProgress(): Flow<CheatImportProgress> = cheatsRepository.getCheatImportProgress()
}
