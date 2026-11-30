package com.stormsaturn.emulator.sgw

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SgwGameUpdateCheckerBranchTest {

    private fun originalItem(version: String = "1.1"): SgwStoreItem = SgwStoreItem(
        key = "game_100",
        gameId = 100,
        title = "Panzer Dragoon Saga",
        rawTitle = "Panzer Dragoon Saga (USA)",
        version = version,
        regions = listOf("USA"),
        isTranslationRus = false,
        translator = "",
        translationVersion = "",
        isStormTeam = false,
    )

    private fun stormTeamItem(version: String = "1.4"): SgwStoreItem = SgwStoreItem(
        key = "game_200",
        gameId = 200,
        title = "Panzer Dragoon Saga",
        rawTitle = "Panzer Dragoon Saga (USA) [RUS STORM TEAM]",
        version = "1.0",
        regions = listOf("USA"),
        isTranslationRus = true,
        translator = "STORM TEAM",
        translationVersion = version,
        isStormTeam = true,
    )

    private fun thirdPartyRusItem(translator: String = "RGR Studio", version: String = "1.2"): SgwStoreItem = SgwStoreItem(
        key = "game_300",
        gameId = 300,
        title = "Panzer Dragoon Saga",
        rawTitle = "Panzer Dragoon Saga (RUS) [$translator]",
        version = "1.0",
        regions = listOf("USA"),
        isTranslationRus = true,
        translator = translator,
        translationVersion = version,
        isStormTeam = false,
    )

    @Test
    fun originalRomNeverMatchesOrUpdatesToStormTeamTranslation() {
        assertFalse(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = false,
                localIsStormTeam = false,
                localExplicitTranslatorNorm = "",
                item = stormTeamItem("1.4"),
            ),
        )
    }

    @Test
    fun originalRomNeverMatchesOrUpdatesToThirdPartyTranslation() {
        assertFalse(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = false,
                localIsStormTeam = false,
                localExplicitTranslatorNorm = "",
                item = thirdPartyRusItem("RGR Studio", "1.2"),
            ),
        )
    }

    @Test
    fun originalRomMatchesOriginalUpdate() {
        assertTrue(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = false,
                localIsStormTeam = false,
                localExplicitTranslatorNorm = "",
                item = originalItem("1.1"),
            ),
        )
    }

    @Test
    fun stormTeamRomMatchesOnlyStormTeamUpdate() {
        assertTrue(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = true,
                localIsStormTeam = true,
                localExplicitTranslatorNorm = "storm team",
                item = stormTeamItem("1.5"),
            ),
        )
        assertFalse(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = true,
                localIsStormTeam = true,
                localExplicitTranslatorNorm = "storm team",
                item = originalItem("1.5"),
            ),
        )
        assertFalse(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = true,
                localIsStormTeam = true,
                localExplicitTranslatorNorm = "storm team",
                item = thirdPartyRusItem("RGR Studio", "1.5"),
            ),
        )
    }

    @Test
    fun thirdPartyOrUntaggedRussianRomNeverUpdatesToStormTeam() {
        assertFalse(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = true,
                localIsStormTeam = false,
                localExplicitTranslatorNorm = "rgr",
                item = stormTeamItem("1.4"),
            ),
        )
        assertFalse(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = true,
                localIsStormTeam = false,
                localExplicitTranslatorNorm = "",
                item = stormTeamItem("1.4"),
            ),
        )
        assertTrue(
            SgwGameUpdateChecker.isBranchCompatible(
                localIsRus = true,
                localIsStormTeam = false,
                localExplicitTranslatorNorm = "rgr",
                item = thirdPartyRusItem("RGR Studio", "1.2"),
            ),
        )
    }
}
