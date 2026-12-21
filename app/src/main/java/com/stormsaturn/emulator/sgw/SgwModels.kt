package com.stormsaturn.emulator.sgw

import kotlinx.serialization.Serializable

enum class SgwPlatform(
    val platformId: Int,
    val displayName: String,
    val slug: String,
    val badgeLabel: String,
    val linkedGroup: String = "saturn_family",
    val queryApi: Boolean = true,
) {
    SATURN(246, "Sega Saturn", "saturn", "Sega Saturn", "saturn_family", true),
    V_SATURN(0, "JVC Victor V-Saturn", "saturn", "JVC Victor V-Saturn", "saturn_family", false),
    HI_SATURN(0, "Hitachi Hi-Saturn", "saturn", "Hitachi Hi-Saturn", "saturn_family", false),
    STV(259, "Sega ST-V", "stv", "Sega ST-V", "stv_arcade", true);

    val label: String
        get() = displayName

    fun matchesFilter(filterPlatform: SgwPlatform): Boolean =
        this == filterPlatform || linkedGroup == filterPlatform.linkedGroup

    companion object {
        fun fromPlatformIdOrName(platformId: Int, platformName: String?): SgwPlatform? {
            when (platformId) {
                246 -> return SATURN
                259 -> return STV
            }
            val norm = platformName?.trim().orEmpty()
            return when {
                norm.contains("ST-V", ignoreCase = true) ||
                    norm.contains("STV", ignoreCase = true) ||
                    norm.contains("Titan Video", ignoreCase = true) -> STV
                norm.contains("V-Saturn", ignoreCase = true) ||
                    norm.contains("VSaturn", ignoreCase = true) ||
                    norm.contains("Victor", ignoreCase = true) -> V_SATURN
                norm.contains("Hi-Saturn", ignoreCase = true) ||
                    norm.contains("HiSaturn", ignoreCase = true) ||
                    norm.contains("Hitachi", ignoreCase = true) -> HI_SATURN
                norm.equals("Sega Saturn", ignoreCase = true) ||
                    (norm.contains("Saturn", ignoreCase = true) && !norm.contains("Android", ignoreCase = true)) -> SATURN
                else -> null
            }
        }
    }
}

@Serializable
data class SgwDownloadVariant(
    val format: String = "",
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val downloadUrl: String = "",
)

@Serializable
data class SgwTranslationGameRef(
    val id: Int = 0,
    val title: String = "",
    val correctTitle: String? = null,
    val correctTitle2: String? = null,
    val finalTitle: String? = null,
    val serialId: String? = null,
    val codeName: String? = null,
    val crc: String? = null,
    val md5: String? = null,
    val chdSha1: String? = null,
    val cover: String? = null,
    val platformId: Int = 0,
    val platformName: String? = null,
)

@Serializable
data class SgwTranslationRelease(
    val id: Int = 0,
    val gameId: Int = 0,
    val platformId: Int = 0,
    val platformName: String = "",
    val version: String = "",
    val internalBuild: Int = 0,
    val gameVersion: String = "",
    val translationType: String = "",
    val progress: String = "",
    val author: String = "",
    val title: String = "",
    val changelog: String = "",
    val fileUrl: String = "",
    val fileName: String = "",
    val fileSize: String = "",
    val fileSizeBytes: Long = 0L,
    val downloads: Int = 0,
    val isCurrent: Boolean = true,
    val isDeleted: Boolean = false,
    val updatedAt: String = "",
    val game: SgwTranslationGameRef? = null,
)

@Serializable
data class SgwCatalogGame(
    val id: Int,
    val title: String,
    val correctTitle: String? = null,
    val correctTitle2: String? = null,
    val finalTitle: String? = null,
    val version: String? = null,
    val codeName: String? = null,
    val cover: String? = null,
    val size: String? = null,
    val fileSizeBytes: Long = 0L,
    val downloads: Int = 0,
    val isRecommended: Boolean = false,
    val platformId: Int = 246,
    val platformName: String = "Sega Saturn",
    val developer: String? = null,
    val publisher: String? = null,
    val regions: List<String> = emptyList(),
    val textLangs: List<String> = emptyList(),
    val voiceLangs: List<String> = emptyList(),
    val retroachievements: Boolean = false,
    val serialId: String? = null,
    val crc: String? = null,
    val md5: String? = null,
    val chdSha1: String? = null,
    val fileExists: Boolean = false,
    val hasFile: Boolean = false,
    val modNames: List<String> = emptyList(),
    val translator: String? = null,
    val translationVersion: String? = null,
    val isStormTeam: Boolean = false,
    val variants: List<SgwDownloadVariant> = emptyList(),
    val variantsExplicitlyEmpty: Boolean = false,
)

