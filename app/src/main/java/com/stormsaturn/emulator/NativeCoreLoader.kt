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
}
