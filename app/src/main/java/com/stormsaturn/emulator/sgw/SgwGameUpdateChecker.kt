package com.stormsaturn.emulator.sgw

import android.content.Context
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class SgwCatalogMatchResult(
    val installedRomByItemKey: Map<String, Rom> = emptyMap(),
    val installedRecordByItemKey: Map<String, SgwInstalledRecord> = emptyMap(),
    val updatesByItemKey: Map<String, SgwGameUpdateInfo> = emptyMap(),
    val updatesByRomUri: Map<String, SgwGameUpdateInfo> = emptyMap(),
)

internal data class LocalRomSnapshot(
    val uriString: String,
    val name: String,
    val fileName: String,
    val productId: String = "",
    val gameCode: String = "",
    val regionCode: String = "",
    val region: SaturnRegion = SaturnRegion.AUTO,
    val retroAchievementsHash: String = "",
    val isTranslatedRus: Boolean = false,
    val fileSizeBytes: Long = 0L,
    val chdSha1: String = "",
)

internal data class SgwSnapshotMatchResult(
    val installedSnapshotByItemKey: Map<String, LocalRomSnapshot> = emptyMap(),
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

    private val cachedUriFileSizes = ConcurrentHashMap<String, Long>()
    private val cachedUriChdSha1 = ConcurrentHashMap<String, String>()

    fun invalidateCachedSize(romUri: String) {
        cachedUriFileSizes.remove(romUri)
        cachedUriChdSha1.remove(romUri)
    }

    internal fun readChdV5Sha1(context: Context, rom: Rom): String {
        if (!rom.fileName.endsWith(".chd", ignoreCase = true)) return ""
        val key = rom.uri.toString()
        cachedUriChdSha1[key]?.let { return it }
        val sha1 = runCatching {
            val stream = if (rom.uri.scheme == "file") {
                rom.uri.path?.let(::File)?.takeIf { it.isFile }?.inputStream()
            } else {
                context.contentResolver.openInputStream(rom.uri)
            } ?: return@runCatching ""
            stream.use { inp ->
                val header = ByteArray(124)
                var read = 0
                while (read < header.size) {
                    val n = inp.read(header, read, header.size - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < 104) return@use ""
                val magic = String(header, 0, 8, Charsets.US_ASCII)
                if (magic != "MComprHD") return@use ""
                fun readBeInt(off: Int): Int =
                    ((header[off].toInt() and 0xFF) shl 24) or
                        ((header[off + 1].toInt() and 0xFF) shl 16) or
                        ((header[off + 2].toInt() and 0xFF) shl 8) or
                        (header[off + 3].toInt() and 0xFF)
                val headerLen = readBeInt(8)
                val version = readBeInt(12)
                if (headerLen < 124 || version != 5) return@use ""
                val sb = StringBuilder(40)
                for (i in 84 until 104) {
                    sb.append(String.format(Locale.ROOT, "%02x", header[i].toInt() and 0xFF))
                }
                sb.toString()
            }
        }.getOrDefault("")
        cachedUriChdSha1[key] = sha1
        return sha1
    }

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
     *    An original 1.0 ROM is NEVER offered a Russian translation (e.g. 1.5) as an update.
     * 2. STORM TEAM Russian translations can ONLY match and update against STORM TEAM Russian entries.
     *    Copied untracked SGW files (`[MOD - M. RUS]`, `(1G+1M)`) are recognized as STORM TEAM when
     *    no third-party translator tag is present and matched by exact release byte size when available.
     * 3. Other Russian translations can ONLY match and update against non-STORM-TEAM Russian entries
     *    from the same translator branch.
     * 4. If the website lists multiple editions/versions and the device has 1, ONLY that 1 matching edition
     *    is marked as Installed or Update.
     */
    fun matchLocalRomsToCatalog(
        context: Context,
        roms: List<Rom>,
        storeItems: List<SgwStoreItem>,
    ): SgwCatalogMatchResult {
        if (roms.isEmpty() || storeItems.isEmpty()) return SgwCatalogMatchResult()
        val trackedAll = SgwInstalledIndexStore.getAll(context)
        val trackedByUri = trackedAll.associateBy { it.romUri }
        val trackedByFileName = trackedAll.associateBy { it.fileName.lowercase() }

        val romByUri = HashMap<String, Rom>(roms.size)
        val snapshots = roms.map { rom ->
            val uriStr = rom.uri.toString()
            romByUri[uriStr] = rom
            val tracked = trackedByUri[uriStr] ?: trackedByFileName[rom.fileName.lowercase()]
            val fileSize = tracked?.fileSizeBytes?.takeIf { it > 0L } ?: resolveSafFileSize(context, rom)
            LocalRomSnapshot(
                uriString = uriStr,
                name = rom.name,
                fileName = rom.fileName,
                productId = rom.productId,
                gameCode = rom.gameCode,
                regionCode = rom.regionCode,
                region = rom.region,
                retroAchievementsHash = rom.retroAchievementsHash,
                isTranslatedRus = rom.isTranslatedRus,
                fileSizeBytes = fileSize,
                chdSha1 = readChdV5Sha1(context, rom),
            )
        }

        val snapRes = matchSnapshotsToCatalog(snapshots, storeItems, trackedAll)
        val installedRomByItemKey = LinkedHashMap<String, Rom>(snapRes.installedSnapshotByItemKey.size)
        snapRes.installedSnapshotByItemKey.forEach { (itemKey, snap) ->
            romByUri[snap.uriString]?.let { rom ->
                installedRomByItemKey[itemKey] = rom
            }
        }
        return SgwCatalogMatchResult(
            installedRomByItemKey = installedRomByItemKey,
            installedRecordByItemKey = snapRes.installedRecordByItemKey,
            updatesByItemKey = snapRes.updatesByItemKey,
            updatesByRomUri = snapRes.updatesByRomUri,
        )
    }

    private data class RemoteTargetKey(
        val platform: SgwPlatform,
        val targetIdKey: String,
        val isTranslated: Boolean,
        val translationReleaseId: Int,
    )

    private data class PendingSaturnUpdate(
        val info: SgwGameUpdateInfo,
        val score: Int,
        val trackedIdMatch: Boolean,
    )

    private fun remoteTargetKey(item: SgwStoreItem): RemoteTargetKey {
        val translated = item.hasRussian
        val targetIdKey = if (item.gameId > 0) {
            "id:${item.gameId}"
        } else {
            "title:${SgwVersionComparator.normalizeGameTitle(item.title)}"
        }
        return RemoteTargetKey(
            platform = item.platform,
            targetIdKey = targetIdKey,
            isTranslated = translated,
            translationReleaseId = if (translated) (item.latestTranslation?.id ?: 0) else 0,
        )
    }

    internal fun matchSnapshotsToCatalog(
        snapshots: List<LocalRomSnapshot>,
        storeItems: List<SgwStoreItem>,
        trackedAll: List<SgwInstalledRecord> = emptyList(),
    ): SgwSnapshotMatchResult {
        if (snapshots.isEmpty() || storeItems.isEmpty()) return SgwSnapshotMatchResult()

        val installedSnapshotByItemKey = LinkedHashMap<String, LocalRomSnapshot>()
        val installedRecordByItemKey = LinkedHashMap<String, SgwInstalledRecord>()
        val updatesByItemKey = LinkedHashMap<String, SgwGameUpdateInfo>()
        val updatesByRomUri = LinkedHashMap<String, SgwGameUpdateInfo>()
        val upToDateTargets = HashSet<RemoteTargetKey>()
        val pendingUpdatesByTarget = LinkedHashMap<RemoteTargetKey, MutableList<PendingSaturnUpdate>>()

        val trackedByUri = trackedAll.associateBy { it.romUri }
        val trackedByFileName = trackedAll.associateBy { it.fileName.lowercase() }

        for (snap in snapshots) {
            val uriStr = snap.uriString
            val tracked = trackedByUri[uriStr]
                ?: trackedByFileName[snap.fileName.lowercase()]
            val localRegions = extractLocalRomRegions(snap)
            val localIsRus = tracked?.isRussian
                ?: (snap.isTranslatedRus || SgwVersionComparator.hasRussianHint(snap.fileName, snap.name))
            val localExplicitTranslator = extractLocalTranslatorNorm(snap, tracked)
            val hasSgwStormModSig = SgwVersionComparator.hasSgwStormModSignature(snap.fileName, snap.name)
            val hasExplicitNonStormTracker = tracked != null &&
                tracked.isRussian &&
                !tracked.isStormTeam &&
                tracked.translator.isNotBlank() &&
                !SgwVersionComparator.hasStormTeamHint(tracked.translator)
            val hasExplicitThirdParty = localExplicitTranslator.isNotEmpty() && localExplicitTranslator != "storm team"
            val inferredUnbrandedStormTeam = localIsRus &&
                !hasExplicitNonStormTracker &&
                !hasExplicitThirdParty &&
                hasSgwStormModSig

            val localIsStormTeamBase = localIsRus && (
                tracked?.isStormTeam == true ||
                    SgwVersionComparator.hasStormTeamHint(snap.fileName, snap.name, tracked?.translator) ||
                    inferredUnbrandedStormTeam
                )
            val baseLocalVer = SgwVersionComparator.cleanVersionString(tracked?.installedVersion)
                .ifEmpty { SgwVersionComparator.extractVersionFromFileName(snap.fileName) }
            val baseLocalBuild = tracked?.installedTranslationBuild?.takeIf { it > 0 }
                ?: SgwVersionComparator.extractBuildNumber(snap.fileName)

            val localHexSerial = normalizeSerial(
                SgwVersionComparator.extractEightHexSerial(snap.fileName, snap.name, snap.retroAchievementsHash),
            )
            val localRawSerial = normalizeSerial(snap.productId.ifBlank { snap.gameCode })
            val localCodeName = normalizeSerial(
                SgwVersionComparator.extractSaturnCodeName(snap.fileName, snap.name, snap.productId),
            )
            val localEdition = SgwVersionComparator.extractEditionQualifier(snap.fileName, snap.name)
            val localFileSize = tracked?.fileSizeBytes?.takeIf { it > 0L } ?: snap.fileSizeBytes

            val compatibleItems = storeItems.filter { item ->
                isRomTitleOrIdCompatible(
                    snap = snap,
                    tracked = tracked,
                    localHexSerial = localHexSerial,
                    localRawSerial = localRawSerial,
                    localEdition = localEdition,
                    item = item,
                )
            }
            if (compatibleItems.isEmpty()) continue

            var bestInstalledItem: SgwStoreItem? = null
            var bestInstalledScore = Int.MIN_VALUE
            var bestUpdateInfo: SgwGameUpdateInfo? = null
            var bestUpdateScore = Int.MIN_VALUE

            for (item in compatibleItems) {
                val itemRegions = SgwVersionComparator.extractCanonicalRegions(item.regions, "${item.title} ${item.rawTitle}")
                val regionCompat = regionCompatibility(localRegions, itemRegions)
                val idMatch = tracked != null && tracked.gameId > 0 && tracked.gameId == item.gameId

                val itemHexSerial = normalizeSerial(
                    SgwVersionComparator.extractEightHexSerial(item.serialId, item.rawTitle),
                )
                val itemRawSerial = normalizeSerial(item.serialId)
                val serialMatch = (localHexSerial.length == 8 && itemHexSerial == localHexSerial) ||
                    (localRawSerial.length >= 5 && itemRawSerial == localRawSerial)
                val itemCodeName = normalizeSerial(
                    item.codeName.ifBlank { SgwVersionComparator.extractSaturnCodeName(item.rawTitle) },
                )
                val codeNameMatch = localCodeName.length >= 4 && itemCodeName == localCodeName

                val latestTr = item.latestTranslation
                val matchedRelease = if (localFileSize > 0L) {
                    item.translations.firstOrNull { it.fileSizeBytes > 0L && it.fileSizeBytes == localFileSize }
                } else {
                    null
                }
                val sha1MatchesLatest = snap.chdSha1.isNotEmpty() && (
                    (item.chdSha1.isNotEmpty() && item.chdSha1.equals(snap.chdSha1, ignoreCase = true)) ||
                        (latestTr?.game?.chdSha1?.isNotEmpty() == true && latestTr.game.chdSha1.equals(snap.chdSha1, ignoreCase = true))
                    )
                val sizeMatchesLatest = sha1MatchesLatest || (localFileSize > 0L && (
                    (latestTr != null && latestTr.fileSizeBytes > 0L && latestTr.fileSizeBytes == localFileSize) ||
                        (item.fileSizeBytes > 0L && item.fileSizeBytes == localFileSize)
                    ))

                val legacyTrackedStormTeam = idMatch &&
                    tracked != null &&
                    tracked.isRussian &&
                    tracked.translator.isBlank() &&
                    localExplicitTranslator.isEmpty() &&
                    item.isStormTeam
                val matchedReleaseIsStorm = matchedRelease != null &&
                    (matchedRelease.author.contains("STORM", ignoreCase = true) || item.isStormTeam)
                val localIsStormTeam = localIsStormTeamBase || legacyTrackedStormTeam || matchedReleaseIsStorm

                // STRICT BRANCH ISOLATION:
                // Original <-> Original ONLY; STORM TEAM RUS <-> STORM TEAM RUS ONLY; Other RUS <-> Other RUS ONLY.
                if (!isBranchCompatible(localIsRus, localIsStormTeam, localExplicitTranslator, item)) {
                    continue
                }

                val effectiveLocalVer = if (matchedRelease != null && matchedRelease.version.isNotBlank()) {
                    SgwVersionComparator.cleanVersionString(matchedRelease.version)
                } else {
                    baseLocalVer
                }
                val effectiveLocalBuild = if (matchedRelease != null && matchedRelease.internalBuild > 0) {
                    matchedRelease.internalBuild
                } else {
                    baseLocalBuild
                }

                val remoteVer = resolveComparableRemoteVersion(item, localIsRus)

                val updateCandidate = evaluateUpdateForEdition(
                    snap = snap,
                    item = item,
                    tracked = tracked,
                    idMatch = idMatch,
                    regionCompat = regionCompat,
                    localIsRus = localIsRus,
                    localIsStormTeam = localIsStormTeam,
                    localVer = effectiveLocalVer,
                    localBuild = effectiveLocalBuild,
                    sizeMatchesLatest = sizeMatchesLatest,
                    matchedOldRelease = matchedRelease?.takeIf { latestTr != null && isOlderThanLatest(it, latestTr) },
                )
                if (updateCandidate != null) {
                    val hasDownloadableSource = (latestTr != null && (latestTr.fileUrl.isNotBlank() || latestTr.id > 0)) ||
                        item.catalogGame?.variants?.isNotEmpty() == true
                    var uScore = if (hasDownloadableSource) 600 else 0
                    if (idMatch) uScore += 500
                    if (serialMatch) uScore += 300
                    if (codeNameMatch) uScore += 80
                    if (matchedRelease != null) uScore += 220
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

                if (!idMatch && regionCompat < 0) continue

                if (!sizeMatchesLatest && !idMatch) {
                    if (effectiveLocalVer.isNotEmpty() && remoteVer.isNotEmpty()) {
                        val cmp = SgwVersionComparator.compareVersions(remoteVer, effectiveLocalVer)
                        if (cmp != 0) continue
                    } else if (effectiveLocalVer.isEmpty() && remoteVer.isNotEmpty() &&
                        SgwVersionComparator.compareVersions(remoteVer, "1.0") != 0
                    ) {
                        continue
                    }
                }

                var iScore = 0
                if (idMatch) iScore += 1000
                if (tracked != null && tracked.translationReleaseId > 0 &&
                    item.translations.any { it.id == tracked.translationReleaseId }
                ) {
                    iScore += 400
                }
                if (serialMatch) iScore += 300
                if (codeNameMatch) iScore += 80
                if (effectiveLocalVer.isNotEmpty() && remoteVer.isNotEmpty() &&
                    SgwVersionComparator.compareVersions(remoteVer, effectiveLocalVer) == 0
                ) {
                    iScore += 250
                }
                if (sha1MatchesLatest) iScore += 500
                if (sizeMatchesLatest) iScore += 350
                iScore += regionCompat * 120
                if (item.isStormTeam && localIsStormTeam) iScore += 80

                if (iScore > bestInstalledScore) {
                    bestInstalledScore = iScore
                    bestInstalledItem = item
                }
            }

            if (bestInstalledItem != null) {
                installedSnapshotByItemKey.putIfAbsent(bestInstalledItem.key, snap)
                if (tracked != null) {
                    installedRecordByItemKey.putIfAbsent(bestInstalledItem.key, tracked)
                }
                upToDateTargets.add(remoteTargetKey(bestInstalledItem))
            }

            if (bestUpdateInfo != null) {
                val targetKey = remoteTargetKey(bestUpdateInfo.storeItem)
                val trackedIdMatch = tracked != null && tracked.gameId > 0 && tracked.gameId == bestUpdateInfo.storeItem.gameId
                pendingUpdatesByTarget.getOrPut(targetKey) { ArrayList(2) }
                    .add(PendingSaturnUpdate(bestUpdateInfo, bestUpdateScore, trackedIdMatch))
            }
        }

        for ((targetKey, candidates) in pendingUpdatesByTarget) {
            if (targetKey in upToDateTargets) continue
            val chosen = candidates.maxWithOrNull { a, b ->
                val idCmp = a.trackedIdMatch.compareTo(b.trackedIdMatch)
                if (idCmp != 0) return@maxWithOrNull idCmp
                val scoreCmp = a.score.compareTo(b.score)
                if (scoreCmp != 0) return@maxWithOrNull scoreCmp
                SgwVersionComparator.compareVersions(a.info.currentVersion, b.info.currentVersion)
            }?.info ?: continue
            installedSnapshotByItemKey.remove(chosen.storeItem.key)
            updatesByItemKey[chosen.storeItem.key] = chosen
            updatesByRomUri[chosen.romUri] = chosen
        }

        return SgwSnapshotMatchResult(
            installedSnapshotByItemKey = installedSnapshotByItemKey,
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

        if (!localIsRus) {
            return !itemIsRus && !itemIsStormTeam
        }
        if (!itemIsRus) {
            return false
        }
        if (localIsStormTeam != itemIsStormTeam) {
            return false
        }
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

    private fun extractLocalTranslatorNorm(snap: LocalRomSnapshot, tracked: SgwInstalledRecord?): String {
        val fromTracked = SgwVersionComparator.normalizeTranslatorName(tracked?.translator)
        if (fromTracked.isNotEmpty()) return fromTracked

        val combined = SgwVersionComparator.normalizeTranslatorName("${snap.fileName} ${snap.name}")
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

    private fun isOlderThanLatest(candidate: SgwTranslationRelease, latest: SgwTranslationRelease): Boolean {
        if (candidate.id > 0 && candidate.id == latest.id) return false
        if (latest.isCurrent && !candidate.isCurrent) return true
        val verCmp = SgwVersionComparator.compareVersions(latest.version, candidate.version)
        if (verCmp > 0) return true
        if (verCmp < 0) return false
        if (latest.internalBuild > 0 && candidate.internalBuild > 0 && latest.internalBuild > candidate.internalBuild) {
            return true
        }
        return latest.id > candidate.id && candidate.id > 0
    }

    private fun evaluateUpdateForEdition(
        snap: LocalRomSnapshot,
        item: SgwStoreItem,
        tracked: SgwInstalledRecord?,
        idMatch: Boolean,
        regionCompat: Int,
        localIsRus: Boolean,
        localIsStormTeam: Boolean,
        localVer: String,
        localBuild: Int,
        sizeMatchesLatest: Boolean,
        matchedOldRelease: SgwTranslationRelease?,
    ): SgwGameUpdateInfo? {
        if (!idMatch && regionCompat < 0) return null

        val choices = buildDownloadChoices(item)
        if (choices.isEmpty()) return null

        val latestTr = item.latestTranslation
        val hasBrokenEmptyCatalog = item.catalogGame?.variantsExplicitlyEmpty == true &&
            (latestTr == null || (latestTr.fileUrl.isBlank() && latestTr.id <= 0)) &&
            item.catalogGame.variants.isEmpty()
        if (hasBrokenEmptyCatalog) return null
        val remoteTrVer = SgwVersionComparator.cleanVersionString(item.effectiveTranslationVersion)
        val catalogVer = SgwVersionComparator.cleanVersionString(item.version)

        // Case 1: Russian translation ROM -> newer translation in the EXACT same translator branch
        if (localIsRus && item.hasRussian) {
            val itemIsStorm = item.isStormTeam || SgwVersionComparator.hasStormTeamHint(item.effectiveTranslator)
            if (localIsStormTeam != itemIsStorm) return null

            if (sizeMatchesLatest) return null

            val remoteEffectiveTr = remoteTrVer
            val newerByMatchedOldRel = matchedOldRelease != null
            val newerByBuild = latestTr != null && latestTr.internalBuild > 0 && localBuild > 0 &&
                latestTr.internalBuild > localBuild
            val newerByVer = remoteEffectiveTr.isNotEmpty() &&
                SgwVersionComparator.isRemoteNewer(localVer, remoteEffectiveTr)
            val newerByReleaseId = latestTr != null &&
                tracked != null && tracked.translationReleaseId > 0 &&
                latestTr.id > tracked.translationReleaseId &&
                (remoteEffectiveTr.isEmpty() || SgwVersionComparator.compareVersions(remoteEffectiveTr, localVer) >= 0)

            if (newerByMatchedOldRel || newerByBuild || newerByVer || newerByReleaseId) {
                val displayLocal = localVer.ifEmpty { if (localBuild > 0) "build $localBuild" else "1.0" }
                val displayRemote = remoteEffectiveTr.ifEmpty { "build ${latestTr?.internalBuild ?: 1}" }
                return SgwGameUpdateInfo(
                    romUri = snap.uriString,
                    romName = snap.name,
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
            if (!sizeMatchesLatest && catalogVer.isNotEmpty() && SgwVersionComparator.isRemoteNewer(localVer, catalogVer)) {
                return SgwGameUpdateInfo(
                    romUri = snap.uriString,
                    romName = snap.name,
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
        } else {
            SgwVersionComparator.cleanVersionString(item.version)
        }
    }

    private fun isRomTitleOrIdCompatible(
        snap: LocalRomSnapshot,
        tracked: SgwInstalledRecord?,
        localHexSerial: String,
        localRawSerial: String,
        localEdition: String,
        item: SgwStoreItem,
    ): Boolean {
        if (tracked != null && tracked.gameId > 0 && tracked.gameId == item.gameId) return true

        val itemHexSerial = normalizeSerial(
            SgwVersionComparator.extractEightHexSerial(item.serialId, item.rawTitle),
        )
        val itemEdition = SgwVersionComparator.extractEditionQualifier(item.title, item.rawTitle)

        if (localHexSerial.length == 8 && itemHexSerial.length == 8) {
            if (localHexSerial != itemHexSerial) return false
            if (localEdition.isNotEmpty() && itemEdition.isNotEmpty() && localEdition != itemEdition) return false
            return true
        }

        val itemRawSerial = normalizeSerial(item.serialId)
        if (localRawSerial.length >= 5 && itemRawSerial == localRawSerial) {
            if (localEdition.isNotEmpty() && itemEdition.isNotEmpty() && localEdition != itemEdition) return false
            return true
        }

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
        if (!SgwVersionComparator.titlesMatch(snap.name, snap.fileName, item.title, altTitles)) {
            return false
        }
        if ((localEdition.isNotEmpty() || itemEdition.isNotEmpty()) && localEdition != itemEdition) {
            return false
        }
        return true
    }

    private fun extractLocalRomRegions(snap: LocalRomSnapshot): Set<String> {
        val result = LinkedHashSet<String>()
        result.addAll(SgwVersionComparator.extractCanonicalRegions(emptyList(), "${snap.fileName} ${snap.name}"))
        val rc = snap.regionCode.trim().uppercase()
        if (rc.isNotEmpty()) {
            SgwVersionComparator.canonicalRegion(rc)?.let { result.add(it) }
            if (result.isEmpty()) {
                for (ch in rc) {
                    when (ch) {
                        'U' -> result.add("USA")
                        'E', 'L' -> result.add("EUR")
                        'J' -> result.add("JPN")
                        'K' -> result.add("KOR")
                        'T', 'A' -> result.add("TWN")
                    }
                }
            }
        }
        if (result.isEmpty()) {
            when (snap.region) {
                SaturnRegion.NORTH_AMERICA -> result.add("USA")
                SaturnRegion.EUROPE -> result.add("EUR")
                SaturnRegion.JAPAN -> result.add("JPN")
                SaturnRegion.TAIWAN_KOREA -> {
                    result.add("KOR")
                    result.add("TWN")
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

    private fun resolveSafFileSize(context: Context, rom: Rom): Long {
        val key = rom.uri.toString()
        cachedUriFileSizes[key]?.let { return it }
        val fileLen = if (rom.uri.scheme == "file") {
            rom.uri.path?.let(::File)?.takeIf { it.isFile }?.length()
        } else {
            null
        }
        val resolved = fileLen?.takeIf { it > 0L }
            ?: runCatching {
                context.contentResolver.query(rom.uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !c.isNull(idx)) c.getLong(idx) else null
                    } else {
                        null
                    }
                }
            }.getOrNull()?.takeIf { it > 0L }
            ?: runCatching {
                DocumentFile.fromSingleUri(context, rom.uri)?.length()?.takeIf { it > 0L }
            }.getOrNull()
            ?: 0L
        if (resolved > 0L) {
            cachedUriFileSizes[key] = resolved
        }
        return resolved
    }

    /**
     * Builds downloadable source choices for [item].
     *
     * Merged STORM GAMES WORLD entries carry both a catalog game file and the matching translation
     * release pointing to the same translated Saturn image. Collapse those into a single choice so
     * one tap on Download starts immediately (like STORM DS), while keeping multiple choices only
     * when distinct non-identical downloads exist.
     */
    fun buildDownloadChoices(item: SgwStoreItem): List<SgwDownloadSourceChoice> {
        val cat = item.catalogGame?.takeIf { it.fileExists || it.hasFile }
        val activeTranslations = item.translations
            .filter { !it.isDeleted && (it.fileUrl.isNotBlank() || it.id > 0) }
            .distinctBy { tr ->
                val cleanVer = SgwVersionComparator.cleanVersionString(tr.version).ifEmpty {
                    SgwVersionComparator.cleanVersionString(tr.gameVersion)
                }
                val authorKey = tr.author.trim().lowercase(Locale.ROOT)
                val hashKey = tr.game?.chdSha1?.takeIf { it.isNotBlank() }
                    ?: tr.game?.md5?.takeIf { it.isNotBlank() }
                    ?: if (tr.fileSizeBytes <= 0L) "id_${tr.id}" else ""
                "${authorKey}_${cleanVer}_${tr.fileSizeBytes}_${hashKey}"
            }
        val tr = item.latestTranslation?.takeIf { it.fileUrl.isNotBlank() || it.id > 0 }
            ?: activeTranslations.firstOrNull()

        if (tr != null && cat != null) {
            val catAlreadyRussian = cat.isStormTeam ||
                !cat.translator.isNullOrBlank() ||
                !cat.translationVersion.isNullOrBlank() ||
                cat.textLangs.any { it.contains("RUS", ignoreCase = true) || it.contains("РУС", ignoreCase = true) } ||
                cat.modNames.any { it.contains("RUS", ignoreCase = true) }
            val sameByteSize = tr.fileSizeBytes > 0L && cat.fileSizeBytes > 0L &&
                kotlin.math.abs(tr.fileSizeBytes - cat.fileSizeBytes) <= 4096L
            val sameSizeLabel = tr.fileSize.isNotBlank() &&
                tr.fileSize.equals(cat.size.orEmpty(), ignoreCase = true)
            val missingSizeSameGame = activeTranslations.size <= 1 &&
                (tr.fileSizeBytes <= 0L || cat.fileSizeBytes <= 0L) &&
                (tr.gameId <= 0 || tr.gameId == cat.id)

            if (catAlreadyRussian || sameByteSize || sameSizeLabel || missingSizeSameGame) {
                val ver = SgwVersionComparator.cleanVersionString(tr.version).ifEmpty {
                    SgwVersionComparator.cleanVersionString(tr.gameVersion)
                        .ifEmpty { SgwVersionComparator.cleanVersionString(cat.version) }
                }
                return listOf(
                    SgwDownloadSourceChoice(
                        id = "tr_${tr.id}_cat_${cat.id}",
                        label = buildString {
                            append("STORM GAMES WORLD - ")
                            append(
                                when {
                                    tr.author.isNotBlank() -> tr.author
                                    tr.translationType.isNotBlank() -> tr.translationType
                                    else -> item.platformName
                                },
                            )
                            if (ver.isNotBlank()) append(" (").append(ver).append(")")
                        },
                        version = ver,
                        sizeLabel = tr.fileSize.ifBlank { cat.size.orEmpty() },
                        translationRelease = tr,
                        isCatalogDownload = true,
                    ),
                )
            }
        }

        val list = mutableListOf<SgwDownloadSourceChoice>()
        val sourceTranslations = if (activeTranslations.isNotEmpty()) activeTranslations else listOfNotNull(tr)
        for (rel in sourceTranslations) {
            val ver = SgwVersionComparator.cleanVersionString(rel.version).ifEmpty {
                SgwVersionComparator.cleanVersionString(rel.gameVersion)
            }
            list.add(
                SgwDownloadSourceChoice(
                    id = "tr_${rel.id}",
                    label = buildString {
                        append("STORM GAMES WORLD - ")
                        append(if (rel.author.isNotBlank()) rel.author else if (rel.translationType.isNotBlank()) rel.translationType else "RUS")
                        if (ver.isNotBlank()) append(" (").append(ver).append(")")
                    },
                    version = ver,
                    sizeLabel = rel.fileSize,
                    translationRelease = rel,
                    isCatalogDownload = false,
                ),
            )
        }
        if (cat != null) {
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
