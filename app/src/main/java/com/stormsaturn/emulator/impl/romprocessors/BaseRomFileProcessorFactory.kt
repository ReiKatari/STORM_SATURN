package com.stormsaturn.emulator.impl.romprocessors

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessor
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory

abstract class BaseRomFileProcessorFactory(protected val context: Context) : RomFileProcessorFactory {
    override fun getRomFileProcessorForDocument(uri: Uri): RomFileProcessor? {
        val fileName = if (DocumentsContract.isDocumentUri(context, uri)) {
            DocumentFile.fromSingleUri(context, uri)?.name
        } else {
            resolveDisplayName(uri)
        } ?: uri.lastPathSegment
        val extension = fileName?.substringAfterLast('.', "")?.lowercase() ?: return null
        return getRomFileProcessorForFileExtension(extension)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
