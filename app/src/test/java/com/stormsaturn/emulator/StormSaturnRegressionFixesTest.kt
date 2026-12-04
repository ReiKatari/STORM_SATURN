package com.stormsaturn.emulator

import com.stormsaturn.emulator.common.romprocessors.SaturnRomFileProcessor
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.impl.AndroidRetroAchievementsRepository
import com.stormsaturn.emulator.impl.FileSystemRomsRepository
import com.stormsaturn.emulator.sgw.SgwCatalogGame
import com.stormsaturn.emulator.sgw.SgwGameUpdateChecker
import com.stormsaturn.emulator.sgw.SgwStoreItem
import com.stormsaturn.emulator.sgw.SgwTranslationRelease
import com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StormSaturnRegressionFixesTest {

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("app/$relativePath"))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun `buildDownloadChoices collapses merged catalog and STORM TEAM release into single 1-tap choice`() {
        val sizeBytes = 352_867_328L
        val item = SgwStoreItem(
            key = "game_3498",
            gameId = 3498,
            title = "Albert Odyssey: Legend of Eldean",
            rawTitle = "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB)",
            version = "1.0",
            sizeLabel = "336,52 МБ",
            fileSizeBytes = sizeBytes,
            regions = listOf("JPN", "RUS"),
            textLangs = listOf("RUS"),
            catalogGame = SgwCatalogGame(
                id = 3498,
                title = "Albert Odyssey: Legend of Eldean",
                version = "1.0",
                size = "336,52 МБ",
                fileSizeBytes = sizeBytes,
                fileExists = true,
                hasFile = true,
                textLangs = listOf("RUS"),
                isStormTeam = true,
            ),
            translations = listOf(
                SgwTranslationRelease(
                    id = 2001,
                    gameId = 3498,
                    version = "1.7",
                    author = "STORM TEAM",
                    fileSize = "336,52 МБ",
                    fileSizeBytes = sizeBytes,
                    isCurrent = true,
                ),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.7",
            isStormTeam = true,
        )

        val choices = SgwGameUpdateChecker.buildDownloadChoices(item)
        assertEquals("Merged catalog+translation must download in 1 tap", 1, choices.size)
        val single = choices.first()
        assertNotNull(single.translationRelease)
        assertTrue(single.isCatalogDownload)
        assertEquals("1.7", single.version)
    }

    @Test
    fun `buildDownloadChoices preserves separate choices when untranslated catalog has distinct translation file`() {
        val item = SgwStoreItem(
            key = "game_4000",
            gameId = 4000,
            title = "Panzer Dragoon",
            rawTitle = "Panzer Dragoon (1995) [US] [ENG]",
            version = "1.0",
            regions = listOf("USA"),
            textLangs = listOf("ENG"),
            catalogGame = SgwCatalogGame(
                id = 4000,
                title = "Panzer Dragoon",
                version = "1.0",
                size = "350,00 МБ",
                fileSizeBytes = 367_001_600L,
                fileExists = true,
                hasFile = true,
                textLangs = listOf("ENG"),
                isStormTeam = false,
            ),
            translations = listOf(
                SgwTranslationRelease(
                    id = 2002,
                    gameId = 4000,
                    version = "1.2",
                    author = "FanTeam",
                    fileSize = "380,00 МБ",
                    fileSizeBytes = 398_458_880L,
                    isCurrent = true,
                ),
            ),
            isTranslationRus = false,
            isStormTeam = false,
        )

        val choices = SgwGameUpdateChecker.buildDownloadChoices(item)
        assertEquals(2, choices.size)
        assertNotNull(choices[0].translationRelease)
        assertTrue(choices[1].isCatalogDownload)
    }

    @Test
    fun `canonicalStorageKey unifies file URIs, sdcard paths, and SAF document URIs`() {
        val fileUri = "file:///storage/emulated/0/GAMES/Saturn/Albert%20Odyssey%20(1996).chd"
        val sdcardUri = "file:///sdcard/GAMES/Saturn/Albert%20Odyssey%20(1996).chd"
        val safTreeDocUri = "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FSaturn/document/primary%3AGAMES%2FSaturn%2FAlbert%20Odyssey%20(1996).chd"
        val safParentTreeDocUri = "content://com.android.externalstorage.documents/tree/primary%3AGAMES/document/primary%3AGAMES%2FSaturn%2FAlbert%20Odyssey%20(1996).chd"

        val expected = "primary:games/saturn/albert odyssey (1996).chd"
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(fileUri))
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(sdcardUri))
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(safTreeDocUri))
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(safParentTreeDocUri))
    }

    @Test
    fun `BoxArtRepository extracts clean title candidates, serial, and 8-hex CRC for Saturn mods`() {
        val fileName = "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB) (1G+1M).chd"
        val candidates = BoxArtRepository.extractTitleCandidates(null, fileName, "Albert Odyssey")
        assertTrue(candidates.any { it.equals("Albert Odyssey - Legend of Eldean", ignoreCase = true) })
        assertEquals("albert odyssey legend of eldean", BoxArtRepository.normalizeTitle("Albert Odyssey - Legend of Eldean"))
        assertEquals("albert odyssey legend of eldean", BoxArtRepository.normalizeTitle("Albert Odyssey: Legend of Eldean"))

        val (serial, crc) = BoxArtRepository.extractSaturnSerialAndCrc("", fileName, "")
        assertEquals("T1507G", serial)
        assertEquals("7ED6FDEB", crc)
    }

    @Test
    fun `SaturnRomFileProcessor extracts productId and region fallback from filename`() {
        val fnJp = "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB).chd"
        assertEquals("T-1507G", SaturnRomFileProcessor.extractProductIdFromText(fnJp))
        assertEquals("JPN" to SaturnRegion.JAPAN, SaturnRomFileProcessor.extractRegionFromText(fnJp))

        val fnUs = "Panzer Dragoon II Zwei (1996) [US] (MK-81305).chd"
        assertEquals("MK-81305", SaturnRomFileProcessor.extractProductIdFromText(fnUs))
        assertEquals("USA" to SaturnRegion.NORTH_AMERICA, SaturnRomFileProcessor.extractRegionFromText(fnUs))
    }

    @Test
    fun `pref_system and pref_general have zero unsafe percent summary patterns`() {
        val androidNs = "http://schemas.android.com/apk/res/android"
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        for (rel in listOf("src/main/res/xml/pref_system.xml", "src/main/res/xml/pref_general.xml")) {
            val xmlFile = resolveAppFile(rel)
            val doc = dbf.newDocumentBuilder().parse(xmlFile)
            val allNodes = doc.getElementsByTagName("*")
            for (i in 0 until allNodes.length) {
                val el = allNodes.item(i) as? org.w3c.dom.Element ?: continue
                val summary = el.getAttributeNS(androidNs, "summary")
                val key = el.getAttributeNS(androidNs, "key")
                assertFalse(
                    "$rel [$key] must not use literal android:summary=\"%s\"",
                    summary == "%s",
                )
            }
        }
    }

    @Test
    fun `SgwStoreScreen uses STORM DS AlertDialog instead of SettingsDialogScaffold`() {
        val screenFile = resolveAppFile("src/main/java/com/stormsaturn/emulator/sgw/SgwStoreScreen.kt")
        val content = screenFile.readText(Charsets.UTF_8)
        assertFalse("SgwStoreScreen must not use SettingsDialogScaffold", content.contains("SettingsDialogScaffold"))
        assertTrue("SgwStoreScreen must use Material AlertDialog", content.contains("AlertDialog("))
    }

    @Test
    fun `RA title fallback matches Albert Odyssey mod filename to Saturn RA game 14519`() {
        val sampleGamesList = mapOf(
            14519L to "Albert Odyssey: Legend of Eldean",
            25898L to "Dungeon Master Nexus",
            14520L to "Panzer Dragoon II Zwei",
        )
        val candidates = BoxArtRepository.extractTitleCandidates(
            null,
            "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB) (1G+1M).chd",
            "ALBERT ODYSSEY GAIDEN",
        )
        assertEquals(
            14519L,
            AndroidRetroAchievementsRepository.matchRaGameIdByTitles(candidates, sampleGamesList),
        )
        assertEquals(
            null,
            AndroidRetroAchievementsRepository.matchRaGameIdByTitles(listOf("Completely Unrelated Game"), sampleGamesList),
        )
    }
}
