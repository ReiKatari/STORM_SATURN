package com.stormsaturn.emulator.common.romprocessors

import android.net.Uri

interface RomFileProcessorFactory {
    fun getRomFileProcessorForFileExtension(extension: String): RomFileProcessor?
    fun getRomFileProcessorForDocument(uri: Uri): RomFileProcessor?
}
