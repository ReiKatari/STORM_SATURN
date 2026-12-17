package com.stormsaturn.emulator.impl

import android.content.SharedPreferences
import com.stormsaturn.emulator.domain.model.VulkanDriverInfo
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport.AdrenoSubFamily
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport.GpuVendorFamily
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport.MaliArchFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VulkanDriverSupportTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun panvkIsSelectedByMetadataOrAsTheOnlyDriver() {
        val panvk = temp.newFile("libvulkan_panfrost.so")
        assertEquals(panvk, AdrenoVulkanDriverManager.selectDriverFile(temp.root, null, false))
        temp.newFile("vulkan.adreno.so")
        assertEquals(panvk.canonicalFile, AdrenoVulkanDriverManager.selectDriverFile(temp.root, panvk.name, false))
    }

    @Test
    fun packagesWithMultipleDriversNeedMetadataOutsideAdreno() {
        val adreno = temp.newFile("vulkan.adreno.so")
        temp.newFile("libvulkan_panfrost.so")
        assertEquals(adreno, AdrenoVulkanDriverManager.selectDriverFile(temp.root, null, true))
        val exception = assertThrows(AdrenoVulkanDriverManager.ImportException::class.java) {
            AdrenoVulkanDriverManager.selectDriverFile(temp.root, null, false)
        }
        assertEquals(AdrenoVulkanDriverManager.ImportException.Reason.AmbiguousDriver, exception.reason)
    }

    @Test
    fun oldPendingPathResolvesOnlyTheSelectedPackageAndSubdirectory() {
        val firstId = "00000000-0000-0000-0000-000000000001"
        val selectedId = "00000000-0000-0000-0000-000000000002"
        val name = "libvulkan_panfrost.so"
        val selectedRoot = temp.newFolder("driver-$selectedId")
        temp.newFolder("driver-$firstId").resolve(name).writeText("first")
        selectedRoot.resolve(name).writeText("different ABI")
        val arm64 = selectedRoot.resolve("arm64").apply { mkdir() }
        val selected = arm64.resolve(name).apply { writeText("selected") }
        val storedDir = selectedRoot.resolve("../../alias/pending-$selectedId/arm64")
        val entry = VulkanDriverInfo(
            id = selectedId,
            displayName = "PanVK",
            driverDir = storedDir.path,
            driverName = name,
        )
        assertEquals(selected, AdrenoVulkanDriverManager.resolveInstalledLibrary(temp.root, entry))
        assertEquals(selected, AdrenoVulkanDriverManager.resolveInstalledLibrary(temp.root, entry.copy(driverDir = arm64.path)))
        assertTrue(selected.delete())
        assertNull(AdrenoVulkanDriverManager.resolveInstalledLibrary(temp.root, entry))
    }

    @Test
    fun resolvedLegacyDriverKeepsItsOwnLibrary() {
        val library = temp.newFile("old-driver.so")
        val legacy = VulkanDriverInfo(
            id = "legacy",
            displayName = "Legacy driver",
            driverDir = temp.root.path,
            driverName = library.name,
        )
        assertEquals(library, AdrenoVulkanDriverManager.resolveInstalledLibrary(temp.root, legacy))
    }

    @Test
    fun arm64LoaderIsIndependentOfGpuVendor() {
        assertTrue(AdrenoVulkanDriverSupport.isLoaderAvailable(true, 28, arrayOf("arm64-v8a"), true))
        assertFalse(AdrenoVulkanDriverSupport.isAdrenoGpu("Mali-G52"))
        assertTrue(AdrenoVulkanDriverSupport.isAdrenoGpu("Adreno (TM) 740"))
    }

    @Test
    fun requiresLoaderBuildSupportedOsAndArm64Process() {
        val arm64 = arrayOf("arm64-v8a")
        assertFalse(AdrenoVulkanDriverSupport.isLoaderAvailable(false, 35, arm64, true))
        assertFalse(AdrenoVulkanDriverSupport.isLoaderAvailable(true, 27, arm64, true))
        assertFalse(AdrenoVulkanDriverSupport.isLoaderAvailable(true, 35, arm64, false))
        assertFalse(AdrenoVulkanDriverSupport.isLoaderAvailable(true, 35, arrayOf("x86_64"), true))
    }

    @Test
    fun classifiesMaliArchFamiliesCorrectly() {
        listOf("Mali-G31", "Mali-G51", "Mali-G52 MC2", "Mali-G76").forEach {
            assertEquals(it, MaliArchFamily.V7_BIFROST, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        listOf("Mali-G57", "Mali-G68", "Mali-G77", "Mali-G78", "Mali-G78AE").forEach {
            assertEquals(it, MaliArchFamily.V9_VALHALL, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        listOf("Mali-G310", "Mali-G510", "Mali-G610", "Mali-G710 MC10").forEach {
            assertEquals(it, MaliArchFamily.V10_VALHALL, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        listOf("Mali-G615", "Immortalis-G715 MC11").forEach {
            assertEquals(it, MaliArchFamily.V11_VALHALL, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        listOf("Mali-G620", "Immortalis-G720 MC12").forEach {
            assertEquals(it, MaliArchFamily.V12_FIFTH_GEN, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        listOf("Mali-G725", "Mali-G925", "Immortalis-G925 MC12").forEach {
            assertEquals(it, MaliArchFamily.V13_FIFTH_GEN, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        listOf("Mali-T760", "Mali-T880", "Mali-G71", "Mali-G72 MP18").forEach {
            assertEquals(it, MaliArchFamily.UNSUPPORTED_MIDGARD_OR_V6, AdrenoVulkanDriverSupport.classifyMaliArchFamily(it))
        }
        assertEquals(MaliArchFamily.NON_MALI, AdrenoVulkanDriverSupport.classifyMaliArchFamily("Adreno (TM) 750"))
    }

    @Test
    fun malisx2SupportsBifrostValhallAndFifthGenWithKbaseOrPanfrost() {
        val supportedFamilies = listOf(
            MaliArchFamily.V7_BIFROST,
            MaliArchFamily.V9_VALHALL,
            MaliArchFamily.V10_VALHALL,
            MaliArchFamily.V11_VALHALL,
            MaliArchFamily.V12_FIFTH_GEN,
            MaliArchFamily.V13_FIFTH_GEN,
        )
        supportedFamilies.forEach { family ->
            assertTrue(
                "Supported family $family on API 28+",
                AdrenoVulkanDriverSupport.isMalisx2Supported(family, sdkInt = 28, is64BitProcess = true, hasKbaseKernel = true),
            )
            assertFalse(
                "API < 28 rejected for $family",
                AdrenoVulkanDriverSupport.isMalisx2Supported(family, sdkInt = 27, is64BitProcess = true, hasKbaseKernel = true),
            )
            assertFalse(
                "32-bit rejected for $family",
                AdrenoVulkanDriverSupport.isMalisx2Supported(family, sdkInt = 34, is64BitProcess = false, hasKbaseKernel = true),
            )
            assertFalse(
                "Missing kbase/panfrost kernel rejected for $family",
                AdrenoVulkanDriverSupport.isMalisx2Supported(family, sdkInt = 34, is64BitProcess = true, hasKbaseKernel = false),
            )
        }

        listOf(
            MaliArchFamily.UNSUPPORTED_MIDGARD_OR_V6,
            MaliArchFamily.UNSUPPORTED_V13_PLUS,
            MaliArchFamily.UNKNOWN_MALI,
            MaliArchFamily.NON_MALI,
        ).forEach { unsupported ->
            assertFalse(
                "Unsupported family $unsupported",
                AdrenoVulkanDriverSupport.isMalisx2Supported(unsupported, sdkInt = 35, is64BitProcess = true, hasKbaseKernel = true),
            )
        }
    }

    @Test
    fun driverCompatibilityEnforcesMalisx2MatrixAndStormDriver() {
        assertTrue(
            AdrenoVulkanDriverSupport.isDriverCompatibleWithCurrentGpu(
                driverName = "malisx2-v1.0 libvulkan_panfrost.so",
                sourceRepo = "malisx2",
                subFamily = AdrenoSubFamily.NON_ADRENO,
                vendorFamily = GpuVendorFamily.ARM_MALI,
                maliArch = MaliArchFamily.V10_VALHALL,
                malisx2Supported = true,
            )
        )
        assertFalse(
            AdrenoVulkanDriverSupport.isDriverCompatibleWithCurrentGpu(
                driverName = "malisx2-v1.0 libvulkan_panfrost.so",
                sourceRepo = "malisx2",
                subFamily = AdrenoSubFamily.ADRENO_7XX_MODERN,
                vendorFamily = GpuVendorFamily.ADRENO,
                maliArch = MaliArchFamily.NON_MALI,
                malisx2Supported = true,
            )
        )
        assertFalse(
            AdrenoVulkanDriverSupport.isDriverCompatibleWithCurrentGpu(
                driverName = "malisx2-v1.0 libvulkan_panfrost.so",
                sourceRepo = "malisx2",
                subFamily = AdrenoSubFamily.NON_ADRENO,
                vendorFamily = GpuVendorFamily.ARM_MALI,
                maliArch = MaliArchFamily.UNSUPPORTED_MIDGARD_OR_V6,
                malisx2Supported = false,
            )
        )

        listOf("storm_driver", "crueter_8elite").forEach { repoId ->
            assertTrue(
                AdrenoVulkanDriverSupport.isDriverCompatibleWithCurrentGpu(
                    driverName = "Qualcomm Vulkan Driver vulkan.adreno.so",
                    description = "Extracted from meta.json without repo title",
                    version = "512.762.12",
                    sourceRepo = repoId,
                    subFamily = AdrenoSubFamily.ADRENO_8XX_ELITE,
                    vendorFamily = GpuVendorFamily.ADRENO,
                )
            )
            assertTrue(
                AdrenoVulkanDriverSupport.isDriverCompatibleWithCurrentGpu(
                    driverName = "Qualcomm Vulkan Driver vulkan.adreno.so",
                    description = "Extracted from meta.json without repo title",
                    version = "512.762.12",
                    sourceRepo = repoId,
                    subFamily = AdrenoSubFamily.ADRENO_840_PLUS,
                    vendorFamily = GpuVendorFamily.ADRENO,
                )
            )
        }
    }

    @Test
    fun safDisplayNameAndZipMagicByteValidation() {
        assertFalse(AdrenoVulkanDriverManager.isKnownNonZipFileName(null))
        assertFalse(AdrenoVulkanDriverManager.isKnownNonZipFileName(""))
        assertFalse(AdrenoVulkanDriverManager.isKnownNonZipFileName("driver_download"))
        assertFalse(AdrenoVulkanDriverManager.isKnownNonZipFileName("Turnip-25.1.0"))
        assertFalse(AdrenoVulkanDriverManager.isKnownNonZipFileName("malisx2-v1.0.zip"))
        assertFalse(AdrenoVulkanDriverManager.isKnownNonZipFileName("driver.adpkg"))

        assertTrue(AdrenoVulkanDriverManager.isKnownNonZipFileName("notes.txt"))
        assertTrue(AdrenoVulkanDriverManager.isKnownNonZipFileName("malisx2.tar.gz"))
        assertTrue(AdrenoVulkanDriverManager.isKnownNonZipFileName("driver.7z"))
        assertTrue(AdrenoVulkanDriverManager.isKnownNonZipFileName("libvulkan_freedreno.so"))

        val validZip = temp.newFile("extensionless_archive")
        val validBytes = ByteArray(2048) { 0 }
        validBytes[0] = 0x50
        validBytes[1] = 0x4B
        validBytes[2] = 0x03
        validBytes[3] = 0x04
        validZip.writeBytes(validBytes)
        AdrenoVulkanDriverManager.validateArchiveFile(validZip)

        val invalidZip = temp.newFile("fake.zip")
        invalidZip.writeBytes(ByteArray(2048) { 'A'.code.toByte() })
        val ex = assertThrows(AdrenoVulkanDriverManager.ImportException::class.java) {
            AdrenoVulkanDriverManager.validateArchiveFile(invalidZip)
        }
        assertEquals(AdrenoVulkanDriverManager.ImportException.Reason.InvalidArchive, ex.reason)
    }

    @Test
    fun freedrenoSettingsValidationAndKeys() {
        assertEquals("video_freedreno_fd_dev_features", FreedrenoSettings.preferenceKey("FD_DEV_FEATURES"))
        assertEquals("video_freedreno_tu_debug", FreedrenoSettings.preferenceKey("TU_DEBUG"))
        assertEquals("video_freedreno_fd_mesa_debug", FreedrenoSettings.preferenceKey("FD_MESA_DEBUG"))

        assertTrue(FreedrenoSettings.isValid(""))
        assertTrue(FreedrenoSettings.isValid("noconform,sysmem"))
        assertFalse(FreedrenoSettings.isValid("line1\nline2"))
        assertFalse(FreedrenoSettings.isValid("a".repeat(2049)))
    }

    @Test
    fun vulkanDriverInfoRoundTripAndSwappedCorruptionAutoRepair() {
        val prefs = InMemorySharedPreferences()

        // 1. Simulate entry corrupted by 1.7.0/1.8.0 positional-arg bug:
        // displayName = "/data/user/0/.../driver-1", driverDir = "vulkan.adreno_gen8.so", driverName = "STORM DRIVER 12.0.0"
        val corruptedJson = """
            [
              {
                "id": "driver-1",
                "driverDir": "vulkan.adreno_gen8.so",
                "driverName": "STORM DRIVER 12.0.0",
                "displayName": "/data/user/0/com.stormsaturn.emulator/files/adreno-drivers/driver-1",
                "author": "STORM",
                "vendor": "Mesa",
                "driverVersion": "12.0.0",
                "description": "All-in-One Turnip",
                "minApi": 29,
                "sourceRepo": "storm_driver",
                "assetFileName": "STORM_DRIVER_12.0.0.zip",
                "installedAtEpochMs": 1700000000000
              }
            ]
        """.trimIndent()
        prefs.edit().putString("installed_vulkan_drivers_json", corruptedJson).commit()

        val repaired = SharedPreferencesSettingsRepository.readAndRepairInstalledDrivers(prefs)
        assertEquals(1, repaired.size)
        val fixed = repaired.first()
        assertEquals("driver-1", fixed.id)
        assertEquals("/data/user/0/com.stormsaturn.emulator/files/adreno-drivers/driver-1", fixed.driverDir)
        assertEquals("vulkan.adreno_gen8.so", fixed.driverName)
        assertEquals("STORM DRIVER 12.0.0", fixed.displayName)
        assertEquals("STORM", fixed.author)
        assertEquals("storm_driver", fixed.sourceRepo)
        assertEquals(29, fixed.minApi)

        // Verify repaired JSON was persisted back and no longer triggers repair
        val persistedRaw = prefs.getString("installed_vulkan_drivers_json", null)!!
        val (reRead, secondRepairNeeded) = SharedPreferencesSettingsRepository.parseAndRepairInstalledVulkanDriversJson(persistedRaw)
        assertFalse(secondRepairNeeded)
        assertEquals(fixed, reRead.first())

        // 2. Round-trip adding a second driver & removing the first preserves all metadata
        val secondDriver = VulkanDriverInfo(
            id = "driver-2",
            displayName = "malisx2 PanVK v1.0",
            driverDir = "/data/user/0/com.stormsaturn.emulator/files/adreno-drivers/driver-2",
            driverName = "libvulkan_panfrost.so",
            author = "bmdhacks",
            vendor = "Mesa PanVK",
            driverVersion = "1.0",
            description = "Mali PanVK driver",
            minApi = 29,
            sourceRepo = "malisx2",
            assetFileName = "malisx2-v1.0-arm64.zip",
            installedAtEpochMs = 1700000001000L,
        )
        SharedPreferencesSettingsRepository.writeCustomDriverEntry(prefs, secondDriver)
        SharedPreferencesSettingsRepository.removeCustomDriverEntry(prefs, "driver-1")

        val remaining = SharedPreferencesSettingsRepository.readAndRepairInstalledDrivers(prefs)
        assertEquals(listOf(secondDriver), remaining)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = REMOVE_SENTINEL }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                if (clearAll) data.clear()
                pending.forEach { (k, v) ->
                    if (v === REMOVE_SENTINEL) data.remove(k) else data[k] = v
                }
                return true
            }

            override fun apply() {
                commit()
            }
        }

        private companion object {
            val REMOVE_SENTINEL = Any()
        }
    }
}
