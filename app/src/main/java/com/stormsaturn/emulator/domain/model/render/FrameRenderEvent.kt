package com.stormsaturn.emulator.domain.model.render

data class FrameRenderEvent(
    val isValidFrame: Boolean,
    val textureId: Int,
)