data class SgwStoreItem(
    val key: String,
    val gameId: Int,
    val title: String,
    val rawTitle: String,
    val platform: SgwPlatform = SgwPlatform.SATURN,
    val platformName: String = "Sega Saturn",
    val version: String = "",
    val codeName: String = "",
    val sizeLabel: String = "",
    val fileSizeBytes: Long = 0L,
    val coverUrl: String? = null,
    val regions: List<String> = emptyList(),
    val textLangs: List<String> = emptyList(),
    val hasRetroAchievements: Boolean = false,
    val serialId: String = "",
    val crc: String = "",
    val md5: String = "",
    val chdSha1: String = "",
    val downloads: Int = 0,
    val isRecommended: Boolean = false,
    val catalogGame: SgwCatalogGame? = null,
    val translations: List<SgwTranslationRelease> = emptyList(),
    val isStandaloneTranslation: Boolean = false,
    val isTranslationRus: Boolean = false,
    val translator: String = "",
    val translationVersion: String = "",
    val translationType: String = "",
    val translationProgress: String = "",
    val translationNotes: String = "",
    val isStormTeam: Boolean = false,
    val downloadUrls: List<String> = emptyList(),
) {
    val platformSlug: String
        get() = platform.slug

    val latestTranslation: SgwTranslationRelease?
        get() = translations.maxWithOrNull(
            compareBy<SgwTranslationRelease> { it.isCurrent }
                .thenComparator { a, b -> SgwVersionComparator.compareVersions(a.version, b.version) }
                .thenBy { it.internalBuild }
                .thenBy { it.id },
        )

    val effectiveVersion: String
        get() = translationVersion.takeIf { it.isNotBlank() }
            ?: latestTranslation?.version?.takeIf { it.isNotBlank() }?.let { SgwVersionComparator.cleanVersionString(it) }
            ?: version

    val effectiveTranslationVersion: String
        get() = translationVersion.takeIf { it.isNotBlank() }
            ?: latestTranslation?.version?.takeIf { it.isNotBlank() }?.let { SgwVersionComparator.cleanVersionString(it) }
            ?: ""

    val effectiveTranslator: String
        get() = translator.takeIf { it.isNotBlank() }
            ?: latestTranslation?.author?.takeIf { it.isNotBlank() }
            ?: ""

    val hasRussian: Boolean
        get() = isTranslationRus || translations.isNotEmpty() || translator.isNotBlank() ||
            textLangs.any { it.contains("RUS", ignoreCase = true) || it.contains("РУС", ignoreCase = true) }

    val canDownload: Boolean
        get() = downloadUrls.isNotEmpty() ||
            (catalogGame?.fileExists == true || catalogGame?.hasFile == true) ||
            (latestTranslation?.fileUrl?.isNotBlank() == true) ||
            (latestTranslation?.id ?: 0) > 0
}

@Serializable
data class SgwInstalledRecord(
    val romUri: String,
    val fileName: String,
    val gameId: Int = 0,
    val translationReleaseId: Int = 0,
    val installedVersion: String = "",
    val installedTranslationBuild: Int = 0,
    val platformName: String = "Sega Saturn",
    val isRussian: Boolean = false,
    val isStormTeam: Boolean = false,
    val translator: String = "",
    val fileSizeBytes: Long = 0L,
    val installedAtEpochMs: Long = 0L,
)

enum class SgwUpdateKind {
    CATALOG_VERSION,
    TRANSLATION_UPDATE,
    TRANSLATION_AVAILABLE,
}

data class SgwDownloadSourceChoice(
    val id: String,
    val label: String,
    val version: String,
    val sizeLabel: String,
    val translationRelease: SgwTranslationRelease? = null,
    val isCatalogDownload: Boolean = false,
)

data class SgwGameUpdateInfo(
    val romUri: String,
    val romName: String,
    val storeItem: SgwStoreItem,
    val currentVersion: String,
    val latestVersion: String,
    val updateKind: SgwUpdateKind,
    val changelog: String = "",
    val downloadChoices: List<SgwDownloadSourceChoice> = emptyList(),
)

data class SgwDownloadProgress(
    val itemKey: String,
    val title: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val stageLabel: String,
) {
    val percent: Int
        get() = if (totalBytes > 0L) ((bytesDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else -1
}
