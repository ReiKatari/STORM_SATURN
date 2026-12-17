package com.stormsaturn.emulator

import com.stormsaturn.emulator.sgw.SgwDirectPlayManager
import com.stormsaturn.emulator.sgw.SgwStoreTab
import com.stormsaturn.emulator.ui.romlist.RomDeletionHelper
import com.stormsaturn.emulator.utils.RemovableStorageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SgwStorageDeleteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sgwPlatformTabsResolveBespokePlatformIcons() {
        assertEquals(R.drawable.ic_plat_all, SgwDirectPlayManager.platformIconRes(SgwStoreTab.ALL))
        assertEquals(R.drawable.ic_plat_saturn, SgwDirectPlayManager.platformIconRes(SgwStoreTab.SATURN))
        assertEquals(R.drawable.ic_plat_vsaturn, SgwDirectPlayManager.platformIconRes(SgwStoreTab.VSATURN))
        assertEquals(R.drawable.ic_plat_hisaturn, SgwDirectPlayManager.platformIconRes(SgwStoreTab.HISATURN))
        assertEquals(R.drawable.ic_plat_stv, SgwDirectPlayManager.platformIconRes(SgwStoreTab.STV))
        assertNull(SgwDirectPlayManager.platformIconRes(SgwStoreTab.TRANSLATIONS))
    }

    @Test
    fun removableStorageVolumeIdentifierHandlesNullUuidUsbOtg() {
        assertEquals("ABCD-1234", RemovableStorageHelper.resolveVolumeIdentifier("ABCD-1234", "abcd-1234", "ABCD-1234", "SD Card"))
        assertEquals("usb_volume", RemovableStorageHelper.resolveVolumeIdentifier(null, "usb_volume", "USB", "USB Drive"))
        assertEquals("USB_DIR", RemovableStorageHelper.resolveVolumeIdentifier(null, "external_primary", "USB_DIR", "USB Drive"))
        val synthetic = RemovableStorageHelper.resolveVolumeIdentifier(null, null, null, "SanDisk USB OTG")
        assertNotNull(synthetic)
        assertTrue(synthetic!!.startsWith("otg_"))
        assertNull(RemovableStorageHelper.resolveVolumeIdentifier(null, null, null, null))
    }

    @Test
    fun cueDeletionRemovesUnsharedTracksAndPreservesSharedTracks() {
        val dir = tempFolder.newFolder("saturn_cue")
        val sharedBin = File(dir, "shared.bin").apply { writeBytes(ByteArray(32)) }
        val uniqueBin = File(dir, "game1_track1.bin").apply { writeBytes(ByteArray(32)) }
        val cue1 = File(dir, "game1.cue").apply {
            writeText(
                """
                FILE "game1_track1.bin" BINARY
                  TRACK 01 MODE1/2352
                FILE "shared.bin" BINARY
                  TRACK 02 AUDIO
                """.trimIndent()
            )
        }
        File(dir, "game2.cue").apply {
            writeText("""FILE "shared.bin" BINARY""")
        }

        val unshared = RomDeletionHelper.extractUnsharedLocalCueTracks(cue1)
        assertEquals(listOf(uniqueBin.name), unshared.map { it.name })
        assertTrue(sharedBin.exists())
    }

    @Test
    fun sgwStreamCacheEvictsOldestDirectoriesByLru() {
        val root = tempFolder.newFolder("sgw_stream_cache")
        val oldDir = File(root, "1_100_0").apply { mkdirs() }
        val oldData = File(oldDir, "rom.chd").apply { writeBytes(ByteArray(4096)) }
        val oldMarker = File(oldDir, ".storm_stream_complete").apply {
            writeText("ok")
            setLastModified(1_000_000L)
        }
        oldDir.setLastModified(1_000_000L)

        val newDir = File(root, "1_200_0").apply { mkdirs() }
        val newData = File(newDir, "rom.chd").apply { writeBytes(ByteArray(4096)) }
        File(newDir, ".storm_stream_complete").apply {
            writeText("ok")
            setLastModified(9_000_000L)
        }
        newDir.setLastModified(9_000_000L)

        SgwDirectPlayManager.evictLruIfNeeded(root, maxBytes = 5000L, protectedDir = newDir)

        assertFalse("Oldest stream cache dir must be evicted", oldDir.exists())
        assertFalse(oldData.exists())
        assertFalse(oldMarker.exists())
        assertTrue("Protected/newest stream cache dir must remain", newDir.exists())
        assertTrue(newData.exists())
    }
}
