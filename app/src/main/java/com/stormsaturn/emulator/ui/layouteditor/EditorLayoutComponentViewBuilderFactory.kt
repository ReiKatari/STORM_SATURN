package com.stormsaturn.emulator.ui.layouteditor

import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilder
import com.stormsaturn.emulator.ui.common.LayoutComponentViewBuilderFactory
import com.stormsaturn.emulator.ui.common.componentbuilders.*

class EditorLayoutComponentViewBuilderFactory : LayoutComponentViewBuilderFactory {
    private val layoutComponentViewBuilderCache = mutableMapOf<LayoutComponent, LayoutComponentViewBuilder>()

    override fun getLayoutComponentViewBuilder(layoutComponent: LayoutComponent): LayoutComponentViewBuilder {
        return layoutComponentViewBuilderCache.getOrElse(layoutComponent) {
            val builder = when (layoutComponent) {
                LayoutComponent.SATURN_SCREEN -> EditorScreenLayoutComponentViewBuilder()
                LayoutComponent.DPAD -> DpadLayoutComponentViewBuilder()
                LayoutComponent.BUTTONS -> ButtonsLayoutComponentViewBuilder()
                LayoutComponent.ANALOG_STICK -> AnalogStickLayoutComponentViewBuilder()
                LayoutComponent.RIGHT_STICK -> AnalogStickLayoutComponentViewBuilder(isRightStick = true)
                LayoutComponent.SLIDER_3D_DEPTH -> Depth3dSliderLayoutComponentViewBuilder()
                else -> SingleButtonLayoutComponentViewBuilder(layoutComponent)
            }
            EditorBackgroundLayoutComponentViewBuilder(builder).also {
                layoutComponentViewBuilderCache[layoutComponent] = it
            }
        }
    }
}
