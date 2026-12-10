package com.stormsaturn.emulator.sgw

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object SgwInstalledIndexStore {

    private const val INDEX_FILE_NAME = "sgw_saturn_installed_index.json"
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }
    private val lock = Any()
    private val _revisionFlow = MutableStateFlow(0L)
    val revisionFlow: StateFlow<Long> = _revisionFlow.asStateFlow()

    fun getAll(context: Context): List<SgwInstalledRecord> {
        synchronized(lock) {
            return readListLocked(context)
        }
    }

    fun findForRom(context: Context, romUri: String, fileName: String): SgwInstalledRecord? {
        synchronized(lock) {
            val all = readListLocked(context)
            return all.firstOrNull { it.romUri == romUri }
                ?: all.firstOrNull { it.fileName.equals(fileName, ignoreCase = true) }
        }
    }

    fun markInstalled(context: Context, record: SgwInstalledRecord, previousRomUri: String? = null) {
        upsert(context, record, previousRomUri)
    }

    fun upsert(context: Context, record: SgwInstalledRecord, previousRomUri: String? = null) {
        synchronized(lock) {
            val filtered = readListLocked(context).filterNot {
                it.romUri == record.romUri ||
                    (!previousRomUri.isNullOrBlank() && it.romUri == previousRomUri) ||
                    it.fileName.equals(record.fileName, ignoreCase = true)
            }.toMutableList()
            filtered.add(record)
            writeListLocked(context, filtered)
            _revisionFlow.value = _revisionFlow.value + 1L
        }
    }

    fun removeByUri(context: Context, romUri: String) {
        synchronized(lock) {
            val filtered = readListLocked(context).filterNot { it.romUri == romUri }
            writeListLocked(context, filtered)
            _revisionFlow.value = _revisionFlow.value + 1L
        }
    }

    fun pruneMissingEntries(context: Context) {
        val all = synchronized(lock) { readListLocked(context) }
        if (all.isEmpty()) return
        val missingUris = all.map { it.romUri }.filterNot { doesUriExist(context, it) }.toSet()
        if (missingUris.isEmpty()) return
        synchronized(lock) {
            val current = readListLocked(context)
            val filtered = current.filterNot { it.romUri in missingUris }
            if (filtered.size != current.size) {
                writeListLocked(context, filtered)
                _revisionFlow.value = _revisionFlow.value + 1L
            }
        }
    }

    private fun doesUriExist(context: Context, uriStr: String): Boolean {
        if (uriStr.isBlank()) return false
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return false
        val scheme = uri.scheme
        if (scheme == "file" || scheme == null) {
            val path = uri.path ?: return false
            val f = File(path)
            return f.exists() && f.isFile && f.length() > 0L
        }
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize > 0L } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun readListLocked(context: Context): List<SgwInstalledRecord> {
        val file = File(context.applicationContext.filesDir, INDEX_FILE_NAME)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<SgwInstalledRecord>>(file.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private fun writeListLocked(context: Context, records: List<SgwInstalledRecord>) {
        val file = File(context.applicationContext.filesDir, INDEX_FILE_NAME)
        runCatching {
            file.writeText(json.encodeToString(records), Charsets.UTF_8)
        }
    }
}
