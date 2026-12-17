package com.stormsaturn.emulator.impl.emulator

import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.retroachievements.RASimpleRuntimeAchievementBucketEntry
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Thread-safe bridge exposing the active native Saturn instance handle to repository/UI layers
 * for real-time RetroAchievements measured progress, bucket queries, and Hardcore enforcement.
 */
object SaturnRuntimeBridge {
    @Volatile
    var activeHandle: Long = 0L

    @Volatile
    var activeGameId: Long = 0L

    private val activeAchievementIds = CopyOnWriteArrayList<Long>()

    @Volatile
    var onSessionDetachStop: (() -> Unit)? = null

    fun attachSession(handle: Long, gameId: Long, achievementIds: List<Long>) {
        activeHandle = handle
        activeGameId = gameId
        activeAchievementIds.clear()
        activeAchievementIds.addAll(achievementIds)
    }

    fun detachSession() {
        runCatching { onSessionDetachStop?.invoke() }
        onSessionDetachStop = null
        activeHandle = 0L
        activeGameId = 0L
        activeAchievementIds.clear()
    }

    fun getMeasuredProgress(achievementId: Long): Pair<Int, Int> {
        val h = activeHandle
        if (h == 0L) return 0 to 0
        val res = runCatching { NativeSaturnCore.nativeRaGetAchievementMeasured(h, achievementId.toInt()) }
            .getOrNull() ?: return 0 to 0
        return if (res.size >= 2) res[0] to res[1] else 0 to 0
    }

    fun getAchievementState(achievementId: Long): Int {
        val h = activeHandle
        if (h == 0L) return 0
        return runCatching { NativeSaturnCore.nativeRaGetAchievementState(h, achievementId.toInt()) }
            .getOrDefault(0)
    }

    fun getRuntimeBuckets(): List<RASimpleRuntimeAchievementBucketEntry> {
        val h = activeHandle
        if (h == 0L) return emptyList()
        return activeAchievementIds.mapNotNull { id ->
            val state = getAchievementState(id)
            // rcheevos states: 0=INACTIVE, 1=ACTIVE, 2=UNLOCKED, 3=DISABLED, 4=PRIMED
            val bucket = when (state) {
                2 -> 2 // UNLOCKED
                4 -> 6 // ACTIVE_CHALLENGE (PRIMED)
                3 -> 3 // UNSUPPORTED/DISABLED
                1 -> {
                    val (v, t) = getMeasuredProgress(id)
                    if (t > 0 && v.toFloat() / t.toFloat() >= 0.8f) 7 else 1
                }
                else -> 1
            }
            RASimpleRuntimeAchievementBucketEntry(achievementId = id, subsetId = 0L, bucketType = bucket)
        }
    }

    fun isHardcoreActive(): Boolean {
        val h = activeHandle
        if (h == 0L) return false
        return runCatching { NativeSaturnCore.nativeGetHardcoreMode(h) }.getOrDefault(false)
    }
}
