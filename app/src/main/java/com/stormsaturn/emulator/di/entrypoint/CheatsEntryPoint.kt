package com.stormsaturn.emulator.di.entrypoint

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.stormsaturn.emulator.domain.repositories.CheatsRepository

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CheatsEntryPoint {
    fun cheatsRepository(): CheatsRepository
    fun database(): com.stormsaturn.emulator.database.StormSaturnDatabase

    companion object {
        fun resolve(context: Context): CheatsEntryPoint {
            val applicationContext = context.applicationContext ?: throw IllegalStateException()
            return EntryPointAccessors.fromApplication(
                context = applicationContext,
                entryPoint = CheatsEntryPoint::class.java
            )
        }
    }
}
