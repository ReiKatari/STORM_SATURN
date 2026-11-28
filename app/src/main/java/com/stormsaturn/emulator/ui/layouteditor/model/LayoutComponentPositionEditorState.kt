package com.stormsaturn.emulator.ui.layouteditor.model

import com.stormsaturn.emulator.domain.model.layout.LayoutComponent

data class LayoutComponentPositionEditorState(
    val component: LayoutComponent,
    val x: Int,
    val y: Int,
    val maxX: Int,
    val maxY: Int,
)
