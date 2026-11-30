package com.stormsaturn.emulator.sgw

import android.content.Context
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import java.io.File

data class SgwCatalogMatchResult(
    val installedRomByItemKey: Map<String, Rom> = emptyMap(),
    val installedRecordByItemKey: Map<String, SgwInstalledRecord> = emptyMap(),
    val updatesByItemKey: Map<String, SgwGameUpdateInfo> = emptyMap(),
    val updatesByRomUri: Map<String, SgwGameUpdateInfo> = emptyMap(),
)

object SgwGameUpdateChecker {

    private val KNOWN_THIRD_PARTY_TRANSLATORS = listOf(
        "rgr",
        "kudos",
        "vector",
        "piramida",
        "exclusive",
        "paradox",
        "megera",
        "medved",
        "golden leon",
        "chief net",
        "magic team",
        "shedevr",
        "lis",
        "rusbox",
        "pscd",
        "consolgames",
        "tallinn",
    )

    fun findUpdatesForRoms(
        context: Context,
        roms: List<Rom>,
        storeItems: List<SgwStoreItem>,
    ): Map<String, SgwGameUpdateInfo> {
        return matchLocalRomsToCatalog(context, roms, storeItems).updatesByRomUri
    }

    /**
     * Strict 1-to-1 per-edition matching with strict translation branch isolation:
     * 1. Original ROMs (!localIsRus) can ONLY match and update against Original catalog entries (!item.hasRussian).
     *    An original 1.0 ROM is NEVER offered a Russian translation (e.g. 1.4) as an update.
     * 2. STORM TEAM Russian translations can ONLY match and update against STORM TEAM Russian entries.
     * 3. Other Russian translations can ONLY match and update against non-STORM-TEAM Russian entries
     *    from the same translator branch.
     * 4. If the website lists multiple editions/versions and the device has 1, ONLY that 1 matching edition
     *    is marked as Installed.
     */
    fun matchLocalRomsToCatalog(
        context: Context,
        roms: List<Rom>,
        storeItems: List<SgwStoreItem>,
    ): SgwCatalogMatchResult {
        if (roms.isEmpty() || storeItems.isEmpty()) return SgwCatalogMatchResult()

        val installedRomByItemKey = LinkedHashMap<String, Rom>()
        val installedRecordByItemKey = LinkedHashMap<String, SgwInstalledRecord>()
        val updatesByItemKey = LinkedHashMap<String, SgwGameUpdateInfo>()
        val updatesByRomUri = LinkedHashMap<String, SgwGameUpdateInfo>()

        val trackedAll = SgwInstalledIndexStore.getAll(context)
        val trackedByUri = trackedAll.associateBy { it.romUri }
        val trackedByFileName = trackedAll.associateBy { it.fileName.lowercase() }

        for (rom in roms) {
            val uriStr = rom.uri.toString()
            val tracked = trackedByUri[uriStr]
                ?: trackedByFileName[rom.fileName.lowercase()]
            val localRegions = extractLocalRomRegions(rom)
            val localIsRus = tracked?.isRussian
                ?: (rom.isTranslatedRus || SgwVersionComparator.hasRussianHint(rom.fileName, rom.name))
            val localExplicitTranslator = extractLocalTranslatorNorm(rom, tracked)
            val localIsStormTeamBase = localIsRus && (
                tracked?.isStormTeam == true ||
                    SgwVersionComparator.hasStormTeamHint(rom.fileName, rom.name, tracked?.translator)
                )
            val localVer = SgwVersionComparator.cleanVersionString(tracked?.installedVersion)
                .ifEmpty { SgwVersionComparator.extractVersionFromFileName(rom.fileName) }
            val localBuild = tracked?.installedTranslationBuild?.takeIf { it > 0 }
                ?: SgwVersionComparator.extractBuildNumber(rom.fileName)
            val localSerial = normalizeSerial(rom.productId.ifBlank { rom.gameCode })
            val localFileSize = resolveLocalFileSize(rom, tracked)

            val compatibleItems = storeItems.filter { item ->
                isRomTitleOrIdCompatible(rom, tracked, localSerial, item)
            }
            if (compatibleItems.isEmpty()) continue

            // 1. Pick the SINGLE best exact-edition installed match (never outdated)
            var bestInstalledItem: SgwStoreItem? = null
            var bestInstalledScore = Int.MIN_VALUE

            // 2. Pick the SINGLE best update candidate for this ROM
            var bestUpdateInfo: SgwGameUpdateInfo? = null
            var bestUpdateScore = Int.MIN_VALUE

            for (item in compatibleItems) {
                val itemRegions = SgwVersionComparator.extractCanonicalRegions(item.regions, "${item.title} ${item.rawTitle}")
                val regionCompat = regionCompatibility(localRegions, itemRegions)
                val idMatch = tracked != null && tracked.gameId > 0 && tracked.gameId == item.gameId
                val itemSerial = normalizeSerial(item.serialId)
                val serialMatch = localSerial.length >= 5 && itemSerial == localSerial

                // Legacy migration: if a pre-1.2.1 tracked SGW install recorded isRussian=true for this exact
                // STORM TEAM gameId before isStormTeam/translator fields existed, treat it as STORM TEAM.
                val legacyTrackedStormTeam = idMatch &&
                    tracked != null &&
                    tracked.isRussian &&
                    tracked.translator.isBlank() &&
                    localExplicitTranslator.isEmpty() &&
                    item.isStormTeam
                val localIsStormTeam = localIsStormTeamBase || legacyTrackedStormTeam

                // STRICT BRANCH ISOLATION:
                // Original <-> Original ONLY; STORM TEAM RUS <-> STORM TEAM RUS ONLY; Other RUS <-> Other RUS ONLY.
                if (!isBranchCompatible(localIsRus, localIsStormTeam, localExplicitTranslator, item)) {
                    continue
                }

                val remoteVer = resolveComparableRemoteVersion(item, localIsRus)
                val sizeExact = localFileSize > 0L && item.fileSizeBytes > 0L && localFileSize == item.fileSizeBytes

                // Evaluate whether this specific site item is an UPDATE for this ROM
                val updateCandidate = evaluateUpdateForEdition(
                    rom = rom,
                    item = item,
                    tracked = tracked,
                    idMatch = idMatch,
                    regionCompat = regionCompat,
                    localIsRus = localIsRus,
                    localIsStormTeam = localIsStormTeam,
                    localVer = localVer,
                    localBuild = localBuild,
                    sizeExact = sizeExact,
                )
                if (updateCandidate != null) {
                    var uScore = 0
                    if (idMatch) uScore += 500
                    if (serialMatch) uScore += 200
                    uScore += regionCompat * 100
                    if (updateCandidate.updateKind == SgwUpdateKind.TRANSLATION_UPDATE) uScore += 180
                    if (updateCandidate.updateKind == SgwUpdateKind.CATALOG_VERSION) uScore += 140
                    if (item.isStormTeam && localIsStormTeam) uScore += 60
                    val verPartsBonus = SgwVersionComparator.compareVersions(updateCandidate.latestVersion, "1.0").coerceIn(-10, 50)
                    uScore += verPartsBonus
                    if (uScore > bestUpdateScore) {
                        bestUpdateScore = uScore
                        bestUpdateInfo = updateCandidate
                    }
                    continue
                }

                // Otherwise check if this item is the EXACT installed edition
                if (!idMatch && regionCompat < 0) continue

                // If both local and remote have explicit versions and remote != local, do not claim another version is installed
                if (localVer.isNotEmpty() && remoteVer.isNotEmpty()) {
                    val cmp = SgwVersionComparator.compareVersions(remoteVer, localVer)
                    if (cmp != 0 && !idMatch) continue
                } else if (localVer.isEmpty() && remoteVer.isNotEmpty() &&
                    SgwVersionComparator.compareVersions(remoteVer, "1.0") != 0 && !idMatch && !sizeExact
                ) {
                    continue
                }

                var iScore = 0
                if (idMatch) iScore += 1000
                if (tracked != null && tracked.translationReleaseId > 0 &&
                    item.translations.any { it.id == tracked.translationReleaseId }
                ) {
                    iScore += 400
                }
                if (serialMatch) iScore += 300
                if (localVer.isNotEmpty() && remoteVer.isNotEmpty() &&
                    SgwVersionComparator.compareVersions(remoteVer, localVer) == 0
                ) {
                    iScore += 250
                }
                if (sizeExact) iScore += 200
                iScore += regionCompat * 120
                if (item.isStormTeam && localIsStormTeam) iScore += 80

                if (iScore > bestInstalledScore) {
                    bestInstalledScore = iScore
                    bestInstalledItem = item
                }
            }

            if (bestInstalledItem != null) {
                installedRomByItemKey.putIfAbsent(bestInstalledItem.key, rom)
                if (tracked != null) {
                    installedRecordByItemKey.putIfAbsent(bestInstalledItem.key, tracked)
                }
            }

            if (bestUpdateInfo != null) {
                val targetKey = bestUpdateInfo.storeItem.key
                // Never show both Installed and Update on the exact same card
                installedRomByItemKey.remove(targetKey)
                updatesByItemKey[targetKey] = bestUpdateInfo
                updatesByRomUri[uriStr] = bestUpdateInfo
            }
        }

        return SgwCatalogMatchResult(
            installedRomByItemKey = installedRomByItemKey,
            installedRecordByItemKey = installedRecordByItemKey,
            updatesByItemKey = updatesByItemKey,
            updatesByRomUri = updatesByRomUri,
        )
    }

