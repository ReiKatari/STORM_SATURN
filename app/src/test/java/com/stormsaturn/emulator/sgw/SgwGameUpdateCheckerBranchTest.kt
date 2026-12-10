package com.stormsaturn.emulator.sgw

import com.stormsaturn.emulator.domain.model.SaturnRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SgwGameUpdateCheckerBranchTest {

    private fun makeSnap(
        fileName: String,
        name: String = fileName.substringBeforeLast('.'),
        productId: String = "",
        region: SaturnRegion = SaturnRegion.AUTO,
        isTranslatedRus: Boolean = false,
        fileSizeBytes: Long = 0L,
    ): LocalRomSnapshot {
        return LocalRomSnapshot(
            uriString = "content://roms/$fileName",
            name = name,
            fileName = fileName,
            productId = productId,
            region = region,
            isTranslatedRus = isTranslatedRus,
            fileSizeBytes = fileSizeBytes,
        )
    }

    private fun buildLiveCatalogFixture(): List<SgwStoreItem> {
        val albertOrigUs = SgwStoreItem(
            key = "game_3495",
            gameId = 3495,
            title = "Albert Odyssey - Legend of Eldean",
            rawTitle = "Albert Odyssey - Legend of Eldean (1997) [US] [ENG] (1.0 - T-12705H - A98B9873) (1G)",
            version = "1.0",
            codeName = "T-12705H",
            serialId = "A98B9873",
            regions = listOf("US"),
            textLangs = listOf("ENG"),
            catalogGame = SgwCatalogGame(id = 3495, title = "Albert Odyssey - Legend of Eldean", version = "1.0", fileExists = true),
            isTranslationRus = false,
            isStormTeam = false,
        )
        val albertRusUs = SgwStoreItem(
            key = "game_3496",
            gameId = 3496,
            title = "Albert Odyssey - Legend of Eldean",
            rawTitle = "Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M)",
            version = "1.0",
            codeName = "T-12705H",
            serialId = "A98B9873",
            regions = listOf("US"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 372598946L,
            catalogGame = SgwCatalogGame(id = 3496, title = "Albert Odyssey - Legend of Eldean", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1812, gameId = 3496, version = "1.5", internalBuild = 6, author = "STORM TEAM", fileSizeBytes = 372598946L, isCurrent = true),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.5",
            isStormTeam = true,
        )
        val albertOrigJp = SgwStoreItem(
            key = "game_3497",
            gameId = 3497,
            title = "Albert Odyssey - Legend of Eldean",
            rawTitle = "Albert Odyssey - Legend of Eldean (1996) [JP] [JPN] (1.0 - T-1507G - 7ED6FDEB) (1G)",
            version = "1.0",
            codeName = "T-1507G",
            serialId = "7ED6FDEB",
            regions = listOf("JP"),
            textLangs = listOf("JPN"),
            catalogGame = SgwCatalogGame(id = 3497, title = "Albert Odyssey - Legend of Eldean", version = "1.0", fileExists = true),
            isTranslationRus = false,
            isStormTeam = false,
        )

        val shiningWisdomEu = SgwStoreItem(
            key = "game_2161",
            gameId = 2161,
            title = "Shining Wisdom",
            rawTitle = "Shining Wisdom (1996) [EU] [MOD - M. RUS] (1.0 - MK-SHWI - 2AE7EB91) (1G+1M)",
            version = "1.0",
            codeName = "MK-SHWI",
            serialId = "2AE7EB91",
            regions = listOf("EU"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 36871721L,
            catalogGame = SgwCatalogGame(id = 2161, title = "Shining Wisdom", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1811, gameId = 2161, version = "1.6", internalBuild = 7, author = "STORM TEAM", fileSizeBytes = 36871721L, isCurrent = true),
                SgwTranslationRelease(id = 1534, gameId = 2161, version = "1.4", internalBuild = 5, author = "STORM TEAM", fileSizeBytes = 36871442L, isCurrent = false),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.6",
            isStormTeam = true,
        )
        val shiningWisdomUs = SgwStoreItem(
            key = "game_2159",
            gameId = 2159,
            title = "Shining Wisdom",
            rawTitle = "Shining Wisdom (1996) [US] [MOD - M. RUS] (1.0 - MK-SHWI - 2DCA9FCF) (1G+1M)",
            version = "1.0",
            codeName = "MK-SHWI",
            serialId = "2DCA9FCF",
            regions = listOf("US"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 37814488L,
            catalogGame = SgwCatalogGame(id = 2159, title = "Shining Wisdom", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1810, gameId = 2159, version = "1.6", internalBuild = 7, author = "STORM TEAM", fileSizeBytes = 37814488L, isCurrent = true),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.6",
            isStormTeam = true,
        )
        val shiningWisdomJp = SgwStoreItem(
            key = "game_1804",
            gameId = 1804,
            title = "Shining Wisdom",
            rawTitle = "Shining Wisdom (1995) [JP] [MOD - M. RUS] (1.0 - MK-SHWI - A381F4D2) (1G+1M)",
            version = "1.0",
            codeName = "MK-SHWI",
            serialId = "A381F4D2",
            regions = listOf("JP"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 35272757L,
            catalogGame = SgwCatalogGame(id = 1804, title = "Shining Wisdom", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1804, gameId = 1804, version = "2.5", internalBuild = 16, author = "STORM TEAM", fileSizeBytes = 35272757L, isCurrent = true),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "2.5",
            isStormTeam = true,
        )

        val sf3Us = SgwStoreItem(
            key = "game_2151",
            gameId = 2151,
            title = "Shining Force III",
            rawTitle = "Shining Force III (1998) [US] [MOD - M. RUS] (1.0 - MK-SHFO - 06AF0903) (1G+1M)",
            version = "1.0",
            codeName = "MK-SHFO",
            serialId = "06AF0903",
            regions = listOf("US"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 138671975L,
            catalogGame = SgwCatalogGame(id = 2151, title = "Shining Force III", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1790, gameId = 2151, version = "1.7", internalBuild = 13, author = "STORM TEAM", fileSizeBytes = 138671975L, isCurrent = true),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.7",
            isStormTeam = true,
        )
        val sf3Scenario1 = SgwStoreItem(
            key = "game_1805",
            gameId = 1805,
            title = "Shining Force III - Scenario 1 - Giant God of the Royal Capital",
            rawTitle = "Shining Force III - Scenario 1 - Giant God of the Royal Capital (1997) [JP] [MOD - M. RUS] (1.0 - MK-SHFO - 67C9964D) (1G+1M)",
            version = "1.0",
            codeName = "MK-SHFO",
            serialId = "67C9964D",
            regions = listOf("JP"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 138448482L,
            catalogGame = SgwCatalogGame(id = 1805, title = "Shining Force III - Scenario 1 - Giant God of the Royal Capital", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1805, gameId = 1805, version = "3.10", internalBuild = 31, author = "STORM TEAM", fileSizeBytes = 138448482L, isCurrent = true),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "3.10",
            isStormTeam = true,
        )
        val sf3Deluxe = SgwStoreItem(
            key = "game_2146",
            gameId = 2146,
            title = "Shining Force III",
            rawTitle = "Shining Force III [Collection Deluxe] (1997) [JP] [MOD - M. RUS] (1.0) (1G+1M)",
            version = "1.0",
            regions = listOf("JP"),
            textLangs = listOf("MOD - M. RUS"),
            fileSizeBytes = 140347344L,
            catalogGame = SgwCatalogGame(id = 2146, title = "Shining Force III", version = "1.0", fileExists = true),
            translations = listOf(
                SgwTranslationRelease(id = 1750, gameId = 2146, version = "1.1", internalBuild = 2, author = "STORM TEAM", fileSizeBytes = 140347344L, isCurrent = true),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.1",
            isStormTeam = true,
        )

        return listOf(
            albertOrigUs,
            albertRusUs,
            albertOrigJp,
            shiningWisdomEu,
            shiningWisdomUs,
            shiningWisdomJp,
            sf3Us,
            sf3Scenario1,
            sf3Deluxe,
        )
    }

    @Test
    fun `original 1_0 ROM matches only original US edition and never offers RUS 1_5 as update`() {
        val catalog = buildLiveCatalogFixture()
        val origRom = makeSnap(
            fileName = "Albert Odyssey - Legend of Eldean (1997) [US] [ENG] (1.0 - T-12705H - A98B9873) (1G).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = false,
        )

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(origRom), catalog)
        assertEquals(setOf("game_3495"), res.installedSnapshotByItemKey.keys)
        assertTrue(res.updatesByRomUri.isEmpty())
        assertTrue(res.updatesByItemKey.isEmpty())
    }

    @Test
    fun `untracked copied STORM TEAM v1_4 file is recognized by release size and offers exact 1_4 to 1_6 update`() {
        val catalog = buildLiveCatalogFixture()
        val oldEuRom = makeSnap(
            fileName = "Shining Wisdom (1996) [EU] [MOD - M. RUS] (1.0 - MK-SHWI - 2AE7EB91) (1G+1M).chd",
            productId = "MK-SHWI",
            region = SaturnRegion.EUROPE,
            isTranslatedRus = true,
            fileSizeBytes = 36871442L,
        )

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(oldEuRom), catalog)

        assertTrue(res.installedSnapshotByItemKey.isEmpty())
        val upd = res.updatesByItemKey["game_2161"]!!
        assertEquals("1.4", upd.currentVersion)
        assertEquals("1.6", upd.latestVersion)
        assertNull(res.updatesByItemKey["game_2159"])
        assertNull(res.updatesByItemKey["game_1804"])
    }

    @Test
    fun `untracked copied STORM TEAM current v1_6 file shows Installed ONLY on matching EU edition with zero false updates`() {
        val catalog = buildLiveCatalogFixture()
        val curEuRom = makeSnap(
            fileName = "Shining Wisdom (1996) [EU] [MOD - M. RUS] (1.0 - MK-SHWI - 2AE7EB91) (1G+1M).chd",
            productId = "MK-SHWI",
            region = SaturnRegion.EUROPE,
            isTranslatedRus = true,
            fileSizeBytes = 36871721L,
        )

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(curEuRom), catalog)

        assertEquals(setOf("game_2161"), res.installedSnapshotByItemKey.keys)
        assertTrue(res.updatesByRomUri.isEmpty())
    }

    @Test
    fun `untracked copied STORM TEAM file without matching release byte size detects 1_0 to 1_5 update via MOD M RUS signature`() {
        val catalog = buildLiveCatalogFixture()
        val oldAlbertRus = makeSnap(
            fileName = "Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = true,
            fileSizeBytes = 360000000L,
        )

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(oldAlbertRus), catalog)

        val upd = res.updatesByItemKey["game_3496"]!!
        assertEquals("1.0", upd.currentVersion)
        assertEquals("1.5", upd.latestVersion)
    }

    @Test
    fun `third-party RUS translation never updates to STORM TEAM`() {
        val catalog = buildLiveCatalogFixture()
        val rgrRom = makeSnap(
            fileName = "Albert Odyssey (US) [RUS] [RGR] (1.0).chd",
            isTranslatedRus = true,
        )

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(rgrRom), catalog)
        assertTrue(res.installedSnapshotByItemKey.isEmpty())
        assertTrue(res.updatesByRomUri.isEmpty())
    }

    @Test
    fun `Shining Force III Deluxe and Scenario 1 never cross-match by shared MK-SHFO or base title`() {
        val catalog = buildLiveCatalogFixture()
        val scenario1 = makeSnap(
            fileName = "Shining Force III - Scenario 1 (1997) [JP] [MOD - M. RUS] (1.0 - MK-SHFO - 67C9964D) (1G+1M).chd",
            productId = "MK-SHFO",
            region = SaturnRegion.JAPAN,
            isTranslatedRus = true,
            fileSizeBytes = 138448482L,
        )

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(scenario1), catalog)

        assertEquals(setOf("game_1805"), res.installedSnapshotByItemKey.keys)
        assertTrue(res.updatesByRomUri.isEmpty())
    }

    @Test
    fun `two duplicate local copies of same game produce only one update card`() {
        val catalog = buildLiveCatalogFixture()
        val copy1 = makeSnap(
            fileName = "folder1/Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = true,
            fileSizeBytes = 360000000L,
        ).copy(uriString = "content://roms/folder1/albert.chd")
        val copy2 = makeSnap(
            fileName = "folder2/Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = true,
            fileSizeBytes = 360000000L,
        ).copy(uriString = "content://roms/folder2/albert.chd")

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(copy1, copy2), catalog)
        assertEquals(1, res.updatesByRomUri.size)
        assertEquals(1, res.updatesByItemKey.size)
        assertEquals("game_3496", res.updatesByItemKey.keys.first())
    }

    @Test
    fun `one outdated copy and one up to date copy produce zero update cards and keep installed status`() {
        val catalog = buildLiveCatalogFixture()
        val oldCopy = makeSnap(
            fileName = "folder1/Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = true,
            fileSizeBytes = 360000000L,
        ).copy(uriString = "content://roms/folder1/albert_old.chd")
        val currentCopy = makeSnap(
            fileName = "folder2/Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = true,
            fileSizeBytes = 372598946L,
        ).copy(uriString = "content://roms/folder2/albert_cur.chd")

        val res = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(oldCopy, currentCopy), catalog)
        assertTrue(res.updatesByRomUri.isEmpty())
        assertTrue(res.updatesByItemKey.isEmpty())
        assertEquals(setOf("game_3496"), res.installedSnapshotByItemKey.keys)
    }

    @Test
    fun `removing local snapshot clears installed and update status`() {
        val catalog = buildLiveCatalogFixture()
        val currentCopy = makeSnap(
            fileName = "Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            productId = "T-12705H",
            region = SaturnRegion.NORTH_AMERICA,
            isTranslatedRus = true,
            fileSizeBytes = 372598946L,
        )

        val before = SgwGameUpdateChecker.matchSnapshotsToCatalog(listOf(currentCopy), catalog)
        assertEquals(setOf("game_3496"), before.installedSnapshotByItemKey.keys)

        val after = SgwGameUpdateChecker.matchSnapshotsToCatalog(emptyList(), catalog)
        assertTrue(after.installedSnapshotByItemKey.isEmpty())
        assertTrue(after.updatesByRomUri.isEmpty())
    }
}
