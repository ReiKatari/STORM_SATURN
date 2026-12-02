package com.stormsaturn.emulator.domain.model

data class RendererConfiguration(
    val renderer: VideoRenderer,
    val videoFiltering: VideoFiltering,
    val threadedRendering: Boolean,
    val vulkanPipelineProfile: VulkanPipelineProfile,
    val internalResolutionScaling: Int,
    val retroArchShader: RetroArchShaderConfiguration,
) {
    val resolutionScaling: Int
        get() = when (renderer) {
            VideoRenderer.SOFTWARE -> 1
            else -> internalResolutionScaling.coerceIn(1, 16)
        }
}
