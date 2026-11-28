package com.stormsaturn.emulator.ui.settings.viewmodel

import androidx.lifecycle.ViewModel
import com.stormsaturn.emulator.impl.SaturnRomCache
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class RomPreferencesViewModel @Inject constructor(
    private val romCache: SaturnRomCache,
) : ViewModel() {

    val romCacheSize get() = romCache.getCacheSizeFlow()

    suspend fun clearRomCache(): Boolean = withContext(Dispatchers.IO) {
        romCache.clearCache()
    }
}
