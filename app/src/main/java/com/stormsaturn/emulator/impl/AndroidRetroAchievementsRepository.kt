package com.stormsaturn.emulator.impl

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.core.content.edit
import androidx.work.*
import com.stormsaturn.emulator.common.retroachievements.RaAuthenticationMutationLeaseRegistry
import com.stormsaturn.emulator.common.retroachievements.RetroAchievementsEndpointProvider
import com.stormsaturn.emulator.common.suspendMapCatching
import com.stormsaturn.emulator.common.suspendRecoverCatching
import com.stormsaturn.emulator.common.suspendRunCatching
import com.stormsaturn.emulator.common.workers.RetroAchievementsSubmissionWorker
import com.stormsaturn.emulator.database.daos.RetroAchievementsDao
import com.stormsaturn.emulator.database.entities.retroachievements.*
import com.stormsaturn.emulator.domain.model.retroachievements.*
import com.stormsaturn.emulator.domain.model.retroachievements.exception.RAGameNotExist
import com.stormsaturn.emulator.domain.repositories.RetroAchievementsRepository
import com.stormsaturn.emulator.impl.emulator.SaturnRuntimeBridge
import com.stormsaturn.emulator.impl.mappers.retroachievements.mapToEntity
import com.stormsaturn.emulator.impl.mappers.retroachievements.mapToModel
import com.stormsaturn.emulator.utils.enumValueOfIgnoreCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import me.magnum.rcheevosapi.*
import me.magnum.rcheevosapi.exception.UserNotAuthenticatedException
import me.magnum.rcheevosapi.model.*
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class AndroidRetroAchievementsRepository(
    private val raApi: RAApi,
    private val retroAchievementsDao: RetroAchievementsDao,
    private val raUserAuthStore: RAUserAuthStore,
    private val raUserProfileStore: RAUserProfileStore,
    private val sharedPreferences: SharedPreferences,
    private val context: Context,
    private val endpointProvider: RetroAchievementsEndpointProvider,
) : RetroAchievementsRepository {

    private val authenticationLeaseRegistry = RaAuthenticationMutationLeaseRegistry()

    private companion object {
        const val RA_HASH_LIBRARY_LAST_UPDATED = "ra_hash_library_last_updated"
        const val PENDING_ACHIEVEMENT_SUBMISSION_WORKER_NAME = "ra_pending_achievement_submission_worker"
        const val RA_UNOFFICIAL_ENABLED = "ra_unofficial_enabled"
        const val RA_TRACE_TAG = "RATrace"
        const val MAX_RA_AWARD_OFFSET_SECONDS = 14L * 24L * 60L * 60L
    }

    override fun observeKnownAchievementHashes() = retroAchievementsDao.observeAllGameHashes()

    override fun observeRomCoverIcons() = retroAchievementsDao.observeRomCoverIcons()
        .map { rows ->
            rows.filterNot {
                it.iconUrl.contains("/Images/000001") ||
                    it.iconUrl.contains("/Images/000000") ||
                    it.iconUrl.endsWith("000001.png") ||
                    it.iconUrl.endsWith("000000.png")
            }.associate { it.hash to it.iconUrl }
        }

    override fun observeUserProfile() = raUserProfileStore.observeUserProfile()

    override suspend fun refreshUserProfile() {
        if (raUserAuthStore.getUserAuth() !is RAUserAuth.Authenticated) return
        raApi.refreshUserProfile()
    }

    override suspend fun isUserAuthenticated(): Boolean =
        raUserAuthStore.getUserAuth() is RAUserAuth.Authenticated

    override fun isUserAuthenticatedSync(): Boolean {
        val username = sharedPreferences.getString("ra_username", null)
        val token = sharedPreferences.getString("ra_token", null)
        return !username.isNullOrBlank() && !token.isNullOrBlank()
    }

    override suspend fun getUserAuthentication(): RAUserAuth? = raUserAuthStore.getUserAuth()

    override suspend fun login(username: String, password: String): Result<Unit> {
        if (username.isBlank() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Username and password cannot be blank"))
        }
        if (!authenticationLeaseRegistry.tryBeginMutation()) {
            return Result.failure(IllegalStateException("RetroAchievements authentication is locked"))
        }
        return try {
            raApi.login(username, password).also { result ->
                if (result.isFailure) {
                    raUserAuthStore.clearUserAuth()
                    raUserProfileStore.clearUserProfile()
                }
            }
        } finally {
            authenticationLeaseRegistry.endMutation()
        }
    }

    override suspend fun logout(): Boolean {
        if (!authenticationLeaseRegistry.tryBeginMutation()) return false
        return try {
            raUserAuthStore.clearUserAuth()
            raUserProfileStore.clearUserProfile()
            retroAchievementsDao.deleteAllUserUnlockedAchievements()
            retroAchievementsDao.deleteAllPendingAchievementSubmissions()
            true
        } finally {
            authenticationLeaseRegistry.endMutation()
        }
    }

    override suspend fun logoutIfAuthenticationMatches(expectedUsername: String, expectedToken: String): Boolean {
        if (!authenticationLeaseRegistry.tryBeginMutation()) return false
        return try {
            if (!raUserAuthStore.clearUserAuthIfMatches(expectedUsername, expectedToken)) return false
            raUserProfileStore.clearUserProfile()
            retroAchievementsDao.deleteAllUserUnlockedAchievements()
            retroAchievementsDao.deleteAllPendingAchievementSubmissions()
            true
        } finally {
            authenticationLeaseRegistry.endMutation()
        }
    }

    override suspend fun acquireRuntimeAuthenticationLease(leaseId: String, expectedAuthentication: RAUserAuth.Authenticated): Boolean {
        return authenticationLeaseRegistry.tryAcquireRuntimeLease(leaseId) && raUserAuthStore.getUserAuth() == expectedAuthentication
    }

    override fun releaseRuntimeAuthenticationLease(leaseId: String): Boolean =
        authenticationLeaseRegistry.releaseRuntimeLease(leaseId)

    override fun handoffRuntimeAuthenticationLeaseToLogout(leaseId: String): Boolean =
        authenticationLeaseRegistry.handoffRuntimeLeaseToLogout(leaseId)

    override suspend fun completeRuntimeAuthenticationLogout(
        leaseId: String,
        expectedUsername: String,
        expectedToken: String,
    ): Boolean {
        if (!authenticationLeaseRegistry.tryBeginLogoutFromHandoff(leaseId)) return false
        return try {
            if (!raUserAuthStore.clearUserAuthIfMatches(expectedUsername, expectedToken)) return false
            raUserProfileStore.clearUserProfile()
            retroAchievementsDao.deleteAllUserUnlockedAchievements()
            retroAchievementsDao.deleteAllPendingAchievementSubmissions()
            true
        } finally {
            authenticationLeaseRegistry.endMutation()
        }
    }

    override suspend fun getCachedUserGameData(gameHash: String, forHardcoreMode: Boolean): Result<RAUserGameData?> = suspendRunCatching {
        val gameId = retroAchievementsDao.getGameHashEntity(gameHash)?.let { RAGameId(it.gameId) } ?: return@suspendRunCatching null
        val gameData = retroAchievementsDao.getGameWithSets(gameId.id)?.mapToModel()
        val userUnlocks = retroAchievementsDao.getGameUserUnlockedAchievements(gameId.id, forHardcoreMode).map { it.achievementId }
        buildUserGameData(gameData, userUnlocks, forHardcoreMode)
    }

    override suspend fun getUserGameData(gameHash: String, forHardcoreMode: Boolean): Result<RAUserGameData?> =
        getUserGameDataInternal(gameHash, forHardcoreMode, forceRefresh = false)

    override suspend fun refreshUserGameData(gameHash: String, forHardcoreMode: Boolean): Result<RAUserGameData?> =
        getUserGameDataInternal(gameHash, forHardcoreMode, forceRefresh = true)

    private suspend fun getUserGameDataInternal(
        gameHash: String,
        forHardcoreMode: Boolean,
        forceRefresh: Boolean,
    ): Result<RAUserGameData?> {
        val gameIdResult = getGameIdFromGameHash(gameHash, forceRefreshHashLibrary = forceRefresh)
        if (gameIdResult.isFailure) return Result.failure(gameIdResult.exceptionOrNull()!!)
        val gameId = gameIdResult.getOrThrow() ?: return Result.success(null)
        val currentMetadata = CurrentGameSetMetadata(gameId, retroAchievementsDao.getGameSetMetadata(gameId.id))
        val gameDataResult = fetchGameData(gameId, gameHash, currentMetadata, forceRefresh)
        if (gameDataResult.isFailure) return Result.failure(gameDataResult.exceptionOrNull()!!)
        val userUnlocksResult = fetchGameUserUnlockedAchievements(gameId, forHardcoreMode, currentMetadata, forceRefresh)
        if (userUnlocksResult.isFailure) return Result.failure(userUnlocksResult.exceptionOrNull()!!)
        return Result.success(buildUserGameData(gameDataResult.getOrThrow(), userUnlocksResult.getOrThrow(), forHardcoreMode))
    }

    override suspend fun getRuntimeUserAchievements(achievements: List<RAUserAchievement>): List<RARuntimeUserAchievement> =
        withContext(Dispatchers.Default) {
            achievements.map { userAchievement ->
                val (progress, target) = SaturnRuntimeBridge.getMeasuredProgress(userAchievement.achievement.id)
                RARuntimeUserAchievement(
                    userAchievement = userAchievement,
                    progress = progress,
                    target = target,
                )
            }
        }

    override suspend fun getRuntimeAchievementBuckets(): List<RASimpleRuntimeAchievementBucketEntry> =
        withContext(Dispatchers.Default) {
            SaturnRuntimeBridge.getRuntimeBuckets()
        }

    override suspend fun getRuntimeSubsetIds(): List<Long> = emptyList()

    override suspend fun getGameSummary(gameHash: String): RAGameSummary? {
        val gameId = getGameIdFromGameHash(gameHash).getOrNull() ?: return null
        return getGameSummary(gameId)
    }

    override suspend fun getGameSummary(gameId: RAGameId): RAGameSummary? {
        return retroAchievementsDao.getGame(gameId.id)?.let {
            RAGameSummary(title = it.title, icon = URL(it.icon), richPresencePatch = it.richPresencePatch)
        }
    }

    override suspend fun getAchievementSetSummary(setId: RASetId): RAAchievementSetSummary? {
        return retroAchievementsDao.getAchievementSet(setId.id)?.let {
            RAAchievementSetSummary(
                setId = it.id,
                gameId = RAGameId(it.gameId),
                title = it.title,
                type = runCatching { enumValueOfIgnoreCase<RAAchievementSet.Type>(it.type) }.getOrDefault(RAAchievementSet.Type.Core),
                iconUrl = URL(it.iconUrl),
            )
        }
    }

    override suspend fun getAchievement(achievementId: Long): Result<RAAchievement?> = suspendRunCatching {
        retroAchievementsDao.getAchievement(achievementId)?.mapToModel()
    }

    override suspend fun isAchievementUnlocked(gameId: Long, achievementId: Long, forHardcoreMode: Boolean): Boolean {
        return runCatching {
            retroAchievementsDao.getGameUserUnlockedAchievements(gameId, forHardcoreMode).any { it.achievementId == achievementId }
        }.getOrDefault(false)
    }

    override suspend fun awardAchievement(achievement: RAAchievement, forHardcoreMode: Boolean): Result<RAAwardAchievementResponse> {
        val result = submitAchievementAward(achievement.id, achievement.gameId, forHardcoreMode)
        if (result.isFailure && !forHardcoreMode && builtInRetryEnabled()) {
            scheduleAchievementSubmissionJob()
        }
        return result
    }

    override suspend fun awardAchievementForAuthentication(
        achievement: RAAchievement,
        forHardcoreMode: Boolean,
        expectedAuthentication: RAUserAuth.Authenticated,
    ): Result<RAAwardAchievementResponse> {
        if (raUserAuthStore.getUserAuth() != expectedAuthentication) {
            return Result.failure(UserNotAuthenticatedException())
        }
        val result = submitAchievementAward(achievement.id, achievement.gameId, forHardcoreMode, expectedAuthentication = expectedAuthentication)
        if (result.isFailure && !forHardcoreMode && builtInRetryEnabled()) {
            scheduleAchievementSubmissionJob()
        }
        return result
    }

    override suspend fun submitPendingAchievements(): Result<Unit> {
        if (!builtInRetryEnabled()) return Result.success(Unit)
        retroAchievementsDao.getPendingAchievementSubmissions().forEach {
            if (it.forHardcoreMode) {
                retroAchievementsDao.removePendingAchievementSubmission(it)
                return@forEach
            }
            val submissionResult = submitAchievementAward(it.achievementId, RAGameId(it.gameId), it.forHardcoreMode, it.createdAtEpochMs)
            if (submissionResult.isFailure) return submissionResult.map { }
            retroAchievementsDao.removePendingAchievementSubmission(it)
        }
        return Result.success(Unit)
    }

    override suspend fun enqueueOfflineCasualAchievement(gameId: Long, achievementId: Long) {
        retroAchievementsDao.addUserAchievement(RAUserAchievementEntity(gameId, achievementId, true, false))
        if (!builtInRetryEnabled()) return
        retroAchievementsDao.addPendingAchievementSubmission(
            RAPendingAchievementSubmissionEntity(
                achievementId = achievementId,
                gameId = gameId,
                forHardcoreMode = false,
                createdAtEpochMs = Clock.System.now().toEpochMilliseconds(),
            ),
        )
        scheduleAchievementSubmissionJob()
    }

    override fun observePendingAchievementSubmissionsCount() =
        retroAchievementsDao.observePendingAchievementSubmissionCount()

    override suspend fun syncPendingAchievementsWithReport(): PendingAchievementsSyncSummary = withContext(Dispatchers.IO) {
        val pending = retroAchievementsDao.getPendingAchievementSubmissions()
        if (pending.isEmpty()) {
            return@withContext PendingAchievementsSyncSummary(0, 0, 0)
        }
        if (endpointProvider.currentSnapshot().apiUrl == null) {
            return@withContext PendingAchievementsSyncSummary(pending.size, 0, pending.size, lastErrorMessage = "Proxy unavailable")
        }
        var succeeded = 0
        var failed = 0
        var discardedHardcore = 0
        var lastError: String? = null
        pending.forEach { item ->
            if (item.forHardcoreMode) {
                retroAchievementsDao.removePendingAchievementSubmission(item)
                discardedHardcore++
                return@forEach
            }
            val res = submitAchievementAward(item.achievementId, RAGameId(item.gameId), item.forHardcoreMode, item.createdAtEpochMs)
            if (res.isSuccess) {
                retroAchievementsDao.removePendingAchievementSubmission(item)
                succeeded++
            } else {
                failed++
                lastError = res.exceptionOrNull()?.localizedMessage ?: res.exceptionOrNull()?.javaClass?.simpleName
            }
        }
        PendingAchievementsSyncSummary(pending.size, succeeded, failed, discardedHardcore, lastError)
    }

    override suspend fun getLeaderboard(leaderboardId: Long): RALeaderboard? =
        retroAchievementsDao.getLeaderboard(leaderboardId)?.mapToModel()

    override suspend fun getLeaderboardRanking(leaderboardId: Long, firstEntry: Int, count: Int): Result<RALeaderboardRanking> =
        raApi.getLeaderboardRanking(leaderboardId, firstEntry, count)

    override suspend fun submitLeaderboardEntry(leaderboardId: Long, value: Int): Result<RASubmitLeaderboardEntryResponse> =
        submitLeaderboardEntryInternal(leaderboardId, value, null)

    override suspend fun submitLeaderboardEntryForAuthentication(
        leaderboardId: Long,
        value: Int,
        expectedAuthentication: RAUserAuth.Authenticated,
    ): Result<RASubmitLeaderboardEntryResponse> {
        if (raUserAuthStore.getUserAuth() != expectedAuthentication) return Result.failure(UserNotAuthenticatedException())
        return submitLeaderboardEntryInternal(leaderboardId, value, expectedAuthentication)
    }

    private suspend fun submitLeaderboardEntryInternal(
        leaderboardId: Long,
        value: Int,
        expectedAuthentication: RAUserAuth.Authenticated?,
    ): Result<RASubmitLeaderboardEntryResponse> {
        val gameHash = retroAchievementsDao.getLeaderboard(leaderboardId)?.gameId?.let {
            retroAchievementsDao.getAnyGameHashForGameId(it)
        }
        return if (expectedAuthentication == null) {
            raApi.submitLeaderboardEntry(leaderboardId, value, gameHash)
        } else {
            raApi.submitLeaderboardEntryForAuthentication(leaderboardId, value, expectedAuthentication, gameHash)
        }
    }

    override suspend fun startSession(gameHash: String, forHardcoreMode: Boolean): Result<Unit> {
        val gameId = getGameIdFromGameHash(gameHash).getOrNull() ?: return Result.failure(RAGameNotExist(gameHash))
        return raApi.startSession(gameId, gameHash, forHardcoreMode)
    }

    override suspend fun sendSessionHeartbeat(gameHash: String, forHardcoreMode: Boolean, richPresenceDescription: String?) {
        val gameId = getGameIdFromGameHash(gameHash).getOrNull() ?: return
        raApi.sendPing(gameId, gameHash, forHardcoreMode, richPresenceDescription)
    }

    private suspend fun submitAchievementAward(
        achievementId: Long,
        gameId: RAGameId,
        forHardcoreMode: Boolean,
        awardTimestampEpochMs: Long? = null,
        expectedAuthentication: RAUserAuth.Authenticated? = null,
    ): Result<RAAwardAchievementResponse> {
        val userAchievement = RAUserAchievementEntity(gameId.id, achievementId, true, forHardcoreMode)
        if (!forHardcoreMode) retroAchievementsDao.addUserAchievement(userAchievement)
        val gameHash = retroAchievementsDao.getAnyGameHashForGameId(gameId.id)
        val offsetSeconds = awardTimestampEpochMs?.let {
            val elapsed = ((Clock.System.now().toEpochMilliseconds() - it) / 1000L).coerceAtLeast(0L)
            elapsed.coerceAtMost(MAX_RA_AWARD_OFFSET_SECONDS).takeIf { s -> s > 0L }
        }
        val res = if (expectedAuthentication == null) {
            raApi.awardAchievement(achievementId, forHardcoreMode, gameHash, offsetSeconds)
        } else {
            raApi.awardAchievementForAuthentication(achievementId, forHardcoreMode, expectedAuthentication, gameHash, offsetSeconds)
        }
        return res.onSuccess {
            if (forHardcoreMode) retroAchievementsDao.addUserAchievement(userAchievement)
        }.onFailure {
            if (!forHardcoreMode && builtInRetryEnabled()) {
                retroAchievementsDao.addPendingAchievementSubmission(
                    RAPendingAchievementSubmissionEntity(
                        achievementId = achievementId,
                        gameId = gameId.id,
                        forHardcoreMode = false,
                        createdAtEpochMs = awardTimestampEpochMs ?: Clock.System.now().toEpochMilliseconds(),
                    ),
                )
            }
        }
    }

    private suspend fun getGameIdFromGameHash(gameHash: String, forceRefreshHashLibrary: Boolean = false): Result<RAGameId?> {
        val cachedGameId = retroAchievementsDao.getGameHashEntity(gameHash)?.let { RAGameId(it.gameId) }
        if (!forceRefreshHashLibrary && cachedGameId != null && !mustRefreshHashLibrary()) {
            return Result.success(cachedGameId)
        }
        return raApi.getGameHashList()
            .onSuccess { gameHashes ->
                retroAchievementsDao.updateGameHashLibrary(gameHashes.map { RAGameHashEntity(it.key, it.value.id) })
                sharedPreferences.edit { putLong(RA_HASH_LIBRARY_LAST_UPDATED, Clock.System.now().toEpochMilliseconds()) }
            }
            .map { it[gameHash] }
            .suspendRecoverCatching { cachedGameId ?: retroAchievementsDao.getGameHashEntity(gameHash)?.let { RAGameId(it.gameId) } }
    }

    private suspend fun fetchGameData(
        gameId: RAGameId,
        gameHash: String,
        gameSetMetadata: CurrentGameSetMetadata,
        forceRefresh: Boolean,
    ): Result<RAGame?> {
        val cachedGame = suspendRunCatching { retroAchievementsDao.getGameWithSets(gameId.id)?.mapToModel() }.getOrNull()
        return if (forceRefresh || mustRefreshAchievementSet(gameSetMetadata.currentMetadata) || cachedGame == null) {
            raApi.getGameAchievementSets(gameHash).suspendMapCatching { game ->
                val sets = game.sets.map { it.mapToEntity() }
                val achievementEntities = game.sets.flatMap { set -> set.achievements.map { it.mapToEntity() } }
                val leaderboardEntities = game.sets.flatMap { set -> set.leaderboards.map { it.mapToEntity() } }
                val gameEntity = RAGameEntity(game.id.id, game.richPresencePatch, game.title, game.icon.toString())
                retroAchievementsDao.updateGameData(gameEntity, sets, achievementEntities, leaderboardEntities)
                retroAchievementsDao.updateGameSetMetadata(gameSetMetadata.withNewAchievementSetUpdate())
                game
            }.suspendRecoverCatching { cachedGame ?: throw it }
        } else {
            Result.success(cachedGame)
        }
    }

    private suspend fun fetchGameUserUnlockedAchievements(
        gameId: RAGameId,
        forHardcoreMode: Boolean,
        gameSetMetadata: CurrentGameSetMetadata,
        forceRefresh: Boolean,
    ): Result<List<Long>> {
        val cachedUnlocks = suspendRunCatching {
            retroAchievementsDao.getGameUserUnlockedAchievements(gameId.id, forHardcoreMode).map { it.achievementId }
        }.getOrDefault(emptyList())
        return if (forceRefresh || mustRefreshUserData(gameSetMetadata.currentMetadata, forHardcoreMode)) {
            raApi.getUserUnlockedAchievements(gameId, forHardcoreMode).onSuccess { unlocks ->
                val entities = unlocks.map { RAUserAchievementEntity(gameId.id, it, true, forHardcoreMode) }
                retroAchievementsDao.updateGameUserUnlockedAchievements(gameId.id, entities)
                retroAchievementsDao.updateGameSetMetadata(gameSetMetadata.withNewUserAchievementsUpdate(forHardcoreMode))
            }.suspendRecoverCatching { cachedUnlocks }
        } else {
            Result.success(cachedUnlocks)
        }
    }

    private fun mustRefreshHashLibrary(): Boolean {
        val last = Instant.fromEpochMilliseconds(sharedPreferences.getLong(RA_HASH_LIBRARY_LAST_UPDATED, 0))
        return (Clock.System.now() - last) > 1.days
    }

    private fun mustRefreshAchievementSet(meta: RAGameSetMetadata?): Boolean {
        val last = meta?.lastAchievementSetUpdated ?: return true
        return (Clock.System.now() - last) >= 7.days
    }

    private fun mustRefreshUserData(meta: RAGameSetMetadata?, forHardcoreMode: Boolean): Boolean {
        val last = if (forHardcoreMode) meta?.lastHardcoreUserDataUpdated else meta?.lastSoftcoreUserDataUpdated
        return last == null || (Clock.System.now() - last) >= 1.days
    }

    private fun scheduleAchievementSubmissionJob() {
        if (!builtInRetryEnabled()) return
        val req = OneTimeWorkRequestBuilder<RetroAchievementsSubmissionWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 60, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(PENDING_ACHIEVEMENT_SUBMISSION_WORKER_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    private fun builtInRetryEnabled(): Boolean = endpointProvider.currentSnapshot().builtInSyncEnabled

    private fun buildUserGameData(gameData: RAGame?, userUnlocks: List<Long>, forHardcoreMode: Boolean): RAUserGameData? {
        val includeUnofficial = sharedPreferences.getBoolean(RA_UNOFFICIAL_ENABLED, false)
        return gameData?.let { game ->
            val userSets = game.sets.map { set ->
                RAUserAchievementSet(
                    id = set.id,
                    gameId = set.gameId,
                    title = set.title,
                    type = set.type,
                    iconUrl = set.iconUrl,
                    achievements = set.achievements
                        .filter { it.type == RAAchievement.Type.CORE || (includeUnofficial && it.type == RAAchievement.Type.UNOFFICIAL) }
                        .map { RAUserAchievement(it, userUnlocks.contains(it.id), forHardcoreMode) },
                    leaderboards = set.leaderboards.filter { !it.hidden },
                )
            }
            RAUserGameData(game.id, game.title, game.icon, game.richPresencePatch, userSets)
        }
    }

    private class CurrentGameSetMetadata(private val gameId: RAGameId, initial: RAGameSetMetadata?) {
        var currentMetadata = initial
            private set

        fun withNewAchievementSetUpdate(): RAGameSetMetadata =
            (currentMetadata?.copy(lastAchievementSetUpdated = Clock.System.now())
                ?: RAGameSetMetadata(gameId.id, Clock.System.now(), null, null)).also { currentMetadata = it }

        fun withNewUserAchievementsUpdate(forHardcoreMode: Boolean): RAGameSetMetadata = if (forHardcoreMode) {
            (currentMetadata?.copy(lastHardcoreUserDataUpdated = Clock.System.now())
                ?: RAGameSetMetadata(gameId.id, null, null, Clock.System.now())).also { currentMetadata = it }
        } else {
            (currentMetadata?.copy(lastSoftcoreUserDataUpdated = Clock.System.now())
                ?: RAGameSetMetadata(gameId.id, null, Clock.System.now(), null)).also { currentMetadata = it }
        }
    }
}
