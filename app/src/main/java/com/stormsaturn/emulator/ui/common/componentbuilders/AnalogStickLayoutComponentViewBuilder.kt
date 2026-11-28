package com.stormsaturn.emulator.ui.common.componentbuilders

import android.content.Context
import android.view.View
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.views.ModernAnalogStickView

class AnalogStickLayoutComponentViewBuilder : LayoutComponentViewBuilder() {
    override fun build(context: Context): View = ModernAnalogStickView(context)
    override fun getAspectRatio() = 1f
}
