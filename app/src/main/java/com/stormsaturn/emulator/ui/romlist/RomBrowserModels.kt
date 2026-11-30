package com.stormsaturn.emulator.ui.romlist

import com.stormsaturn.emulator.domain.model.RomFilter
import com.stormsaturn.emulator.domain.model.RomModFilter
import com.stormsaturn.emulator.domain.model.RomModFilterOption
import com.stormsaturn.emulator.domain.model.RomViewMode
import com.stormsaturn.emulator.domain.model.SortingMode
import com.stormsaturn.emulator.domain.model.SortingOrder
import com.stormsaturn.emulator.domain.model.rom.Rom

sealed class RomBrowserEntry {
    data class Folder(
        val docId: String,
        val name: String,
        val relativePath: String,
        val isRoot: Boolean
    ) : RomBrowserEntry()

    data class RomItem(
        val rom: Rom
    ) : RomBrowserEntry()
}

data class RomBrowserUiState(
    val entries: List<RomBrowserEntry>,
    val breadcrumbs: List<String>,
    val canNavigateUp: Boolean,
    val isSearchActive: Boolean,
    val isAtVirtualRoot: Boolean,
    val searchQuery: String = "",
    val viewMode: RomViewMode = RomViewMode.GRID,
    val filter: RomFilter = RomFilter.ALL,
    val modFilter: RomModFilter = RomModFilter.NONE,
    val availableModOptions: List<RomModFilterOption> = emptyList(),
    val totalModRomsCount: Int = 0,
    val sortingMode: SortingMode = SortingMode.ALPHABETICALLY,
    val sortingOrder: SortingOrder = SortingOrder.ASCENDING,
    val continuePlaying: List<Rom> = emptyList(),
    val quickResumeHasSaveState: Boolean = false,
    val quickResumeSaveTimestamp: Long? = null,
    val alphabetIndex: Map<Char, Int> = emptyMap(),
)
