package com.stormsaturn.emulator.di

import android.content.Context
import android.content.SharedPreferences
import com.stormsaturn.emulator.common.network.StormSaturnOkHttpInterceptor
import com.stormsaturn.emulator.common.retroachievements.AndroidRASignatureProvider
import com.stormsaturn.emulator.common.retroachievements.AndroidRAUserAuthStore
import com.stormsaturn.emulator.common.retroachievements.AndroidRAUserProfileStore
import com.stormsaturn.emulator.common.retroachievements.RetroAchievementsEndpointProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import me.magnum.rcheevosapi.RAApi
import me.magnum.rcheevosapi.RASignatureProvider
import me.magnum.rcheevosapi.RAUserAuthStore
import me.magnum.rcheevosapi.RAUserProfileStore
import okhttp3.OkHttpClient
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RAModule {

    @Provides
    fun provideStormSaturnOkHttpInterceptor(@ApplicationContext context: Context): StormSaturnOkHttpInterceptor {
        return StormSaturnOkHttpInterceptor(context)
    }

    @Provides
    @Singleton
    @Named("ra-api-client")
    fun provideRAApiOkHttpClient(
        baseOkHttpClient: OkHttpClient,
        interceptor: StormSaturnOkHttpInterceptor,
    ): OkHttpClient {
        return baseOkHttpClient.newBuilder()
            .addInterceptor(interceptor)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetroAchievementsEndpointProvider(
        sharedPreferences: SharedPreferences,
    ): RetroAchievementsEndpointProvider {
        return RetroAchievementsEndpointProvider(sharedPreferences)
    }

    @Provides
    @Singleton
    fun provideRAUserAuthStore(sharedPreferences: SharedPreferences): RAUserAuthStore {
        return AndroidRAUserAuthStore(sharedPreferences)
    }

    @Provides
    @Singleton
    fun provideRAUserProfileStore(sharedPreferences: SharedPreferences): RAUserProfileStore {
        return AndroidRAUserProfileStore(sharedPreferences)
    }

    @Provides
    @Singleton
    fun provideRAAchievementSignatureProvider(): RASignatureProvider {
        return AndroidRASignatureProvider()
    }

    @Provides
    @Singleton
    fun provideRAApi(
        @Named("ra-api-client") client: OkHttpClient,
        json: Json,
        userAuthStore: RAUserAuthStore,
        userProfileStore: RAUserProfileStore,
        achievementSignatureProvider: RASignatureProvider,
        endpointProvider: RetroAchievementsEndpointProvider,
    ): RAApi {
        return RAApi(
            okHttpClient = client,
            json = json,
            userAuthStore = userAuthStore,
            userProfileStore = userProfileStore,
            signatureProvider = achievementSignatureProvider,
            hostUrlProvider = endpointProvider,
        )
    }
}
