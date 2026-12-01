package com.stormsaturn.emulator.di

import android.content.Context
import android.os.Environment
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.stormsaturn.emulator.impl.BackgroundThumbnailProvider
import com.stormsaturn.emulator.impl.RomIconProvider
import com.stormsaturn.emulator.impl.image.CoilBackgroundThumbnailFetcher
import com.stormsaturn.emulator.impl.image.CoilRomIconFetcher
import com.stormsaturn.emulator.impl.image.CoilURLMapper
import com.stormsaturn.emulator.sgw.SgwSmartDns
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CoilModule {

    @Provides
    fun provideBackgroundThumbnailFetcher(backgroundThumbnailProvider: BackgroundThumbnailProvider): CoilBackgroundThumbnailFetcher.Factory {
        return CoilBackgroundThumbnailFetcher.Factory(backgroundThumbnailProvider)
    }

    @Provides
    fun provideRomIconFetcher(romIconProvider: RomIconProvider): CoilRomIconFetcher.Factory {
        return CoilRomIconFetcher.Factory(romIconProvider)
    }

    @Provides
    @Singleton
    fun provideCoilImageLoader(
        @ApplicationContext context: Context,
        coilBackgroundThumbnailFetcherFactory: CoilBackgroundThumbnailFetcher.Factory,
        coilRomIconFetcherFactory: CoilRomIconFetcher.Factory,
    ): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(CoilURLMapper())
                add(coilBackgroundThumbnailFetcherFactory, com.stormsaturn.emulator.domain.model.Background::class.java)
                add(coilRomIconFetcherFactory, com.stormsaturn.emulator.domain.model.rom.Rom::class.java)
            }
            .memoryCache {
                MemoryCache.Builder(context)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                val externalCoversCache = File(Environment.getExternalStorageDirectory(), "STORM SATURN/cache/covers_cache")
                val targetDir = if (isDirectoryWritable(externalCoversCache)) {
                    externalCoversCache
                } else {
                    File(context.cacheDir, "covers_cache").apply { mkdirs() }
                }
                DiskCache.Builder()
                    .directory(targetDir)
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .okHttpClient {
                SgwSmartDns.createFastHttpClient(
                    connectTimeoutSec = 8L,
                    readTimeoutSec = 15L,
                    writeTimeoutSec = 15L,
                    callTimeoutSec = 30L,
                    maxRequestsPerHost = 16,
                )
            }
            // Box art never changes: reuse the disk copy without revalidating it over the network.
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .build()
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            if (!dir.isDirectory) return@runCatching false
            val probe = File(dir, ".storm_write_probe")
            probe.writeText("ok")
            probe.delete()
            true
        }.getOrDefault(false)
    }
}
