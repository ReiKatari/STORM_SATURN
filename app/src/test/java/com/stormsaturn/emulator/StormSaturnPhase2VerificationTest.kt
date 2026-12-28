package com.stormsaturn.emulator

import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.common.romprocessors.SaturnRomFileProcessor
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import com.stormsaturn.emulator.domain.model.Point
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.layout.Insets
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.LayoutDisplay
import com.stormsaturn.emulator.domain.model.layout.LayoutDisplayPair
import com.stormsaturn.emulator.domain.model.layout.PositionedLayoutComponent
import com.stormsaturn.emulator.domain.model.layout.UILayoutVariant
import com.stormsaturn.emulator.domain.model.ui.Orientation
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.impl.ScreenUnitsConverter
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.impl.SharedPreferencesSettingsRepository
import com.stormsaturn.emulator.impl.input.ControllerConfigurationFactory
import com.stormsaturn.emulator.impl.layout.DefaultLayoutProvider
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinCategory
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinTheme
import com.stormsaturn.emulator.ui.romlist.composables.resolveDiscBadgeFromMetadata
import com.stormsaturn.emulator.ui.romlist.composables.resolveRegionBadgeFromMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream

class StormSaturnPhase2VerificationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class MemoryPrefs : SharedPreferences {
        private val map = linkedMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    private fun resolveRepoFile(relativeFromRepo: String): File {
        val normalized = relativeFromRepo.replace('/', File.separatorChar)
        val trimmedApp = normalized.removePrefix("app${File.separatorChar}")
        val candidates = listOf(
            File(normalized),
            File(trimmedApp),
            File("..${File.separatorChar}$normalized"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativeFromRepo from ${File(".").absolutePath}")
    }

    private fun createTestContext(prefs: SharedPreferences): ContextWrapper {
        val rootDir = tempFolder.newFolder("saturn_p2_${System.nanoTime()}")
        return object : ContextWrapper(null) {
            override fun getPackageName(): String = "com.stormsaturn.emulator.test"
            override fun getFilesDir(): File = rootDir
            override fun getExternalFilesDir(type: String?): File = rootDir
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
            override fun getSystemService(name: String): Any? = null
        }
    }

    private fun rectsOverlap(a: Rect, b: Rect): Boolean {
        return a.x < b.right && a.right > b.x && a.y < b.bottom && a.bottom > b.y
    }

    private fun assertValidScreenLayout(
        label: String,
        width: Int,
        height: Int,
        components: List<PositionedLayoutComponent>,
    ) {
        assertTrue("$label must contain SATURN_SCREEN", components.any { it.component == LayoutComponent.SATURN_SCREEN })
        for (c in components) {
            val r = c.rect
            assertTrue("$label ${c.component} width > 0 ($r)", r.width > 0)
            assertTrue("$label ${c.component} height > 0 ($r)", r.height > 0)
            assertTrue("$label ${c.component} in horizontal bounds ($r vs $width)", r.x >= 0 && r.right <= width)
            assertTrue("$label ${c.component} in vertical bounds ($r vs $height)", r.y >= 0 && r.bottom <= height)
        }
        for (i in components.indices) {
            for (j in i + 1 until components.size) {
                val a = components[i]
                val b = components[j]
                val mutuallyExclusive =
                    setOf(a.component, b.component) == setOf(LayoutComponent.DPAD, LayoutComponent.ANALOG_STICK)
                if (!mutuallyExclusive) {
                    assertFalse(
                        "$label overlap detected: ${a.component}(${a.rect}) vs ${b.component}(${b.rect})",
                        rectsOverlap(a.rect, b.rect),
                    )
                }
            }
        }
    }

    @Test
    fun skinCatalogs_haveAtLeastTenUniqueSkinsForSaturnAndStv() {
        val saturnSkins = SaturnSkinTheme.entries.filter { it.category == SaturnSkinCategory.SATURN }
        val stvSkins = SaturnSkinTheme.entries.filter { it.category == SaturnSkinCategory.STV }

        assertTrue("Expected >= 10 Saturn skins, got ${saturnSkins.size}", saturnSkins.size >= 10)
        assertTrue("Expected >= 10 ST-V skins, got ${stvSkins.size}", stvSkins.size >= 10)

        val keys = SaturnSkinTheme.entries.map { it.key.lowercase() }
        assertEquals("Skin keys must be unique", keys.size, keys.distinct().size)

        // Verify Windows Rust desktop 3D skin & bezel parity across Saturn / ST-V platforms
        val winSkinsManifest = resolveRepoFile("windows/assets/skins3d/skins3d_manifest.json").readText()
        for (plat in listOf("saturn", "v_saturn", "hi_saturn", "stv")) {
            assertTrue("Windows skins3d_manifest.json missing platform $plat", winSkinsManifest.contains("\"platform\": \"$plat\""))
        }
        val winBezelCatalog = resolveRepoFile("windows/assets/bezels/bezels_catalog.json").readText()
        for (plat in listOf("saturn", "v_saturn", "hi_saturn", "stv")) {
            assertTrue("Windows bezels_catalog.json missing platform $plat", winBezelCatalog.contains("\"${plat}__hardware_art\""))
        }
        val winSpec = resolveRepoFile("windows/src/spec.rs").readText()
        assertTrue(winSpec.contains("\"Sega Saturn\"") && winSpec.contains("\"ST-V Arcade\""))
    }

    @Test
    fun defaultLayouts_portrait1080x2400AndLandscape2400x1080_zeroOverlapsAndBoundsForSaturnAndStv() {
        val densities = listOf(2.0f, 2.5f, 3.0f, 3.5f)
        val systems = listOf(SaturnConsoleSystem.SEGA_SATURN, SaturnConsoleSystem.SEGA_STV)
        val orientations = listOf(
            Orientation.PORTRAIT to Point(1080, 2400),
            Orientation.LANDSCAPE to Point(2400, 1080),
        )

        for (skinEnabled in listOf(false, true)) {
            val prefs = MemoryPrefs().apply {
                edit().putBoolean("console_skin_enabled", skinEnabled).commit()
            }
            val context = createTestContext(prefs)
            for (density in densities) {
                val provider = DefaultLayoutProvider(context, ScreenUnitsConverter(context, overrideDensity = density))
                for (system in systems) {
                    for ((orient, size) in orientations) {
                        val variant = UILayoutVariant(
                            uiSize = size,
                            uiInsets = Insets.Zero,
                            orientation = orient,
                            folds = emptyList(),
                            displays = LayoutDisplayPair(
                                mainScreenDisplay = LayoutDisplay(LayoutDisplay.DEFAULT_DISPLAY_ID, LayoutDisplay.Type.BUILT_IN, size.x, size.y),
                                secondaryScreenDisplay = null,
                            ),
                        )
                        val uiLayout = provider.buildDefaultLayout(variant, consoleSystem = system)
                        val components = uiLayout.mainScreenLayout.components.orEmpty()
                        assertValidScreenLayout(
                            label = "sys=$system orient=$orient density=$density skin=$skinEnabled",
                            width = size.x,
                            height = size.y,
                            components = components,
                        )

                        if (system == SaturnConsoleSystem.SEGA_STV) {
                            val types = components.map { it.component }.toSet()
                            assertTrue("ST-V must include COIN (BUTTON_L)", LayoutComponent.BUTTON_L in types)
                            assertTrue("ST-V must include 1P (BUTTON_START)", LayoutComponent.BUTTON_START in types)
                            assertTrue("ST-V arcade bar includes SERVICE (BUTTON_R)", LayoutComponent.BUTTON_R in types)
                            assertTrue("ST-V arcade bar includes TEST (BUTTON_COMBO_1)", LayoutComponent.BUTTON_COMBO_1 in types)
                            assertFalse("ST-V must not show Saturn right analog stick", LayoutComponent.RIGHT_STICK in types)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun libraryMetadata_wwMapsToWorldNever3ds_andMultiDiscShowsDiscNumber() {
        assertEquals("WW", SaturnRomFileProcessor.extractRegionFromText("Radiant Silvergun (WW).chd").first)
        assertEquals("WW", SaturnRomFileProcessor.extractRegionFromText("Saturn Bomberman (World).chd").first)

        val wwBadge = resolveRegionBadgeFromMetadata("WW", listOf("Radiant Silvergun (WW).chd"))
        assertEquals("\uD83C\uDF10" to "World", wwBadge)
        assertFalse("WW badge must never reference 3DS", wwBadge!!.second.contains("3DS", ignoreCase = true))

        val fallbackWorld = resolveRegionBadgeFromMetadata("", listOf("Multi Region Title (World).chd"))
        assertEquals("World", fallbackWorld?.second)

        assertEquals(1 to 2, SaturnRomFileProcessor.extractDiscInfoFromText("Panzer Dragoon Saga (USA) (Disc 1).chd"))
        assertEquals(2 to 2, SaturnRomFileProcessor.extractDiscInfoFromText("Panzer Dragoon Saga (USA) (Disc 2).chd"))
        assertEquals(3 to 4, SaturnRomFileProcessor.extractDiscInfoFromText("Sakura Taisen (Japan) (Disc 3 of 4).chd"))

        assertEquals(
            "Disc 1",
            resolveDiscBadgeFromMetadata(1, isMultiDisc = false, candidates = listOf("Panzer Dragoon Saga (USA) (Disc 1).chd")),
        )
        assertEquals(
            "Disc 2",
            resolveDiscBadgeFromMetadata(2, isMultiDisc = true, candidates = listOf("Panzer Dragoon Saga (USA) (Disc 2).chd")),
        )
    }

    @Test
    fun translatorFloatingButton_defaultsFalse_andUsesVectorGlyphNotTrText() {
        val prefs = MemoryPrefs()
        val context = createTestContext(prefs)
        val uriHandler = object : UriHandler {
            override fun fileExists(uri: Uri): Boolean = false
            override fun createFileDocument(uri: Uri): DocumentFile? = null
            override fun getUriDocument(uri: Uri): DocumentFile? = null
            override fun getUriTreeDocument(uri: Uri): DocumentFile? = null
            override fun getUriInputStream(uri: Uri): InputStream? = null
        }
        val factory = object : ControllerConfigurationFactory {
            override fun buildDefaultControllerConfiguration(): ControllerConfiguration = ControllerConfiguration(emptyList())
        }
        val json = Json { ignoreUnknownKeys = true }
        val unsafeField = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null) as sun.misc.Unsafe
        val backupManager = unsafe.allocateInstance(SettingsBackupManager::class.java) as SettingsBackupManager
        val repo = SharedPreferencesSettingsRepository(
            context = context,
            preferences = prefs,
            controllerConfigurationFactory = factory,
            json = json,
            uriHandler = uriHandler,
            preferencesCoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            settingsBackupManager = backupManager,
            retroArchShaderLibraryManager = RetroArchShaderLibraryManager(context, prefs),
        )
        assertFalse("translator floating button must default to false", repo.isTranslatorFloatingButtonEnabled())
        repo.setTranslatorFloatingButtonEnabled(true)
        assertTrue(repo.isTranslatorFloatingButtonEnabled())

        val prefXml = resolveRepoFile("app/src/main/res/xml/pref_translator.xml").readText()
        assertTrue(prefXml.contains("android:key=\"translator_show_floating_button\""))
        assertTrue(prefXml.contains("android:defaultValue=\"false\""))

        val singleBtnKt = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/common/views/ModernSingleButtonView.kt").readText()
        assertFalse("ModernSingleButtonView must not draw raw \"TR\" text", singleBtnKt.contains("drawText(\"TR\""))

        val overlayViewKt = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/translator/ui/GameTranslationOverlayView.kt").readText()
        assertFalse("GameTranslationOverlayView must not draw raw \"TR\" text", overlayViewKt.contains("drawText(\"TR\""))
        assertTrue(overlayViewKt.contains("drawModernTranslateGlyph"))
    }

    @Test
    fun userFacingUiStrings_haveZeroUpstreamCoreNamesAndZero3dsLeftovers() {
        val forbiddenTerms = listOf("Nintendo 3DS", "STORM 3DS", "STORM GBCA", "Ymir", "Kronos", "YabaSanshiro", "Beetle", "Yabause")
        val valueRegex = Regex("""<(?:string|item)[^>]*>(.*?)</(?:string|item)>""", RegexOption.DOT_MATCHES_ALL)
        val enValues = valueRegex.findAll(resolveRepoFile("app/src/main/res/values/strings_saturn.xml").readText())
            .joinToString("\n") { it.groupValues[1] }
        val ruValues = valueRegex.findAll(resolveRepoFile("app/src/main/res/values-b+ru/strings_saturn.xml").readText())
            .joinToString("\n") { it.groupValues[1] }
        for (term in forbiddenTerms) {
            assertFalse("EN strings_saturn.xml UI text must not contain '$term'", enValues.contains(term, ignoreCase = true))
            assertFalse("RU strings_saturn.xml UI text must not contain '$term'", ruValues.contains(term, ignoreCase = true))
        }

        val winI18n = resolveRepoFile("windows/ui/i18n.js").readText()
        val winI18nNonCredit = winI18n.lines().filterNot { it.contains("about_ack_d") || it.contains("about_credits") }.joinToString("\n")
        for (term in listOf("Nintendo 3DS", "STORM 3DS", "STORM GBCA", "Nintendo Game Boy", "Ymir", "Kronos", "YabaSanshiro", "Beetle", "Yabause")) {
            assertFalse("Windows ui/i18n.js must not contain '$term'", winI18nNonCredit.contains(term, ignoreCase = true))
        }
        for (dash in listOf('\u2012', '\u2013', '\u2014', '\u2015')) {
            assertFalse("Forbidden dash in Windows ui/i18n.js", winI18n.contains(dash))
        }
        val winSpec = resolveRepoFile("windows/src/spec.rs").readText()
        assertTrue(winSpec.contains("APP_NAME: &str = \"STORM SATURN\""))
        val winAppJs = resolveRepoFile("windows/ui/app.js").readText()
        assertFalse("Windows ui/app.js must not expose legacy AllCores selector", winAppJs.contains("AllCores"))
    }

    @Test
    fun perPlatformBezelCatalog_containsAllFourSaturnPlatformsWithSixStylesEach() {
        val catalogText = resolveRepoFile("app/src/main/assets/bezels/bezels_catalog.json").readText()
        for (plat in listOf("saturn", "v_saturn", "hi_saturn", "stv")) {
            for (style in listOf("hardware_art", "classic_cartridge", "super_border", "cyber_arcade", "museum_dark", "retro_magazine")) {
                assertTrue("Missing bezel ${plat}__${style}", catalogText.contains("\"${plat}__${style}\""))
            }
        }
    }
}
