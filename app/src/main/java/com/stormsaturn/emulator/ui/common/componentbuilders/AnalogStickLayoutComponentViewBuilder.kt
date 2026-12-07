package com.stormsaturn.emulator.ui.common.componentbuilders

import android.content.Context
import android.view.View
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.views.ModernAnalogStickView

class AnalogStickLayoutComponentViewBuilder(
    private val isRightStick: Boolean = false,
) : LayoutComponentViewBuilder() {
    override fun build(context: Context): View = ModernAnalogStickView(context).apply {
        this.isRightStick = this@AnalogStickLayoutComponentViewBuilder.isRightStick
    }
    override fun getAspectRatio() = 1f
}
