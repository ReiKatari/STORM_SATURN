package com.stormsaturn.emulator.bios

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StormSaturnToolsDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseReleaseZipAssetFromJson_prefersStormSaturnToolsZip() {
        val json = """
            {
              "tag_name": "0.0.1",
              "draft": false,
              "assets": [
                {
                  "name": "other.zip",
                  "browser_download_url": "https://example.com/other.zip"
                },
                {
                  "name": "STORM_SATURN_TOOLS_0.0.1.zip",
                  "browser_download_url": "https://github.com/ReiKatari/STORM_SATURN_TOOLS/releases/download/0.0.1/STORM_SATURN_TOOLS_0.0.1.zip"
                }
              ]
            }
        """.trimIndent()

        val parsed = StormSaturnToolsDownloader.parseReleaseZipAssetFromJson(json)
        assertNotNull(parsed)
        assertEquals("0.0.1", parsed!!.first)
        assertTrue(parsed.second.endsWith("STORM_SATURN_TOOLS_0.0.1.zip"))
    }

    @Test
    fun extractZipAndDeleteArchive_extractsBiosFilesAndDeletesArchive() {
        val biosDir = tempFolder.newFolder("bios")
        val zipFile = File(biosDir, "STORM_SATURN_TOOLS_0.0.1.zip")
        val payload = ByteArray(1024) { (it % 251).toByte() }

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("sega_101.bin"))
            zos.write(payload)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("mpr-17933.bin"))
            zos.write(payload)
            zos.closeEntry()
        }

        assertTrue(zipFile.exists())
        val extracted = StormSaturnToolsDownloader.extractZipAndDeleteArchive(zipFile, biosDir)

        assertFalse("Downloaded archive must be deleted after extraction", zipFile.exists())
        assertEquals(listOf("sega_101.bin", "mpr-17933.bin"), extracted)
        val out1 = File(biosDir, "sega_101.bin")
        val out2 = File(biosDir, "mpr-17933.bin")
        assertTrue(out1.isFile)
        assertTrue(out2.isFile)
        assertArrayEquals(payload, out1.readBytes())
        assertArrayEquals(payload, out2.readBytes())
    }

    @Test
    fun extractZipAndDeleteArchive_blocksZipSlipAndStillDeletesArchive() {
        val biosDir = tempFolder.newFolder("bios_slip")
        val zipFile = File(biosDir, "malicious.zip")

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.bin"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
        }

        var blocked = false
        try {
            StormSaturnToolsDownloader.extractZipAndDeleteArchive(zipFile, biosDir)
        } catch (_: SecurityException) {
            blocked = true
        }

        assertTrue(blocked)
        assertFalse("Archive must be deleted even if extraction fails", zipFile.exists())
        assertFalse(File(biosDir.parentFile, "evil.bin").exists())
    }
}