    internal fun isBranchCompatible(
        localIsRus: Boolean,
        localIsStormTeam: Boolean,
        localExplicitTranslatorNorm: String,
        item: SgwStoreItem,
    ): Boolean {
        val itemIsRus = item.hasRussian
        val itemIsStormTeam = item.isStormTeam || SgwVersionComparator.hasStormTeamHint(item.effectiveTranslator)

        // Rule 1: Original ROMs can ONLY match/update Original catalog entries.
        if (!localIsRus) {
            return !itemIsRus && !itemIsStormTeam
        }

        // Rule 2: Translated ROMs can NEVER match/update Original catalog entries.
        if (!itemIsRus) {
            return false
        }

        // Rule 3: STORM TEAM translations can ONLY match/update STORM TEAM translations,
        // and non-STORM-TEAM translations can NEVER update to STORM TEAM translations.
        if (localIsStormTeam != itemIsStormTeam) {
            return false
        }

        // Rule 4: For non-STORM-TEAM Russian translations, require translator match when both are known.
        if (!localIsStormTeam && localExplicitTranslatorNorm.isNotEmpty()) {
            val itemTranslatorNorm = SgwVersionComparator.normalizeTranslatorName(item.effectiveTranslator)
            if (itemTranslatorNorm.isNotEmpty() &&
                itemTranslatorNorm != localExplicitTranslatorNorm &&
                !itemTranslatorNorm.contains(localExplicitTranslatorNorm) &&
                !localExplicitTranslatorNorm.contains(itemTranslatorNorm)
            ) {
                return false
            }
        }

        return true
    }

