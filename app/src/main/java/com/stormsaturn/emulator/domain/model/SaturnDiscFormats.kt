package com.stormsaturn.emulator.domain.model

object SaturnDiscFormats {
    val NATIVE_SATURN_EXTENSIONS = setOf("chd", "cue", "ccd", "iso", "mds", "mdf", "bin", "img", "m3u")
    val ARCHIVE_EXTENSIONS = setOf("zip", "7z", "rar")
    val ALL_SUPPORTED_EXTENSIONS = NATIVE_SATURN_EXTENSIONS + ARCHIVE_EXTENSIONS
}
