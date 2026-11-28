package com.stormsaturn.emulator.ui.common

import com.stormsaturn.emulator.domain.model.layout.LayoutComponent

interface LayoutComponentViewBuilderFactory {
    fun getLayoutComponentViewBuilder(layoutComponent: LayoutComponent): LayoutComponentViewBuilder
}