    private fun extractLocalTranslatorNorm(rom: Rom, tracked: SgwInstalledRecord?): String {
        val fromTracked = SgwVersionComparator.normalizeTranslatorName(tracked?.translator)
        if (fromTracked.isNotEmpty()) return fromTracked

        val combined = SgwVersionComparator.normalizeTranslatorName("${rom.fileName} ${rom.name}")
        if (combined.contains("storm team") || combined.contains("stormteam")) {
            return "storm team"
        }
        for (known in KNOWN_THIRD_PARTY_TRANSLATORS) {
            if (Regex("""(?<![a-z0-9])${Regex.escape(known)}(?![a-z0-9])""").containsMatchIn(combined)) {
                return known
            }
        }
        return ""
    }

    private fun evaluateUpdateForEdition(
        rom: Rom,
        item: SgwStoreItem,
        tracked: SgwInstalledRecord?,
        idMatch: Boolean,
        regionCompat: Int,
        localIsRus: Boolean,
        localIsStormTeam: Boolean,
        localVer: String,
        localBuild: Int,
        sizeExact: Boolean,
    ): SgwGameUpdateInfo? {
        // Never suggest an update from a conflicting region unless exact tracked gameId matches
        if (!idMatch && regionCompat < 0) return null

        val choices = buildDownloadChoices(item)
        if (choices.isEmpty()) return null

        val latestTr = item.latestTranslation
        val remoteTrVer = SgwVersionComparator.cleanVersionString(item.effectiveTranslationVersion)
        val catalogVer = SgwVersionComparator.cleanVersionString(item.version)

        // Case 1: Russian translation ROM -> newer translation in the EXACT same translator branch
        if (localIsRus && item.hasRussian) {
            // Double guard: STORM TEAM must match STORM TEAM
            val itemIsStorm = item.isStormTeam || SgwVersionComparator.hasStormTeamHint(item.effectiveTranslator)
            if (localIsStormTeam != itemIsStorm) return null

            val remoteEffectiveTr = remoteTrVer.ifEmpty { catalogVer }
            val newerByBuild = latestTr != null && latestTr.internalBuild > 0 && localBuild > 0 &&
                latestTr.internalBuild > localBuild
            val newerByVer = !sizeExact && remoteEffectiveTr.isNotEmpty() &&
                SgwVersionComparator.isRemoteNewer(localVer, remoteEffectiveTr)
            val newerByReleaseId = !sizeExact && latestTr != null &&
                tracked != null && tracked.translationReleaseId > 0 &&
                latestTr.id > tracked.translationReleaseId &&
                (remoteEffectiveTr.isEmpty() || SgwVersionComparator.compareVersions(remoteEffectiveTr, localVer) >= 0)

            if (newerByBuild || newerByVer || newerByReleaseId) {
                val displayLocal = localVer.ifEmpty { if (localBuild > 0) "build $localBuild" else "1.0" }
                val displayRemote = remoteEffectiveTr.ifEmpty { "build ${latestTr?.internalBuild ?: 1}" }
                return SgwGameUpdateInfo(
                    romUri = rom.uri.toString(),
                    romName = rom.name,
                    storeItem = item,
                    currentVersion = displayLocal,
                    latestVersion = displayRemote,
                    updateKind = SgwUpdateKind.TRANSLATION_UPDATE,
                    changelog = item.translationNotes.ifBlank { latestTr?.changelog.orEmpty() },
                    downloadChoices = choices,
                )
            }
            return null
        }

        // Case 2: Original ROM -> newer original version ONLY (never to any translation)
        if (!localIsRus && !item.hasRussian && !item.isStormTeam) {
            if (!sizeExact && catalogVer.isNotEmpty() && SgwVersionComparator.isRemoteNewer(localVer, catalogVer)) {
                return SgwGameUpdateInfo(
                    romUri = rom.uri.toString(),
                    romName = rom.name,
                    storeItem = item,
                    currentVersion = localVer.ifEmpty { "1.0" },
                    latestVersion = catalogVer,
                    updateKind = SgwUpdateKind.CATALOG_VERSION,
                    changelog = item.translationNotes.ifBlank { latestTr?.changelog.orEmpty() },
                    downloadChoices = choices,
                )
            }
            return null
        }

        return null
    }

