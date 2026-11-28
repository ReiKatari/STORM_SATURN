package com.stormsaturn.emulator.ui.common.componentbuilders

import android.content.Context
import android.view.View
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.views.ModernSingleButtonView

class SingleButtonLayoutComponentViewBuilder(private val layoutComponent: LayoutComponent) : LayoutComponentViewBuilder() {
    override fun build(context: Context): View {
        return ModernSingleButtonView(context, layoutComponent)
    }

    override fun getAspectRatio(): Float {
        return when (layoutComponent) {
            LayoutComponent.BUTTON_START -> 1.8f
            LayoutComponent.BUTTON_L, LayoutComponent.BUTTON_R -> 1.25f
            LayoutComponent.SLIDER_3D_DEPTH -> 0.42f
            else -> 1.0f
        }
    }
}
