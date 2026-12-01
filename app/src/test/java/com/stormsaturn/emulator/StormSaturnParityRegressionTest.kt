package com.stormsaturn.emulator

import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.github.GitHubUpdateChannel
import com.stormsaturn.emulator.github.StormUpdateMirrorClient
import com.stormsaturn.emulator.impl.layout.DefaultLayoutProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class StormSaturnParityRegressionTest {

    private fun intersects(a: Rect, b: Rect): Boolean {
        return a.x < b.x + b.width &&
            a.x + a.width > b.x &&
            a.y < b.y + b.height &&
            a.y + a.height > b.y
    }

    @Test
    fun updateChannel_fromPreference_honorsSavedChannel() {
        assertEquals(GitHubUpdateChannel.STABLE, GitHubUpdateChannel.fromPreference("stable"))
        assertEquals(
            GitHubUpdateChannel.STABLE_AND_PRERELEASE,
            GitHubUpdateChannel.fromPreference("STABLE_AND_PRERELEASE"),
        )
        assertEquals(GitHubUpdateChannel.STABLE, GitHubUpdateChannel.fromPreference(null))
    }

    @Test
    fun normalizeStormGamesWorldDownloadUrl_handlesRelativeAndLoopbackUrls() {
        val rel = StormUpdateMirrorClient.normalizeStormGamesWorldDownloadUrl(
            rawDownloadUrl = "/uploads/programs/storm_saturn/STORM_SATURN_1.8.0.apk",
            fileName = "STORM_SATURN_1.8.0.apk",
            isAltHost = false,
        )
        assertEquals("https://stormgamesworld.ru/uploads/programs/storm_saturn/STORM_SATURN_1.8.0.apk", rel)

        val local = StormUpdateMirrorClient.normalizeStormGamesWorldDownloadUrl(
            rawDownloadUrl = "http://0.0.0.0:3000/uploads/programs/storm_saturn/STORM_SATURN_1.8.0.apk",
            fileName = "STORM_SATURN_1.8.0.apk",
            isAltHost = false,
        )
        assertEquals("https://stormgamesworld.ru/uploads/programs/storm_saturn/STORM_SATURN_1.8.0.apk", local)

        val alt = StormUpdateMirrorClient.normalizeStormGamesWorldDownloadUrl(
            rawDownloadUrl = "STORM_SATURN_1.8.0.apk",
            fileName = "STORM_SATURN_1.8.0.apk",
            isAltHost = true,
        )
        assertEquals("https://storm-games.world/uploads/programs/storm_saturn/STORM_SATURN_1.8.0.apk", alt)
    }

    @Test
    fun portraitLayout_comboButtonsDoNotOverlapDpadOrFaceButtons() {
        val profiles = listOf(
            Triple(1080, 2340, 3.0f),  // 360dp phone
            Triple(1440, 3120, 3.5f),  // 411dp flagship
        )
        for ((width, height, density) in profiles) {
            val dp: (Float) -> Int = { v -> (v * density).toInt() }
            val safeLeft = dp(10f)
            val safeRight = dp(10f)
            val safeBottom = dp(4f)
            val availableWidth = width - safeLeft - safeRight
            val narrow = availableWidth < dp(380f)
            val deckTopY = (height * 0.42f).toInt()
            val bottomAnchor = height - safeBottom
            val dpadSize = dp(if (narrow) 126f else 142f)
            val faceButtonsWidth = dp(if (narrow) 162f else 182f)
            val faceButtonsHeight = dp(if (narrow) 116f else 130f)
            val dpadY = bottomAnchor - dpadSize
            val faceButtonsY = bottomAnchor - faceButtonsHeight
            val controlsTop = min(dpadY, faceButtonsY)
            val centerX = safeLeft + availableWidth / 2
            val utilSize = dp(if (narrow) 34f else 36f)
            val extraBarY = deckTopY + dp(48f)

            val geom = DefaultLayoutProvider.computePortraitShoulderAndComboRects(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                centerX = centerX,
                availableWidth = availableWidth,
                controlsTop = controlsTop,
                extraBarY = extraBarY,
                utilSize = utilSize,
                lrWidth = dp(if (narrow) 64f else 74f),
                lrHeight = dp(38f),
                comboWidth = dp(if (narrow) 42f else 46f),
                baseComboHeight = dp(30f),
                startWidth = dp(72f),
                startHeight = dp(34f),
                baseStartY = bottomAnchor - dp(34f),
                dp = dp,
            )

            val dpadRect = Rect(safeLeft, dpadY, dpadSize, dpadSize)
            val faceButtonsRect = Rect(width - safeRight - faceButtonsWidth, faceButtonsY, faceButtonsWidth, faceButtonsHeight)

            assertFalse("C1 must not intersect DPAD at ${width}x$height", intersects(geom.combo1, dpadRect))
            assertFalse("C2 must not intersect DPAD at ${width}x$height", intersects(geom.combo2, dpadRect))
            assertFalse("C1 must not intersect BUTTONS at ${width}x$height", intersects(geom.combo1, faceButtonsRect))
            assertFalse("C2 must not intersect BUTTONS at ${width}x$height", intersects(geom.combo2, faceButtonsRect))
            assertTrue("C1/C2 must sit above BUTTONS/DPAD top edge", geom.combo2.y + geom.combo2.height <= controlsTop)
        }
    }

    @Test
    fun romListViewModel_declaresAllFieldsBeforeInitBlocks() {
        val candidates = listOf(
            java.io.File("src/main/java/com/stormsaturn/emulator/ui/romlist/RomListViewModel.kt"),
            java.io.File("app/src/main/java/com/stormsaturn/emulator/ui/romlist/RomListViewModel.kt"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate RomListViewModel.kt from ${java.io.File(".").absolutePath}")
        val lines = file.readLines()
        val firstInitIdx = lines.indexOfFirst { it.startsWith("    init {") }
        assertTrue("Expected init block in RomListViewModel", firstInitIdx > 0)
        val fieldRegex = Regex("""^\s{4}(?:private\s+|internal\s+|protected\s+|override\s+)?(?:val|var)\s+(\w+)\s*[:=]""")
        val lateFields = lines.drop(firstInitIdx).mapIndexedNotNull { offset, line ->
            fieldRegex.find(line)?.groupValues?.getOrNull(1)?.let { name -> "L${firstInitIdx + offset + 1}:$name" }
        }
        assertTrue("No fields may be declared after init block (caused 1.8.0 startup NPE): $lateFields", lateFields.isEmpty())
    }
}
