package com.stormsaturn.emulator.ui.emulator.component

import android.content.Context
import android.util.Log
import com.stormsaturn.emulator.common.network.buildStormSaturnRaUserAgent
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.retroachievements.RAEvent
import com.stormsaturn.emulator.domain.repositories.RetroAchievementsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.emulator.SaturnRuntimeBridge
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import me.magnum.rcheevosapi.model.RAAchievement
import me.magnum.rcheevosapi.model.RAUserAuth
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Connects native rcheevos 12.5.0 (inside libstormsaturn.so) with RetroAchievementsRepository,
 * enforcing HTTPS POST, unique User-Agent STORM_SATURN, live Hardcore/Encore/Unofficial rules,
 * offline Casual sync queue, and Dispatchers.IO network execution.
 */
class SaturnRaRuntimeBridge(
    private val context: Context,
    private val retroAchievementsRepository: RetroAchievementsRepository,
    private val settingsRepository: SettingsRepository,
    private val httpClient: OkHttpClient,
) {
    companion object {
        private const val TAG = "SaturnRaRuntime"
        private const val RA_ENDPOINT = "https://retroachievements.org/dorequest.php"
    }

    private val _events = MutableSharedFlow<RAEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RAEvent> = _events.asSharedFlow()

    private var pollJob: Job? = null
    private var pingJob: Job? = null
    @Volatile
    private var activeHandle: Long = 0L
    @Volatile
    private var activeGameHash: String = ""
    @Volatile
    private var activeHardcore: Boolean = false
    @Volatile
    private var activeCore: SaturnCoreEngine = SaturnCoreEngine.UNIFIED

    fun setHardcoreMode(enabled: Boolean) {
        activeHardcore = enabled
        val h = activeHandle
        if (h != 0L) {
            runCatching { NativeSaturnCore.nativeSetHardcoreMode(h, enabled) }
        }
    }

    fun startSession(
        scope: CoroutineScope,
        handle: Long,
        discPath: String,
        fallbackHash: String,
        hardcore: Boolean,
        coreEngine: SaturnCoreEngine,
    ) {
        stopSession()
        activeHandle = handle
        activeHardcore = hardcore
        activeCore = coreEngine

        pollJob = scope.launch(Dispatchers.Default) {
            val hash = runCatching {
                NativeSaturnCore.nativeGetLoadedRaHash(handle).ifBlank {
                    NativeSaturnCore.nativeComputeRaHash(discPath)
                }
            }.getOrDefault("").ifBlank { fallbackHash }
            activeGameHash = hash
            if (hash.isBlank()) return@launch

            val auth = withContext(Dispatchers.IO) {
                retroAchievementsRepository.getUserAuthentication() as? RAUserAuth.Authenticated
            } ?: return@launch

            val initialHardcore = activeHardcore
            val encoreEnabled = settingsRepository.isRetroAchievementsEncoreModeEnabled()
            NativeSaturnCore.nativeSetHardcoreMode(handle, initialHardcore)
            NativeSaturnCore.nativeRaClearAll(handle)

            val gameData = withContext(Dispatchers.IO) {
                retroAchievementsRepository.getUserGameData(hash, initialHardcore).getOrNull()
            } ?: return@launch

            val allAchievements = gameData.sets.flatMap { it.achievements }
            val achievementsById = allAchievements.associateBy { it.achievement.id }
            val allLeaderboards = gameData.sets.flatMap { it.leaderboards }
            SaturnRuntimeBridge.attachSession(handle, gameData.id.id, allAchievements.map { it.achievement.id })

            allAchievements.forEach { ua ->
                val shouldActivate = encoreEnabled || !ua.isUnlocked
                if (shouldActivate && ua.achievement.memoryAddress.isNotBlank()) {
                    NativeSaturnCore.nativeRaActivateAchievement(handle, ua.achievement.id.toInt(), ua.achievement.memoryAddress)
                }
            }
            allLeaderboards.forEach { lb ->
                if (lb.mem.isNotBlank()) {
                    NativeSaturnCore.nativeRaActivateLeaderboard(handle, lb.id.toInt(), lb.mem, lb.format.lowercase())
                }
            }
            val rpPatch = gameData.richPresencePatch
            if (!rpPatch.isNullOrBlank()) {
                NativeSaturnCore.nativeRaActivateRichPresence(handle, rpPatch)
            }

            // Start RA session via HTTPS POST on Dispatchers.IO
            val startResp = postNativeRequest(
                NativeSaturnCore.nativeRaBuildStartSessionRequest(
                    auth.username,
                    auth.token,
                    gameData.id.id.toInt(),
                    hash,
                    activeHardcore,
                ),
            )
            if (!isRaSuccessResponse(startResp)) {
                Log.w(TAG, "RA startsession returned non-success: ${extractRaError(startResp)}")
            }

            // Ping rich presence every 120s on Dispatchers.IO using live activeHardcore
            pingJob = launch(Dispatchers.IO) {
                while (isActive && activeHandle == handle) {
                    delay(120_000L)
                    runCatching {
                        val rp = NativeSaturnCore.nativeRaGetRichPresence(handle)
                        postNativeRequest(
                            NativeSaturnCore.nativeRaBuildPingRequest(
                                auth.username,
                                auth.token,
                                gameData.id.id.toInt(),
                                rp,
                                hash,
                                activeHardcore,
                            ),
                        )
                    }
                }
            }

            // Poll rcheevos events on Dispatchers.Default (~10Hz)
            while (isActive && activeHandle == handle) {
                while (true) {
                    val ev = NativeSaturnCore.nativeRaPollEvent(handle) ?: break
                    if (ev.size < 2) continue
                    val type = ev[0]
                    val id = ev[1].toLongOrNull() ?: 0L
                    when (type) {
                        "achievement_triggered" -> {
                            val ua = achievementsById[id]
                            _events.tryEmit(RAEvent.OnAchievementTriggered(id))
                            // Encore mode: trigger local popup for already-unlocked achievements without re-POSTing
                            if (encoreEnabled && ua?.isUnlocked == true) {
                                Log.i(TAG, "Encore mode local trigger for already-unlocked achievement $id")
                                continue
                            }
                            // Unofficial achievements (Flags == 5) NEVER submit h=1
                            val isUnofficial = ua?.achievement?.type == RAAchievement.Type.UNOFFICIAL
                            val submitHardcore = activeHardcore && !isUnofficial
                            launch(Dispatchers.IO) {
                                val resp = postNativeRequest(
                                    NativeSaturnCore.nativeRaBuildAwardRequest(
                                        auth.username,
                                        auth.token,
                                        id.toInt(),
                                        submitHardcore,
                                        hash,
                                    ),
                                )
                                if (isRaSuccessOrAlreadyAwarded(resp)) {
                                    Log.i(TAG, "Awarded achievement $id (hardcore=$submitHardcore)")
                                } else {
                                    val err = extractRaError(resp)
                                    Log.w(TAG, "Award achievement $id failed (hardcore=$submitHardcore): $err")
                                    // Casual-only offline unlock queueing per RetroAchievements rules
                                    if (!submitHardcore) {
                                        retroAchievementsRepository.enqueueOfflineCasualAchievement(gameData.id.id, id)
                                    } else {
                                        _events.tryEmit(RAEvent.OnServerError("awardachievement", id, -1, err))
                                    }
                                }
                            }
                        }
                        "achievement_primed" -> _events.tryEmit(RAEvent.OnAchievementPrimed(id))
                        "achievement_unprimed" -> _events.tryEmit(RAEvent.OnAchievementUnPrimed(id))
                        "leaderboard_started" -> _events.tryEmit(RAEvent.OnLeaderboardAttemptStarted(id, 0L, 0L))
                        "leaderboard_canceled" -> _events.tryEmit(RAEvent.OnLeaderboardAttemptCancelled(id, 0L, 0L))
                        "leaderboard_submitted" -> {
                            val score = ev.getOrNull(2)?.toIntOrNull() ?: 0
                            launch(Dispatchers.IO) {
                                val resp = postNativeRequest(
                                    NativeSaturnCore.nativeRaBuildLboardRequest(
                                        auth.username,
                                        auth.token,
                                        id.toInt(),
                                        score,
                                        hash,
                                    ),
                                )
                                if (isRaSuccessResponse(resp)) {
                                    _events.tryEmit(RAEvent.OnLeaderboardAttemptSubmitted(id, 0L, 0L, score.toString()))
                                } else {
                                    val err = extractRaError(resp)
                                    Log.w(TAG, "Leaderboard $id submission failed: $err")
                                    _events.tryEmit(RAEvent.OnLeaderboardSubmissionFailed(id, 0L, 0L, -1, err))
                                }
                            }
                        }
                    }
                }
                delay(100L)
            }
        }
    }

    fun stopSession() {
        pollJob?.cancel()
        pingJob?.cancel()
        pollJob = null
        pingJob = null
        val h = activeHandle
        activeHandle = 0L
        if (h != 0L) {
            runCatching { NativeSaturnCore.nativeRaClearAll(h) }
        }
        SaturnRuntimeBridge.detachSession()
    }

    private suspend fun postNativeRequest(parts: Array<String>): String? = withContext(Dispatchers.IO) {
        if (parts.isEmpty()) return@withContext null
        val rawUrl = if (parts.size >= 2 && parts[0].startsWith("http")) parts[0] else RA_ENDPOINT
        val httpsUrl = rawUrl.replaceFirst("http://", "https://")
        val bodyText = if (parts.size >= 2) parts[1] else parts[0]
        val formBuilder = FormBody.Builder()
        bodyText.split("&").forEach { kv ->
            val idx = kv.indexOf('=')
            if (idx > 0) {
                formBuilder.addEncoded(kv.substring(0, idx), kv.substring(idx + 1))
            }
        }
        val ua = buildStormSaturnRaUserAgent(context, activeCore)
        val req = Request.Builder()
            .url(httpsUrl)
            .header("User-Agent", ua)
            .post(formBuilder.build())
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "RA HTTPS POST HTTP ${resp.code}")
                    null
                } else {
                    resp.body?.string()
                }
            }
        }.onFailure {
            Log.w(TAG, "RA HTTPS POST failed: ${it.message}")
        }.getOrNull()
    }

    private fun isRaSuccessResponse(body: String?): Boolean {
        if (body.isNullOrBlank()) return false
        return runCatching {
            val json = JSONObject(body)
            val success = json.opt("Success")
            when (success) {
                is Boolean -> success
                is Number -> success.toInt() == 1
                is String -> success.equals("true", ignoreCase = true) || success == "1"
                else -> false
            }
        }.getOrDefault(false)
    }

    private fun isRaSuccessOrAlreadyAwarded(body: String?): Boolean {
        if (isRaSuccessResponse(body)) return true
        if (body.isNullOrBlank()) return false
        return runCatching {
            val error = JSONObject(body).optString("Error", "")
            error.startsWith("User already has", ignoreCase = true)
        }.getOrDefault(false)
    }

    private fun extractRaError(body: String?): String {
        if (body.isNullOrBlank()) return "Network error or empty response"
        return runCatching {
            JSONObject(body).optString("Error", "").ifBlank { "Success=false" }
        }.getOrDefault("Invalid JSON response")
    }
}
