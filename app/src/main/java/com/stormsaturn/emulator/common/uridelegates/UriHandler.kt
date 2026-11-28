package com.stormsaturn.emulator.common.uridelegates

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream

interface UriHandler {
    fun fileExists(uri: Uri): Boolean
    fun createFileDocument(uri: Uri): DocumentFile?
    fun getUriDocument(uri: Uri): DocumentFile?
    fun getUriTreeDocument(uri: Uri): DocumentFile?
    fun getUriInputStream(uri: Uri): InputStream?
}
