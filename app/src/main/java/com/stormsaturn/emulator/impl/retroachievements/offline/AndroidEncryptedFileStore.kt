package com.stormsaturn.emulator.impl.retroachievements.offline

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidEncryptedFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lock = Mutex()

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "storm_saturn_ra_offline_aes256_gcm"
        const val CIPHER_TRANSFORM = "AES/GCM/NoPadding"
        const val MAGIC_0: Byte = 0x53 // 'S'
        const val MAGIC_1: Byte = 0x47 // 'G'
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(aadName: String, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(aadName.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        return ByteArray(2 + iv.size + ciphertext.size).apply {
            this[0] = MAGIC_0
            this[1] = MAGIC_1
            System.arraycopy(iv, 0, this, 2, iv.size)
            System.arraycopy(ciphertext, 0, this, 2 + iv.size, ciphertext.size)
        }
    }

    private fun decrypt(aadName: String, payload: ByteArray): ByteArray? {
        if (payload.size <= 2 + IV_LENGTH || payload[0] != MAGIC_0 || payload[1] != MAGIC_1) {
            return null
        }
        return runCatching {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            val spec = GCMParameterSpec(TAG_BITS, payload, 2, IV_LENGTH)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
            cipher.updateAAD(aadName.toByteArray(Charsets.UTF_8))
            cipher.doFinal(payload, 2 + IV_LENGTH, payload.size - 2 - IV_LENGTH)
        }.getOrNull()
    }

    suspend fun read(file: File): ByteArray? = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext null
            val raw = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
            decrypt(file.name, raw)
        }
    }

    suspend fun writeAtomically(file: File, bytes: ByteArray) = lock.withLock {
        withContext(Dispatchers.IO) {
            val encrypted = encrypt(file.name, bytes)
            val parent = file.parentFile
            if (parent == null) {
                file.writeBytes(encrypted)
                return@withContext
            }

            if (!parent.exists()) {
                parent.mkdirs()
            }

            val tmpParent = File(parent, ".tmp/${UUID.randomUUID()}")
            tmpParent.mkdirs()
            val tmpFile = File(tmpParent, file.name)

            try {
                tmpFile.writeBytes(encrypted)
                if (!tmpFile.isFile || tmpFile.length() <= 0L) {
                    throw IOException("Encrypted temp file verification failed for ${file.name}")
                }

                if (tmpFile.renameTo(file)) {
                    return@withContext
                }

                val backupFile = if (file.exists()) File(tmpParent, "${file.name}.bak") else null
                val movedOldToBackup = backupFile != null && file.renameTo(backupFile)
                try {
                    if (!tmpFile.renameTo(file)) {
                        tmpFile.copyTo(target = file, overwrite = true)
                    }
                    if (!file.isFile || file.length() <= 0L) {
                        throw IOException("Target file verification failed after copy for ${file.name}")
                    }
                } catch (t: Throwable) {
                    if (movedOldToBackup && backupFile != null && backupFile.exists()) {
                        runCatching {
                            if (file.exists()) file.delete()
                            backupFile.renameTo(file)
                        }
                    }
                    throw t
                }
            } finally {
                runCatching { tmpParent.deleteRecursively() }
            }
        }
    }

    suspend fun delete(file: File) = lock.withLock {
        withContext(Dispatchers.IO) {
            file.delete()
        }
    }
}
