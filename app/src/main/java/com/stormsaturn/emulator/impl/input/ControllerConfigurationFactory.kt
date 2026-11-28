package com.stormsaturn.emulator.impl.input

import com.stormsaturn.emulator.domain.model.ControllerConfiguration

interface ControllerConfigurationFactory {
    fun buildDefaultControllerConfiguration(): ControllerConfiguration
}