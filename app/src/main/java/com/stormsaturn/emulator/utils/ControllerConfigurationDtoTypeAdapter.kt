package com.stormsaturn.emulator.utils

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import com.google.gson.reflect.TypeToken
import com.stormsaturn.emulator.impl.dtos.input.ControllerConfigurationDto
import com.stormsaturn.emulator.impl.dtos.input.InputConfigDto
import java.lang.reflect.Type

class ControllerConfigurationDtoTypeAdapter :
    JsonSerializer<ControllerConfigurationDto>,
    JsonDeserializer<ControllerConfigurationDto> {

    private val inputConfigListType = object : TypeToken<List<InputConfigDto>>() {}.type

    override fun serialize(
        src: ControllerConfigurationDto,
        typeOfSrc: Type,
        context: JsonSerializationContext,
    ): JsonElement {
        return JsonObject().apply {
            add(INPUT_MAPPER_FIELD, context.serialize(src.inputMapper, inputConfigListType))
        }
    }

    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext,
    ): ControllerConfigurationDto {
        val obj = json.asJsonObjectOrNull()
            ?: throw JsonParseException("Controller configuration must be an object")
        val inputMapper = context.deserialize<List<InputConfigDto>>(
            obj.required(INPUT_MAPPER_FIELD),
            inputConfigListType,
        )
        return ControllerConfigurationDto(inputMapper = inputMapper)
    }

    private fun JsonElement.asJsonObjectOrNull(): JsonObject? =
        if (isJsonObject) asJsonObject else null

    private fun JsonObject.required(name: String): JsonElement =
        get(name) ?: throw JsonParseException("Missing controller configuration field '$name'")

    private companion object {
        const val INPUT_MAPPER_FIELD = "inputMapper"
    }
}
