package com.stormsaturn.emulator.domain.model.rom

import com.stormsaturn.emulator.domain.model.RomModFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomModTagExtractorTest {

    @Test
    fun `extracts standard and reversed MOD tags with version stripping and M spacing for Saturn images`() {
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags(
                "Albert Odyssey - Legend of Eldean (1997) [US] [MOD - M. RUS] (1.0 - T-12705H - A98B9873) (1G+1M).chd",
            ),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags(
                "Shining Force III - Scenario 1 (1997) [JP] [MOD - M. RUS] (1.0 - MK-SHFO - 67C9964D) (1G+1M).chd",
            ),
        )
        assertEquals(
            listOf("MOD - RUS"),
            RomModTagExtractor.extractModTags("Panzer Dragoon Saga [EU] [MOD - RUS 1.4].cue"),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Grandia [MOD - M. RUS v1.4].chd"),
        )
        assertEquals(
            listOf("MOD - RUS"),
            RomModTagExtractor.extractModTags("Policenauts [JP] [RUS - MOD].iso"),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Lunar [M. RUS - MOD].m3u"),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Radiant Silvergun [MOD-M.RUS].7z"),
        )
        assertEquals(
            listOf("MOD - RUS"),
            RomModTagExtractor.extractModTags("Sega Rally [MOD \u2014 RUS].chd"),
        )
    }

    @Test
    fun `preserves non-version tokens and mixed-case labels in other MOD tags`() {
        assertEquals(
            listOf("MOD - Widescreen 16:9"),
            RomModTagExtractor.extractModTags("NiGHTS into Dreams (USA) [MOD - Widescreen 16:9].chd"),
        )
        assertEquals(
            listOf("MOD - 60FPS"),
            RomModTagExtractor.extractModTags("Daytona USA (USA) [MOD - 60FPS].chd"),
        )
        assertEquals(
            listOf("MOD - D-Pad Controls"),
            RomModTagExtractor.extractModTags("Panzer Dragoon II Zwei (USA) [MOD - D-Pad Controls].chd"),
        )
        assertEquals(
            listOf("MOD - UNDUB"),
            RomModTagExtractor.extractModTags("Magic Knight Rayearth (USA) (MOD - UNDUB).chd"),
        )
        assertEquals(
            listOf("MOD"),
            RomModTagExtractor.extractModTags("Burning Rangers [MOD].chd"),
        )
    }

    @Test
    fun `extracts multiple distinct tags and deduplicates case-insensitively`() {
        val tags = RomModTagExtractor.extractModTags(
            "Shining Wisdom (1996) [EU] [MOD - M. RUS] [MOD - 60FPS].chd",
            "Shining Wisdom [MOD - m. rus]",
        )
        assertEquals(listOf("MOD - M. RUS", "MOD - 60FPS"), tags)
    }

    @Test
    fun `never produces false positives on normal titles or Modern words`() {
        assertTrue(RomModTagExtractor.extractModTags("Albert Odyssey [US] [ENG] (1.0 - T-12705H - A98B9873) (1G).chd").isEmpty())
        assertTrue(RomModTagExtractor.extractModTags("Modern Strike Saturn (USA).chd").isEmpty())
        assertTrue(RomModTagExtractor.extractModTags("Racing Game (Modern Mode) (USA).iso").isEmpty())
        assertTrue(RomModTagExtractor.extractModTags("ModNation Test (USA) (1.0).chd").isEmpty())
    }

    @Test
    fun `detects Russian MOD tags accurately`() {
        assertTrue(RomModTagExtractor.isRussianModTag("MOD - M. RUS"))
        assertTrue(RomModTagExtractor.isRussianModTag("MOD - RUS"))
        assertTrue(RomModTagExtractor.isRussianModTag("MOD - RU TEXT"))
        assertFalse(RomModTagExtractor.isRussianModTag("MOD - 60FPS"))
        assertFalse(RomModTagExtractor.isRussianModTag("MOD - Widescreen 16:9"))
        assertFalse(RomModTagExtractor.isRussianModTag("MOD"))
    }

    @Test
    fun `sorts MOD filter options prioritizing M RUS then RUS then other RUS then other MODs`() {
        val sorted = RomModTagExtractor.sortModFilterOptions(
            mapOf(
                "MOD - 60FPS" to 10,
                "MOD - UNDUB" to 2,
                "MOD - RUS" to 3,
                "MOD - M. RUS" to 1,
                "MOD - RU VOICE" to 4,
            ),
        )
        assertEquals(
            listOf(
                "MOD - M. RUS",
                "MOD - RUS",
                "MOD - RU VOICE",
                "MOD - 60FPS",
                "MOD - UNDUB",
            ),
            sorted.map { it.tag },
        )
    }

    @Test
    fun `matches NONE ANY_MOD and SPECIFIC filters case-insensitively`() {
        val modTags = listOf("MOD - M. RUS", "MOD - 60FPS")
        val emptyTags = emptyList<String>()

        assertTrue(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.NONE))
        assertTrue(RomModTagExtractor.matchesModFilter(emptyTags, RomModFilter.NONE))

        assertTrue(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.ANY_MOD))
        assertFalse(RomModTagExtractor.matchesModFilter(emptyTags, RomModFilter.ANY_MOD))

        assertTrue(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.SPECIFIC("MOD - m. rus")))
        assertFalse(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.SPECIFIC("MOD - RUS")))
        assertFalse(RomModTagExtractor.matchesModFilter(emptyTags, RomModFilter.SPECIFIC("MOD - M. RUS")))
    }

    @Test
    fun `primaryModTag prefers Russian MOD when multiple MOD tags exist`() {
        val tags = RomModTagExtractor.extractModTags("Game [MOD - 60FPS] [MOD - RUS].chd")
        assertEquals(listOf("MOD - 60FPS", "MOD - RUS"), tags)
        val primary = tags.firstOrNull { RomModTagExtractor.isRussianModTag(it) } ?: tags.firstOrNull()
        assertEquals("MOD - RUS", primary)
        assertNull(RomModTagExtractor.extractModTags("Clean Game (USA).chd").firstOrNull())
    }
}
