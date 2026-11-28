package com.stormsaturn.emulator.di

import android.content.Context
import android.os.Build
import com.stormsaturn.emulator.common.PermissionHandler
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.common.runtime.ScreenshotFrameBufferProvider
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.domain.services.ConfigurationDirectoryVerifier
import com.stormsaturn.emulator.domain.services.EmulatorManager
import com.stormsaturn.emulator.impl.ShaderCompileTimeStore
import com.stormsaturn.emulator.impl.emulator.AndroidEmulatorManager
import com.stormsaturn.emulator.impl.emulator.EmulatorSession
import com.stormsaturn.emulator.impl.emulator.LifecycleOwnerProvider
import com.stormsaturn.emulator.impl.emulator.SramProvider
import com.stormsaturn.emulator.impl.image.BitmapFactoryBitmapLoader
import com.stormsaturn.emulator.impl.image.BitmapLoader
import com.stormsaturn.emulator.impl.image.ImageDecoderBitmapLoader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ActivityRetainedScoped

@Module
@InstallIn(ActivityRetainedComponent::class)
object EmulatorRuntimeModule {

    @Provides
    @ActivityRetainedScoped
    fun provideFrameBufferProvider(): ScreenshotFrameBufferProvider = ScreenshotFrameBufferProvider()

    @Provides
    @ActivityRetainedScoped
    fun provideSramProvider(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
        uriHandler: UriHandler,
    ): SramProvider = SramProvider(context, settingsRepository, uriHandler)

    @Provides
    @ActivityRetainedScoped
    fun provideEmulatorLifecycleOwnerProvider(): LifecycleOwnerProvider = LifecycleOwnerProvider()

    @Provides
    @ActivityRetainedScoped
    fun provideBitmapLoader(@ApplicationContext context: Context): BitmapLoader {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoderBitmapLoader(context)
        } else {
            BitmapFactoryBitmapLoader(context)
        }
    }

    @Provides
    @ActivityRetainedScoped
    fun provideEmulatorManager(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
        sramProvider: SramProvider,
        screenshotFrameBufferProvider: ScreenshotFrameBufferProvider,
        romFileProcessorFactory: RomFileProcessorFactory,
        permissionHandler: PermissionHandler,
        emulatorSession: EmulatorSession,
        shaderCompileTimeStore: ShaderCompileTimeStore,
        configurationDirectoryVerifier: ConfigurationDirectoryVerifier,
    ): EmulatorManager {
        return AndroidEmulatorManager(
            context = context,
            settingsRepository = settingsRepository,
            sramProvider = sramProvider,
            screenshotFrameBufferProvider = screenshotFrameBufferProvider,
            romFileProcessorFactory = romFileProcessorFactory,
            permissionHandler = permissionHandler,
            emulatorSession = emulatorSession,
            shaderCompileTimeStore = shaderCompileTimeStore,
            configurationDirectoryVerifier = configurationDirectoryVerifier,
        )
    }

    @Provides
    @ActivityRetainedScoped
    fun provideEmulatorSession(): EmulatorSession = EmulatorSession()
}
