package com.stormsaturn.emulator.impl.dtos.layout

import com.google.gson.annotations.SerializedName
import com.stormsaturn.emulator.domain.model.layout.BackgroundMode
import com.stormsaturn.emulator.domain.model.layout.ScreenLayout
import com.stormsaturn.emulator.utils.enumValueOfIgnoreCase
import java.util.UUID

data class ScreenLayoutDto(
    @SerializedName("backgroundId")
    val backgroundId: String?,
    @SerializedName("backgroundMode")
    val backgroundMode: String,
    @SerializedName("components")
    val components: List<PositionedLayoutComponentDto>?,
) {

    fun toModel(): ScreenLayout {
        return ScreenLayout(
            backgroundId = backgroundId?.let { runCatching { UUID.fromString(it) }.getOrNull() },
            backgroundMode = runCatching { enumValueOfIgnoreCase<BackgroundMode>(backgroundMode) }
                .getOrDefault(BackgroundMode.FIT_CENTER),
            components = components?.map { it.toModel() },
        )
    }

    companion object {
        fun fromModel(screenLayout: ScreenLayout): ScreenLayoutDto {
            return ScreenLayoutDto(
                backgroundId = screenLayout.backgroundId?.toString(),
                backgroundMode = screenLayout.backgroundMode.name,
                components = screenLayout.components?.map { PositionedLayoutComponentDto.fromModel(it) },
            )
        }
    }
}