    private fun resolveComparableRemoteVersion(item: SgwStoreItem, localIsRus: Boolean): String {
        return if (localIsRus || item.hasRussian) {
            SgwVersionComparator.cleanVersionString(item.effectiveTranslationVersion)
                .ifEmpty { SgwVersionComparator.cleanVersionString(item.version) }
        } else {
            SgwVersionComparator.cleanVersionString(item.version)
        }
    }

    private fun isRomTitleOrIdCompatible(
        rom: Rom,
        tracked: SgwInstalledRecord?,
        localSerial: String,
        item: SgwStoreItem,
    ): Boolean {
        if (tracked != null && tracked.gameId > 0 && tracked.gameId == item.gameId) return true
        val itemSerial = normalizeSerial(item.serialId)
        if (localSerial.length >= 5 && itemSerial == localSerial) return true

        val altTitles = buildList {
            add(item.rawTitle)
            item.catalogGame?.correctTitle?.let { add(it) }
            item.catalogGame?.correctTitle2?.let { add(it) }
            item.catalogGame?.title?.let { add(it) }
            item.translations.forEach { tr ->
                if (tr.title.isNotBlank()) add(tr.title)
                tr.game?.title?.let { add(it) }
            }
        }
        return SgwVersionComparator.titlesMatch(rom.name, rom.fileName, item.title, altTitles)
    }

