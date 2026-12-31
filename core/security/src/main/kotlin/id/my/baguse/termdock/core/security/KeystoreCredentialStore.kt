package id.my.baguse.termdock.core.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import id.my.baguse.termdock.core.common.AppDispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [CredentialStore] backed by Android Keystore AES-256-GCM encryption.
 * Encrypted blobs are stored in `noBackupFilesDir` so they are excluded from Android Backup.
 */
class KeystoreCredentialStore(
    context: Context,
    private val dispatchers: AppDispatchers,
) : CredentialStore {

    private val credentialsDir = File(context.noBackupFilesDir, "credentials").apply { mkdirs() }
    private val ioMutex = Mutex()

    override suspend fun saveSecret(id: String, secret: ByteArray) {
        ioMutex.withLock {
            withContext(dispatchers.io) {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
                val iv = cipher.iv
                val ciphertext = cipher.doFinal(secret)

                val target = secretFile(id)
                val temp = File(credentialsDir, "${target.name}.tmp")
                temp.outputStream().use { out ->
                    out.write(iv.size)
                    out.write(iv)
                    out.write(ciphertext)
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            }
        }
    }

    override suspend fun getSecret(id: String): ByteArray? = ioMutex.withLock {
        withContext(dispatchers.io) {
            val file = secretFile(id)
            if (!file.exists()) return@withContext null

            val bytes = file.readBytes()
            if (bytes.isEmpty()) return@withContext null

            val ivLen = bytes[0].toInt() and 0xFF
            if (bytes.size <= 1 + ivLen) return@withContext null

            val iv = bytes.copyOfRange(1, 1 + ivLen)
            val ciphertext = bytes.copyOfRange(1 + ivLen, bytes.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        }
    }

    override suspend fun deleteSecret(id: String) {
        ioMutex.withLock {
            withContext(dispatchers.io) {
                secretFile(id).delete()
            }
        }
    }

    private fun secretFile(id: String): File {
        val safeName = id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(credentialsDir, "$safeName.enc")
    }

    @Synchronized
    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUnlockedDeviceRequired(true)
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        // Preserved for backwards compatibility with credentials encrypted in earlier releases.
        const val KEY_ALIAS = "ssh_workspace_master_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
