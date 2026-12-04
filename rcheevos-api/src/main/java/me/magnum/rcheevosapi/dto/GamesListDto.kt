package me.magnum.rcheevosapi.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class GamesListDto(
    @SerialName("Response")
    val response: Map<String, String> = emptyMap(),
)
