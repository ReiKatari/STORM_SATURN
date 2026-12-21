package com.stormsaturn.emulator

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.system.Os
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.stormsaturn.emulator.common.network.buildStormSaturnRaUserAgent
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.AppLogFileRecorder
import com.stormsaturn.emulator.impl.FreedrenoSettings
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.impl.StormDeviceSystemInfoReporter
import com.stormsaturn.emulator.impl.retroachievements.offline.HardcoreOfflineLossTracker
import com.stormsaturn.emulator.ui.common.views.ButtonThemeManager
import com.stormsaturn.emulator.ui.romlist.RomDisplayNameManager
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltAndroidApp
class StormSaturnApplication : Application(), Configuration.Provider {

    companion object {
        var appContext: Context? = null
            private set
        const val NOTIFICATION_CHANNEL_ID_BACKGROUND_TASKS = "channel_cheat_importing"
        const val NOTIFICATION_CHANNEL_ID_APP_UPDATES = "channel_app_updates"
        private const val NOTIFICATION_ID_HARDCORE_OFFLINE_LOSS = 2002
        private val isInitializingStorage = AtomicBoolean(false)
        @Volatile
        private var lastInitTime = 0L
        private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        fun resolveSaturnRootDir(context: Context): File {
            val extRoot = runCatching {
                File(Environment.getExternalStorageDirectory(), "STORM SATURN")
            }.getOrNull()
            if (extRoot != null && isDirectoryWritable(extRoot)) {
                return extRoot
            }
            return context.getExternalFilesDir(null)?.let { File(it, "STORM_SATURN") }?.apply { mkdirs() }
                ?: File(context.filesDir, "STORM_SATURN").apply { mkdirs() }
        }

        private fun isDirectoryWritable(dir: File): Boolean {
            return runCatching {
                if (!dir.exists() && !dir.mkdirs()) return@runCatching false
                if (!dir.isDirectory || !dir.canWrite()) return@runCatching false
                val probe = File.createTempFile(".storm_write_probe_", null, dir)
                probe.delete()
                true
            }.getOrDefault(false)
        }

        fun ensureSaturnDirectories(context: Context, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && (now - lastInitTime < 30_000L)) return
            if (!isInitializingStorage.compareAndSet(false, true)) return

            ioScope.launch {
                try {
                    val rootBase = resolveSaturnRootDir(context)
                    listOf(
                        "bios",
                        "saves",
                        "quicksaves",
                        "cheats",
                        "covers",
                        "covers/boxart",
                        "logs",
                        "settings",
                        "icons",
                        "screenshots",
                        "screenshots/savestates",
                        "cache",
                        "cache/translation_cache",
                        "shaders/retroarch-shaders",
                    ).forEach { File(rootBase, it).mkdirs() }

                    val biosDir = File(rootBase, "bios")
                    val internalBiosDir = File(context.filesDir, "bios")
                    runCatching {
                        com.stormsaturn.emulator.bios.SaturnBiosDirectoryResolver.extractBundledBiosIfNeeded(context, biosDir)
                        com.stormsaturn.emulator.bios.SaturnBiosDirectoryResolver.extractBundledBiosIfNeeded(context, internalBiosDir)
                    }
                    if (NativeCoreLoader.load()) {
                        runCatching { NativeSaturnCore.nativeSyncBiosAliases(biosDir.absolutePath) }
                    }
                    runCatching {
                        RetroArchShaderLibraryManager(
                            context.applicationContext,
                            androidx.preference.PreferenceManager.getDefaultSharedPreferences(context.applicationContext),
                        ).ensureBundledShadersExtracted()
                    }
                    lastInitTime = System.currentTimeMillis()
                } catch (t: Throwable) {
                    Log.w("StormSaturnApplication", "Failed initializing Saturn storage directories", t)
                } finally {
                    isInitializingStorage.set(false)
                }
            }
        }
    }

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var uriHandler: UriHandler
    @Inject lateinit var hardcoreOfflineLossTracker: HardcoreOfflineLossTracker
    @Inject lateinit var settingsBackupManager: SettingsBackupManager
    @Inject lateinit var appLogFileRecorder: AppLogFileRecorder

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        runCatching { FreedrenoSettings.applyAtStartup(base) }
        if (NativeCoreLoader.load()) {
            runCatching { NativeSaturnCore.nativeSetShaderCacheDir(base.cacheDir.absolutePath) }
        }
    }

    override fun onCreate() {
        appContext = this
        super.onCreate()
        runCatching { StormUserStorage.ensureAndMigrateAsync(this) }
        runCatching { com.stormsaturn.emulator.common.AppLocaleSync.syncFromPreferences(this) }
        runCatching { System.setProperty("http.agent", buildStormSaturnRaUserAgent(this)) }
        installCrashHandler()
        runCatching { ButtonThemeManager.init(this) }
        runCatching { AppThemeManager.init(this) }
        registerOrientationLockCallbacks()
        runCatching { createNotificationChannels() }
        runCatching { applyTheme() }
        ioScope.launch {
            runCatching { giveLibrashaderACacheDirectory() }
            runCatching { RomDisplayNameManager.init(this@StormSaturnApplication) }
            runCatching { appLogFileRecorder.start() }
            runCatching { settingsBackupManager.initializeMirror() }
            runCatching { StormDeviceSystemInfoReporter.saveUnifiedReport(this@StormSaturnApplication) }
        }
        runCatching { ensureSaturnDirectories(this) }
        runCatching { recoverUnexpectedHardcoreOfflineLossIfNeeded() }
    }

    private fun registerOrientationLockCallbacks() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {
                if (activity is com.stormsaturn.emulator.ui.quickresume.QuickResumeActivity) return
                runCatching { AppThemeManager.applyOrientationLock(activity) }
            }

            override fun onActivityStarted(activity: android.app.Activity) = Unit
            override fun onActivityResumed(activity: android.app.Activity) {
                if (activity is com.stormsaturn.emulator.ui.quickresume.QuickResumeActivity) return
                runCatching { AppThemeManager.applyOrientationLock(activity) }
            }

            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivityStopped(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: android.app.Activity) = Unit
        })
    }

    private fun installCrashHandler() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val report = buildString {
                    appendLine("=============== STORM SATURN CRASH REPORT ===============")
                    appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())}")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                    appendLine("Thread: ${thread.name} (id=${thread.id})")
                    appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
                    appendLine("Stacktrace:")
                    appendLine(Log.getStackTraceString(throwable))
                    appendLine("==========================================================")
                }
                val logsDir = File(resolveSaturnRootDir(this), "logs").apply { mkdirs() }
                File(logsDir, "STORM_INFO.txt").appendText("\n\n$report")
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun giveLibrashaderACacheDirectory() {
        runCatching {
            val root = resolveSaturnRootDir(this)
            val cache = File(root, "cache").apply { mkdirs() }
            Os.setenv("HOME", root.absolutePath, false)
            Os.setenv("XDG_CACHE_HOME", cache.absolutePath, false)
        }.onFailure {
            Log.w("StormSaturnApplication", "Could not point librashader at cache dir", it)
        }
    }

    private fun createNotificationChannels() {
        val defaultChannel = NotificationChannelCompat.Builder(
            NOTIFICATION_CHANNEL_ID_BACKGROUND_TASKS,
            NotificationManagerCompat.IMPORTANCE_LOW,
        )
            .setName(getString(R.string.notification_channel_background_tasks))
            .build()
        val updatesChannel = NotificationChannelCompat.Builder(
            NOTIFICATION_CHANNEL_ID_APP_UPDATES,
            NotificationManagerCompat.IMPORTANCE_DEFAULT,
        )
            .setName(getString(R.string.notification_channel_app_updates))
            .build()
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(defaultChannel)
        manager.createNotificationChannel(updatesChannel)
    }

    private fun applyTheme() {
        applicationScope.launch {
            settingsRepository.observeTheme().collect {
                AppCompatDelegate.setDefaultNightMode(it.nightMode)
            }
        }
    }

    private fun recoverUnexpectedHardcoreOfflineLossIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val pendingLoss = hardcoreOfflineLossTracker.consumePendingUnlocks() ?: return
        if (pendingLoss.totalCount <= 0) return

        val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID_BACKGROUND_TASKS)
            .setSmallIcon(R.drawable.ic_melon_small)
            .setContentTitle(getString(R.string.offline_ra_hardcore_loss_notification_title))
            .setContentText(
                getString(
                    R.string.ra_pending_process_loss_notification_message,
                    pendingLoss.totalCount,
                    pendingLoss.achievementCount,
                    pendingLoss.leaderboardCount,
                    pendingLoss.gameTitle,
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID_HARDCORE_OFFLINE_LOSS, notification)
        } catch (_: SecurityException) {
            hardcoreOfflineLossTracker.markPendingSubmissions(
                userId = pendingLoss.userId,
                contentId = pendingLoss.contentId,
                gameTitle = pendingLoss.gameTitle,
                achievementCount = pendingLoss.achievementCount,
                leaderboardCount = pendingLoss.leaderboardCount,
            )
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_UI_HIDDEN) {
            runCatching {
                @Suppress("DEPRECATION")
                coil.Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        appLogFileRecorder.stop()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
