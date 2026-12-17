package com.stormsaturn.emulator.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import java.io.File

enum class StorageVolumeKind {
    INTERNAL,
    MICRO_SD,
    USB_OTG,
}

data class StorageVolumeDescriptor(
    val kind: StorageVolumeKind,
    val label: String,
    val path: String?,
    val uuid: String?,
    val rootTreeUri: Uri?,
    val openTreeIntent: Intent? = null,
)

object RemovableStorageHelper {

    private const val VOLUME_CACHE_TTL_MS = 10_000L
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    private val pathCache = mutableMapOf<String, String?>()

    @Volatile
    private var lastScanTimeMs = 0L

    fun invalidateCache() {
        lastScanTimeMs = 0L
    }

    internal fun resolveVolumeIdentifier(
        uuid: String?,
        mediaStoreName: String? = null,
        dirName: String? = null,
        description: String? = null,
    ): String? {
        if (!uuid.isNullOrBlank()) return uuid
        if (!mediaStoreName.isNullOrBlank() && !mediaStoreName.equals("external_primary", ignoreCase = true)) {
            return mediaStoreName
        }
        if (!dirName.isNullOrBlank()) return dirName
        if (!description.isNullOrBlank()) return "otg_${description.trim().hashCode().toUInt()}"
        return null
    }

    internal fun resolveVolumeDirectory(volume: StorageVolume): File? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { volume.directory }.getOrNull()
        } else {
            runCatching {
                val m = volume.javaClass.getMethod("getPathFile")
                m.invoke(volume) as? File
            }.getOrNull()
        }
    }

    private fun scanVolumes(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && lastScanTimeMs > 0L && (now - lastScanTimeMs) < VOLUME_CACHE_TTL_MS) {
            return
        }

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return

        val nextCache = mutableMapOf<String, String?>()
        for (volume in storageManager.storageVolumes) {
            if (!volume.isRemovable) continue
            val state = volume.state
            if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) continue

            val dir = resolveVolumeDirectory(volume) ?: continue
            val mediaName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) volume.mediaStoreVolumeName else null
            val desc = runCatching { volume.getDescription(context) }.getOrNull()
            val id = resolveVolumeIdentifier(volume.uuid, mediaName, dir.name, desc) ?: continue
            nextCache[id.uppercase()] = dir.absolutePath
            if (!mediaName.isNullOrBlank()) {
                nextCache[mediaName.uppercase()] = dir.absolutePath
            }
        }

        synchronized(pathCache) {
            pathCache.clear()
            pathCache.putAll(nextCache)
            lastScanTimeMs = now
        }
    }

    fun getRemovableStoragePath(context: Context, idString: String, forceRefresh: Boolean = false): String? {
        val key = idString.uppercase()
        scanVolumes(context, force = forceRefresh)
        return synchronized(pathCache) { pathCache[key] }
    }

    fun listStorageVolumes(context: Context, forceRefresh: Boolean = true): List<StorageVolumeDescriptor> {
        if (forceRefresh) invalidateCache()
        scanVolumes(context, force = forceRefresh)

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val result = mutableListOf<StorageVolumeDescriptor>()
        val internalDir = Environment.getExternalStorageDirectory()
        val primaryIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                @Suppress("DEPRECATION")
                storageManager?.primaryStorageVolume?.createOpenDocumentTreeIntent()
            }.getOrNull()?.applyTreeFlags()
        } else {
            null
        }
        val primaryUri = extractInitialUri(primaryIntent) ?: DocumentsContract.buildTreeDocumentUri(
            EXTERNAL_STORAGE_AUTHORITY,
            "primary:",
        )
        result += StorageVolumeDescriptor(
            kind = StorageVolumeKind.INTERNAL,
            label = "Internal Storage",
            path = internalDir?.absolutePath,
            uuid = "primary",
            rootTreeUri = primaryUri,
            openTreeIntent = primaryIntent,
        )

        if (storageManager != null) {
            for (volume in storageManager.storageVolumes) {
                if (!volume.isRemovable) continue
                val state = volume.state
                if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                    continue
                }
                val dir = resolveVolumeDirectory(volume)
                val mediaName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) volume.mediaStoreVolumeName else null
                val desc = runCatching { volume.getDescription(context) }.getOrNull().orEmpty()
                val rawUuid = volume.uuid
                val resolvedId = resolveVolumeIdentifier(rawUuid, mediaName, dir?.name, desc)
                val openIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { volume.createOpenDocumentTreeIntent() }.getOrNull()?.applyTreeFlags()
                } else {
                    null
                }
                if (resolvedId == null && openIntent == null) continue

                val lower = "$desc ${dir?.absolutePath.orEmpty()}".lowercase()
                val kind = if (lower.contains("usb") || lower.contains("otg") || rawUuid == null) {
                    StorageVolumeKind.USB_OTG
                } else {
                    StorageVolumeKind.MICRO_SD
                }
                val fallbackUri = when {
                    !rawUuid.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                        DocumentsContract.buildRootUri(EXTERNAL_STORAGE_AUTHORITY, rawUuid)
                    !rawUuid.isNullOrBlank() ->
                        DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "$rawUuid:")
                    !resolvedId.isNullOrBlank() ->
                        DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "$resolvedId:")
                    else -> null
                }
                val treeUri = extractInitialUri(openIntent) ?: fallbackUri
                result += StorageVolumeDescriptor(
                    kind = kind,
                    label = desc.ifBlank { if (kind == StorageVolumeKind.USB_OTG) "USB OTG" else "MicroSD" },
                    path = dir?.absolutePath,
                    uuid = resolvedId,
                    rootTreeUri = treeUri,
                    openTreeIntent = openIntent,
                )
            }
        }
        return result
    }

    fun createVolumePickerIntent(descriptor: StorageVolumeDescriptor): Intent {
        descriptor.openTreeIntent?.let { return Intent(it).applyTreeFlags() }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).applyTreeFlags().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && descriptor.rootTreeUri != null) {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, descriptor.rootTreeUri)
            }
        }
    }

    private fun extractInitialUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI)
            }
        }.getOrNull()
    }

    private fun Intent.applyTreeFlags(): Intent = apply {
        addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
        )
    }
}
