package com.stormsaturn.emulator.github

import com.stormsaturn.emulator.github.dtos.ReleaseDto
import retrofit2.http.GET

interface GitHubApi {
    @GET("/repos/ReiKatari/STORM_SATURN/releases?per_page=100")
    suspend fun getReleases(): List<ReleaseDto>
}
