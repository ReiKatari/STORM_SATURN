package com.stormsaturn.emulator

import android.util.Log
import com.stormsaturn.emulator.core.NativeSaturnCore

object NativeCoreLoader {
    private const val TAG = "NativeCoreLoader"

    @Volatile
    private var loaded = false

    fun load(): Boolean {
        if (loaded) return true
        synchronized(this) {
            if (loaded) return true
            return try {
                loaded = NativeSaturnCore.ensureLoaded()
                if (!loaded) {
                    System.loadLibrary("stormsaturn")
                    loaded = true
                }
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load libstormsaturn.so", t)
                false
            }
        }
    }

    fun netplayStartLocal(handle: Long, gameTitle: String): Int {
        if (!load() || handle == 0L) return -1
        return runCatching { NativeSaturnCore.nativeNetplayStartLocal(handle, gameTitle) }.getOrDefault(-1)
    }

    fun netplayStartLanHost(handle: Long, gameTitle: String, roomName: String, tcpPort: Int = 54325): Int {
        if (!load() || handle == 0L) return -1
        return runCatching { NativeSaturnCore.nativeNetplayStartLanHost(handle, gameTitle, roomName, tcpPort) }.getOrDefault(-1)
    }

    fun netplayStartLanClient(handle: Long, hostIp: String, tcpPort: Int = 54325): Int {
        if (!load() || handle == 0L) return -1
        return runCatching { NativeSaturnCore.nativeNetplayStartLanClient(handle, hostIp, tcpPort) }.getOrDefault(-1)
    }

    fun netplayStartInternet(handle: Long, mode: Int, roomCode: String, playerSlot: Int, gameTitle: String): Int {
        if (!load() || handle == 0L) return -1
        return runCatching {
            NativeSaturnCore.nativeNetplayStartInternet(handle, mode, roomCode, playerSlot, gameTitle)
        }.getOrDefault(-1)
    }

    fun netplayDiscoverLan(timeoutMs: Int = 600): Array<String> {
        if (!load()) return emptyArray()
        return runCatching { NativeSaturnCore.nativeNetplayDiscoverLan(timeoutMs) }.getOrDefault(emptyArray())
    }

    fun netplayPushRelayPacket(
        handle: Long,
        frame: Int,
        channel: Int,
        playerSlot: Int,
        flags: Int,
        payload: ByteArray?,
    ): Int {
        if (!load() || handle == 0L) return -1
        return runCatching {
            NativeSaturnCore.nativeNetplayPushRelayPacket(handle, frame, channel, playerSlot, flags, payload)
        }.getOrDefault(-1)
    }

    fun netplaySendInput(handle: Long, frame: Int, playerSlot: Int, padMask: Int): Int {
        if (!load() || handle == 0L) return -1
        return runCatching { NativeSaturnCore.nativeNetplaySendInput(handle, frame, playerSlot, padMask) }.getOrDefault(-1)
    }

    fun netplayPollInput(handle: Long): IntArray? {
        if (!load() || handle == 0L) return null
        return runCatching { NativeSaturnCore.nativeNetplayPollInput(handle) }.getOrNull()
    }

    fun netplaySetRelayInfo(handle: Long, playerCount: Int, pingMs: Int): Int {
        if (!load() || handle == 0L) return -1
        return runCatching { NativeSaturnCore.nativeNetplaySetRelayInfo(handle, playerCount, pingMs) }.getOrDefault(-1)
    }

    fun netplayGetStatus(handle: Long): String {
        if (!load() || handle == 0L) return ""
        return runCatching { NativeSaturnCore.nativeNetplayGetStatus(handle) }.getOrDefault("")
    }

    fun netplayStop(handle: Long) {
        if (!load() || handle == 0L) return
        runCatching { NativeSaturnCore.nativeNetplayStop(handle) }
    }
}
