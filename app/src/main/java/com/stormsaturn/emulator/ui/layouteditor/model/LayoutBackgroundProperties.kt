package com.stormsaturn.emulator.ui.layouteditor.model

import com.stormsaturn.emulator.domain.model.layout.BackgroundMode
import java.util.UUID

data class LayoutBackgroundProperties(
    val backgroundId: UUID?,
    val backgroundMode: BackgroundMode,
)