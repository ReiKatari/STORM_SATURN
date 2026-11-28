package com.stormsaturn.emulator.impl.dtos.input

import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ControllerConfigurationDto(
    @SerialName("inputMapper") val inputMapper: List<InputConfigDto> = emptyList(),
) {

    fun toControllerConfiguration(): ControllerConfiguration {
        return ControllerConfiguration(
            configList = inputMapper.map { it.toInputConfig() },
        )
    }

    fun toModel(): ControllerConfiguration = toControllerConfiguration()

    companion object {
        fun fromControllerConfiguration(controllerConfiguration: ControllerConfiguration): ControllerConfigurationDto {
            return ControllerConfigurationDto(
                inputMapper = controllerConfiguration.inputMapper.map { InputConfigDto.fromInputConfig(it) },
            )
        }

        fun fromModel(controllerConfiguration: ControllerConfiguration): ControllerConfigurationDto =
            fromControllerConfiguration(controllerConfiguration)
    }
}
