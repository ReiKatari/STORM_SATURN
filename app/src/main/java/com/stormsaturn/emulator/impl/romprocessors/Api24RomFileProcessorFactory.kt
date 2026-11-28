package com.stormsaturn.emulator.impl.romprocessors

import android.content.Context
import com.stormsaturn.emulator.common.romprocessors.ArchiveKind
import com.stormsaturn.emulator.common.romprocessors.CompressedSaturnRomFileProcessor
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessor
import com.stormsaturn.emulator.common.romprocessors.SaturnRomFileProcessor
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.model.SaturnDiscFormats
import com.stormsaturn.emulator.impl.SaturnRomCache

class Api24RomFileProcessorFactory(
    context: Context,
    uriHandler: UriHandler,
    saturnRomCache: SaturnRomCache,
) : BaseRomFileProcessorFactory(context) {

    private val prefixProcessorMap: Map<String, RomFileProcessor>

    init {
        val saturnProcessor = SaturnRomFileProcessor(context, uriHandler, saturnRomCache)
        val map = HashMap<String, RomFileProcessor>()
        for (ext in SaturnDiscFormats.NATIVE_SATURN_EXTENSIONS) {
            map[ext] = saturnProcessor
        }
        map["zip"] = CompressedSaturnRomFileProcessor(context, uriHandler, saturnRomCache, ArchiveKind.ZIP)
        map["7z"] = CompressedSaturnRomFileProcessor(context, uriHandler, saturnRomCache, ArchiveKind.SEVEN_Z)
        map["rar"] = CompressedSaturnRomFileProcessor(context, uriHandler, saturnRomCache, ArchiveKind.RAR)
        prefixProcessorMap = map
    }

    override fun getRomFileProcessorForFileExtension(extension: String): RomFileProcessor? =
        prefixProcessorMap[extension.lowercase()]
}
