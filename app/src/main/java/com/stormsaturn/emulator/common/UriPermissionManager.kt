package com.stormsaturn.emulator.common

import android.content.Context
import android.content.Intent
import android.net.Uri

class UriPermissionManager(private val context: Context) {

    fun persistDirectoryPermissions(directoryUri: Uri, permission: Permission) {
        takePersistablePermissionWithFallback(directoryUri, permission.toFlags())
    }

    fun persistFilePermissions(fileUri: Uri, permission: Permission) {
        takePersistablePermissionWithFallback(fileUri, permission.toFlags())
    }

    private fun takePersistablePermissionWithFallback(uri: Uri, requestedFlags: Int) {
        val granted = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, requestedFlags)
            true
        }.getOrDefault(false)
        if (!granted && requestedFlags != Intent.FLAG_GRANT_READ_URI_PERMISSION) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
    }
}
