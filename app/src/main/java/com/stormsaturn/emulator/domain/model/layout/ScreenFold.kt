package com.stormsaturn.emulator.domain.model.layout

import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.ui.Orientation

data class ScreenFold(
    val orientation: Orientation,
    val type: FoldType,
    val foldBounds: Rect,
) {
    
    enum class FoldType {
        SEAMLESS,
        GAP,
    }
}