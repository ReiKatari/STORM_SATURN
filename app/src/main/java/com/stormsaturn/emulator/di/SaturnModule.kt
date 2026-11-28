package com.stormsaturn.emulator.di

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Vibrator
import com.google.gson.Gson
import com.squareup.picasso.Picasso
import com.stormsaturn.emulator.common.retroachievements.RetroAchievementsEndpointProvider
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.common.vibration.Api26VibratorDelegate
import com.stormsaturn.emulator.common.vibration.OldVibratorDelegate
import com.stormsaturn.emulator.common.vibration.TouchVibrator
import com.stormsaturn.emulator.database.StormSaturnDatabase
import com.stormsaturn.emulator.database.daos.RetroAchievementsDao
import com.stormsaturn.emulator.domain.repositories.*
import com.stormsaturn.emulator.domain.services.ConfigurationDirectoryVerifier
import com.stormsaturn.emulator.domain.services.EmulatorLaunchPreconditionChecker
import com.stormsaturn.emulator.impl.*
import com.stormsaturn.emulator.impl.input.ControllerConfigurationFactory
import com.stormsaturn.emulator.impl.input.DefaultControllerConfigurationFactory
import com.stormsaturn.emulator.impl.layout.DefaultLayoutProvider
import com.stormsaturn.emulator.impl.layout.DeviceLayoutDisplayMapper
import com.stormsaturn.emulator.impl.layout.UILayoutProvider
import com.stormsaturn.emulator.impl.layout.devicemapper.DefaultLayoutDisplayMapper
import com.stormsaturn.emulator.impl.retroachievements.offline.*
import com.stormsaturn.emulator.impl.romprocessors.Api24RomFileProcessorFactory
import com.stormsaturn.emulator.ui.romdetails.RomDetailsUiMapper
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import me.magnum.rcheevosapi.RAApi
import me.magnum.rcheevosapi.RAUserAuthStore
import me.magnum.rcheevosapi.RAUserProfileStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SaturnModule {

    @Provides
    fun provideControllerConfigurationFactory(): ControllerConfigurationFactory {
        return DefaultControllerConfigurationFactory()
    }

    @Provides
    @Singleton
    fun provideSettingsRepository(
        @ApplicationContext context: Context,
        sharedPreferences: SharedPreferences,
        controllerConfigurationFactory: ControllerConfigurationFactory,
        json: Json,
        uriHandler: UriHandler,
        settingsBackupManager: SettingsBackupManager,
        retroArchShaderLibraryManager: RetroArchShaderLibraryManager,
    ): SettingsRepository {
        return SharedPreferencesSettingsRepository(
            context,
            sharedPreferences,
            controllerConfigurationFactory,
            json,
            uriHandler,
            CoroutineScope(Dispatchers.IO),
            settingsBackupManager,
            retroArchShaderLibraryManager,
        )
    }

    @Provides
    @Singleton
    fun provideSettingsBackupManager(
        @ApplicationContext context: Context,
        sharedPreferences: SharedPreferences,
        database: StormSaturnDatabase,
    ): SettingsBackupManager {
        return SettingsBackupManager(context, sharedPreferences, database)
    }

    @Provides
    @Singleton
    fun provideRomsRepository(
        @ApplicationContext context: Context,
        gson: Gson,
        settingsRepository: SettingsRepository,
        romFileProcessorFactory: RomFileProcessorFactory,
        uriHandler: UriHandler,
        settingsBackupManager: SettingsBackupManager,
    ): RomsRepository {
        return FileSystemRomsRepository(context, gson, settingsRepository, romFileProcessorFactory, uriHandler, settingsBackupManager)
    }

    @Provides
    @Singleton
    fun provideCheatsRepository(
        @ApplicationContext context: Context,
        database: StormSaturnDatabase,
        settingsBackupManager: SettingsBackupManager,
    ): CheatsRepository {
        return RoomCheatsRepository(context, database, settingsBackupManager)
    }

    @Provides
    @Singleton
    fun provideSaturnRomCache(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
    ): SaturnRomCache {
        return SaturnRomCache(context, settingsRepository)
    }

    @Provides
    @Singleton
    fun provideLayoutsRepository(
        @ApplicationContext context: Context,
        gson: Gson,
        settingsBackupManager: SettingsBackupManager,
    ): LayoutsRepository {
        return InternalLayoutsRepository(context, gson, settingsBackupManager)
    }

    @Provides
    @Singleton
    fun provideBackgroundsRepository(
        @ApplicationContext context: Context,
        gson: Gson,
        settingsBackupManager: SettingsBackupManager,
    ): BackgroundRepository {
        return InternalBackgroundsRepository(context, gson, settingsBackupManager)
    }

    @Provides
    @Singleton
    fun provideSaveStatesRepository(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
        saveStateScreenshotProvider: SaveStateScreenshotProvider,
        uriHandler: UriHandler,
    ): SaveStatesRepository {
        return FileSystemSaveStatesRepository(context, settingsRepository, saveStateScreenshotProvider, uriHandler)
    }

    @Provides
    @Singleton
    fun provideRetroAchievementsRepository(
        raApi: RAApi,
        retroAchievementsDao: RetroAchievementsDao,
        raUserAuthStore: RAUserAuthStore,
        raUserProfileStore: RAUserProfileStore,
        sharedPreferences: SharedPreferences,
        endpointProvider: RetroAchievementsEndpointProvider,
        @ApplicationContext context: Context,
    ): RetroAchievementsRepository {
        return AndroidRetroAchievementsRepository(
            raApi,
            retroAchievementsDao,
            raUserAuthStore,
            raUserProfileStore,
            sharedPreferences,
            context,
            endpointProvider,
        )
    }

    @Provides
    @Singleton
    fun provideOfflineLedgerSigner(): OfflineLedgerSigner = AndroidKeystoreOfflineLedgerSigner()

    @Provides
    @Singleton
    fun provideOfflineLedgerStorage(storage: AndroidOfflineLedgerStorage): OfflineLedgerStorage = storage

    @Provides
    @Singleton
    fun provideOfflinePrefetchCacheStorage(storage: AndroidOfflinePrefetchCacheStorage): OfflinePrefetchCacheStorage = storage

    @Provides
    @Singleton
    fun provideOfflinePrefetchCacheRepository(storage: OfflinePrefetchCacheStorage): OfflinePrefetchCacheRepository =
        OfflinePrefetchCacheRepository(storage)

    @Provides
    @Singleton
    fun provideOfflineLedgerRepository(
        storage: OfflineLedgerStorage,
        signer: OfflineLedgerSigner,
        endpointProvider: RetroAchievementsEndpointProvider,
    ): OfflineLedgerRepository {
        return OfflineLedgerRepository(
            storage = storage,
            signer = signer,
            writesEnabled = { endpointProvider.currentSnapshot().builtInLedgerEnabled },
        )
    }

    @Provides
    @Singleton
    fun provideSmartSyncEngine(
        raApi: RAApi,
        ledgerRepository: OfflineLedgerRepository,
        prefetchCacheRepository: OfflinePrefetchCacheRepository,
        endpointProvider: RetroAchievementsEndpointProvider,
    ): SmartSyncEngine {
        return SmartSyncEngine(
            raClient = RAApiSmartSyncRaClient(raApi),
            ledgerRepository = ledgerRepository,
            prefetchCacheRepository = prefetchCacheRepository,
            syncEnabled = { endpointProvider.currentSnapshot().builtInSyncEnabled },
        )
    }

    @Provides
    @Singleton
    fun provideConfigurationDirectoryVerifier(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
    ): ConfigurationDirectoryVerifier {
        return FileSystemConfigurationDirectoryVerifier(context, settingsRepository)
    }

    @Provides
    @Singleton
    fun provideFileRomProcessorFactory(
        @ApplicationContext context: Context,
        uriHandler: UriHandler,
        saturnRomCache: SaturnRomCache,
    ): RomFileProcessorFactory {
        return Api24RomFileProcessorFactory(context, uriHandler, saturnRomCache)
    }

    @Provides
    @Singleton
    fun provideRomIconProvider(
        @ApplicationContext context: Context,
        romFileProcessorFactory: RomFileProcessorFactory,
    ): RomIconProvider {
        return RomIconProvider(context, romFileProcessorFactory)
    }

    @Provides
    @Singleton
    fun provideSaveStateScreenshotProvider(
        @ApplicationContext context: Context,
        picasso: Picasso,
    ): SaveStateScreenshotProvider {
        return SaveStateScreenshotProvider(context, picasso)
    }

    @Provides
    @Singleton
    fun provideBackgroundThumbnailProvider(@ApplicationContext context: Context): BackgroundThumbnailProvider {
        return BackgroundThumbnailProvider(context)
    }

    @Provides
    @Singleton
    fun provideTouchVibrator(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
    ): TouchVibrator {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
            vibratorManager?.defaultVibrator ?: (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val delegate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Api26VibratorDelegate(vibrator)
        } else {
            OldVibratorDelegate(vibrator)
        }
        return TouchVibrator(delegate, settingsRepository)
    }

    @Provides
    @Singleton
    fun provideScreenUnitsConverter(@ApplicationContext context: Context): ScreenUnitsConverter =
        ScreenUnitsConverter(context)

    @Provides
    @Singleton
    fun provideDeviceLayoutDisplayMapper(@ApplicationContext context: Context): DeviceLayoutDisplayMapper =
        DefaultLayoutDisplayMapper(context)

    @Provides
    @Singleton
    fun provideDefaultLayoutBuilder(
        @ApplicationContext context: Context,
        screenUnitsConverter: ScreenUnitsConverter,
    ): DefaultLayoutProvider = DefaultLayoutProvider(context, screenUnitsConverter)

    @Provides
    fun provideUILayoutProvider(defaultLayoutProvider: DefaultLayoutProvider): UILayoutProvider =
        UILayoutProvider(defaultLayoutProvider)

    @Provides
    @Singleton
    fun provideRomDetailsUiMapper(
        @ApplicationContext context: Context,
        layoutsRepository: LayoutsRepository,
    ): RomDetailsUiMapper = RomDetailsUiMapper(context, layoutsRepository)

    @Provides
    fun provideRomLaunchPreconditionChecker(
        @ApplicationContext context: Context,
        romFileProcessorFactory: RomFileProcessorFactory,
        settingsRepository: SettingsRepository,
    ): EmulatorLaunchPreconditionChecker {
        return EmulatorLaunchPreconditionChecker(
            context = context,
            romFileProcessorFactory = romFileProcessorFactory,
            settingsRepository = settingsRepository,
        )
    }
}