    private fun extractLocalRomRegions(rom: Rom): Set<String> {
        val result = LinkedHashSet<String>()
        result.addAll(SgwVersionComparator.extractCanonicalRegions(emptyList(), "${rom.fileName} ${rom.name}"))
        val rc = rom.regionCode.trim().uppercase()
        if (rc.isNotEmpty()) {
            SgwVersionComparator.canonicalRegion(rc)?.let { result.add(it) }
            if (result.isEmpty()) {
                for (ch in rc) {
                    when (ch) {
                        'U' -> result.add("US")
                        'E', 'L' -> result.add("EU")
                        'J' -> result.add("JP")
                        'K' -> result.add("KR")
                        'T', 'A' -> result.add("AS")
                        'B' -> result.add("BR")
                    }
                }
            }
        }
        if (result.isEmpty()) {
            when (rom.region) {
                SaturnRegion.NORTH_AMERICA -> result.add("US")
                SaturnRegion.EUROPE -> result.add("EU")
                SaturnRegion.JAPAN -> result.add("JP")
                SaturnRegion.TAIWAN_KOREA -> {
                    result.add("KR")
                    result.add("AS")
                }
                SaturnRegion.AUTO -> Unit
            }
        }
        return result
    }

    /**
     * +1 if exact region match, 0 if unknown/World on either side, -1 if explicitly conflicting regions.
     */
    private fun regionCompatibility(localRegions: Set<String>, itemRegions: Set<String>): Int {
        if (localRegions.isEmpty() || itemRegions.isEmpty()) return 0
        if (localRegions.any { it in itemRegions }) return 1
        if ("WW" in localRegions || "WW" in itemRegions) return 0
        return -1
    }

    private fun resolveLocalFileSize(rom: Rom, tracked: SgwInstalledRecord?): Long {
        if (tracked != null && tracked.fileSizeBytes > 0L) return tracked.fileSizeBytes
        if (rom.uri.scheme == "file") {
            val f = rom.uri.path?.let(::File)
            if (f != null && f.isFile) return f.length()
        }
        return 0L
    }

    fun buildDownloadChoices(item: SgwStoreItem): List<SgwDownloadSourceChoice> {
        val list = mutableListOf<SgwDownloadSourceChoice>()
        val tr = item.latestTranslation
        if (tr != null && (tr.fileUrl.isNotBlank() || tr.id > 0)) {
            val ver = SgwVersionComparator.cleanVersionString(tr.version).ifEmpty {
                SgwVersionComparator.cleanVersionString(tr.gameVersion)
            }
            list.add(
                SgwDownloadSourceChoice(
                    id = "tr_${tr.id}",
                    label = buildString {
                        append("STORM GAMES WORLD - ")
                        append(if (tr.author.isNotBlank()) tr.author else if (tr.translationType.isNotBlank()) tr.translationType else "RUS")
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

    fun normalizeSerial(raw: String?): String {
        return raw.orEmpty()
            .trim()
            .removePrefix("0x")
            .removePrefix("0X")
            .replace("-", "")
            .replace(" ", "")
            .uppercase()
    }
}
