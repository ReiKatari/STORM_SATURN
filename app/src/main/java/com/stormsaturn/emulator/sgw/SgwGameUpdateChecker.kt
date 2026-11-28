package com.stormsaturn.emulator.sgw

import android.content.Context
import com.stormsaturn.emulator.domain.model.rom.Rom

object SgwGameUpdateChecker {

    fun findUpdatesForRoms(
        context: Context,
        roms: List<Rom>,
        storeItems: List<SgwStoreItem>,
    ): Map<String, SgwGameUpdateInfo> {
        if (roms.isEmpty() || storeItems.isEmpty()) return emptyMap()

        val byGameId = storeItems.filter { it.gameId > 0 }.associateBy { it.gameId }
        val result = LinkedHashMap<String, SgwGameUpdateInfo>()

        for (rom in roms) {
            if (false) continue
            val uriStr = rom.uri.toString()
            val tracked = SgwInstalledIndexStore.findForRom(context, uriStr, rom.fileName)

            val matchedItem = (tracked?.gameId?.takeIf { it > 0 }?.let { byGameId[it] })
                ?: storeItems.firstOrNull { item ->
                    val altTitles = buildList {
                        add(item.rawTitle)
                        item.catalogGame?.correctTitle2?.let { add(it) }
                        item.catalogGame?.title?.let { add(it) }
                        item.translations.forEach { tr ->
                            if (tr.title.isNotBlank()) add(tr.title)
                            tr.game?.title?.let { add(it) }
                        }
                    }
                    SgwVersionComparator.titlesMatch(rom.name, rom.fileName, item.title, altTitles)
                } ?: continue

            val info = evaluateUpdate(rom, matchedItem, tracked) ?: continue
            result[uriStr] = info
        }
        return result
    }

    fun evaluateUpdate(
        rom: Rom,
        item: SgwStoreItem,
        tracked: SgwInstalledRecord?,
    ): SgwGameUpdateInfo? {
        val localIsRus = tracked?.isRussian ?: SgwVersionComparator.hasRussianHint(rom.fileName, rom.name)
        val localVer = SgwVersionComparator.cleanVersionString(tracked?.installedVersion)
            .ifEmpty { SgwVersionComparator.extractVersionFromFileName(rom.fileName) }
        val localBuild = tracked?.installedTranslationBuild
            ?: SgwVersionComparator.extractBuildNumber(rom.fileName)

        val latestTr = item.latestTranslation
        val catalogVer = SgwVersionComparator.cleanVersionString(item.version)

        val choices = buildDownloadChoices(item)
        if (choices.isEmpty()) return null

        // Case 1: Latest translation update exists for a Russian ROM or tracked translation
        if (latestTr != null && (localIsRus || tracked?.translationReleaseId != null && tracked.translationReleaseId > 0)) {
            val trVer = SgwVersionComparator.cleanVersionString(latestTr.version)
            val newerByBuild = latestTr.internalBuild > 0 && localBuild > 0 && latestTr.internalBuild > localBuild
            val newerByVer = trVer.isNotEmpty() && localVer.isNotEmpty() && SgwVersionComparator.compareVersions(trVer, localVer) > 0
            val newerByReleaseId = tracked?.translationReleaseId != null &&
                tracked.translationReleaseId > 0 &&
                latestTr.id > tracked.translationReleaseId &&
                (newerByBuild || newerByVer || (trVer.isNotEmpty() && !trVer.equals(localVer, ignoreCase = true)))

            if (newerByBuild || newerByVer || newerByReleaseId) {
                return SgwGameUpdateInfo(
                    romUri = rom.uri.toString(),
                    romName = rom.name,
                    storeItem = item,
                    currentVersion = localVer.ifEmpty { if (localBuild > 0) "build $localBuild" else "RUS" },
                    latestVersion = trVer.ifEmpty { "build ${latestTr.internalBuild}" },
                    updateKind = SgwUpdateKind.TRANSLATION_UPDATE,
                    changelog = latestTr.changelog.takeIf { it.isNotBlank() }.orEmpty(),
                    downloadChoices = choices,
                )
            }
        }

        // Case 2: Main site version is newer than tracked or filename-detected version
        if (catalogVer.isNotEmpty() && localVer.isNotEmpty() &&
            SgwVersionComparator.compareVersions(catalogVer, localVer) > 0
        ) {
            return SgwGameUpdateInfo(
                romUri = rom.uri.toString(),
                romName = rom.name,
                storeItem = item,
                currentVersion = localVer,
                latestVersion = catalogVer,
                updateKind = SgwUpdateKind.CATALOG_VERSION,
                changelog = latestTr?.changelog.orEmpty(),
                downloadChoices = choices,
            )
        }

        // Case 3: Local game is NOT marked Russian yet, and STORM GAMES WORLD /translations has a Russian version!
        if (!localIsRus && latestTr != null && latestTr.fileUrl.isNotBlank()) {
            val trVer = SgwVersionComparator.cleanVersionString(latestTr.version).ifEmpty { "RUS" }
            return SgwGameUpdateInfo(
                romUri = rom.uri.toString(),
                romName = rom.name,
                storeItem = item,
                currentVersion = localVer.ifEmpty { "ENG" },
                latestVersion = "RUS $trVer".trim(),
                updateKind = SgwUpdateKind.TRANSLATION_AVAILABLE,
                changelog = latestTr.changelog.takeIf { it.isNotBlank() }.orEmpty(),
                downloadChoices = choices,
            )
        }

        return null
    }

    fun buildDownloadChoices(item: SgwStoreItem): List<SgwDownloadSourceChoice> {
        val list = mutableListOf<SgwDownloadSourceChoice>()
        val tr = item.latestTranslation
        if (tr != null && tr.fileUrl.isNotBlank()) {
            val ver = SgwVersionComparator.cleanVersionString(tr.version).ifEmpty {
                SgwVersionComparator.cleanVersionString(tr.gameVersion)
            }
            list.add(
                SgwDownloadSourceChoice(
                    id = "tr_${tr.id}",
                    label = buildString {
                        append("STORM GAMES WORLD - ")
                        append(if (tr.translationType.isNotBlank()) tr.translationType else "RUS")
                        if (ver.isNotBlank()) append(" (").append(ver).append(")")
                    },
                    version = ver,
                    sizeLabel = tr.fileSize,
                    translationRelease = tr,
                    isCatalogDownload = false,
                ),
            )
        }
        val cat = item.catalogGame
        if (cat != null && (cat.fileExists || cat.hasFile)) {
            val ver = SgwVersionComparator.cleanVersionString(cat.version)
            list.add(
                SgwDownloadSourceChoice(
                    id = "cat_${cat.id}",
                    label = buildString {
                        append("STORM GAMES WORLD - ")
                        append(item.platformName)
                        if (ver.isNotBlank()) append(" (").append(ver).append(")")
                    },
                    version = ver,
                    sizeLabel = cat.size.orEmpty(),
                    translationRelease = null,
                    isCatalogDownload = true,
                ),
            )
        }
        return list
    }
}
