package id.my.baguse.termdock.feature.settings

import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class BackupSnippetDto(
    val id: String,
    val name: String,
    val command: String,
    val category: String = "General",
    val isFavorite: Boolean = false,
    val requiresConfirmation: Boolean = false,
)

@Serializable
data class BackupSshKeyDto(
    val id: String,
    val name: String,
    val algorithm: String,
    val credentialId: String,
    val passphraseCredentialId: String? = null,
    val createdAt: Long,
    val privateKeyBase64: String,
    val passphraseBase64: String? = null,
)

@Serializable
data class BackupCredentialDto(
    val credentialId: String,
    val secretBase64: String,
)

@Serializable
data class BackupKnownHostDto(
    val hostname: String,
    val port: Int,
    val algorithm: String,
    val fingerprint: String,
    val trustedAt: Long,
)

@Serializable
data class TermdockBackupBundle(
    val version: Int = 2,
    val createdAt: Long = System.currentTimeMillis(),
    val servers: List<SshConnectionProfile> = emptyList(),
    val snippets: List<BackupSnippetDto> = emptyList(),
    val sshKeys: List<BackupSshKeyDto> = emptyList(),
    val credentials: List<BackupCredentialDto> = emptyList(),
    val knownHosts: List<BackupKnownHostDto> = emptyList(),
)

object BackupCrypto {
    private val MAGIC_V1 = byteArrayOf('T'.code.toByte(), 'D'.code.toByte(), 'K'.code.toByte(), 'B'.code.toByte())
    private val MAGIC_V2 = byteArrayOf('T'.code.toByte(), 'D'.code.toByte(), 'K'.code.toByte(), '2'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS_V1 = 100_000
    private const val ITERATIONS_V2 = 600_000
    const val MIN_PASSPHRASE_LENGTH = 8
    private val json = Json { ignoreUnknownKeys = true }

    fun encrypt(bundle: TermdockBackupBundle, passphrase: String): ByteArray {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        val payload = json.encodeToString(bundle).toByteArray(Charsets.UTF_8)
        return try {
            val rng = SecureRandom()
            val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
            val iv = ByteArray(IV_LEN).also(rng::nextBytes)
            val key = deriveKey(passphrase, salt, ITERATIONS_V2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            }
            val encrypted = cipher.doFinal(payload)
            ByteArray(MAGIC_V2.size + SALT_LEN + IV_LEN + encrypted.size).apply {
                System.arraycopy(MAGIC_V2, 0, this, 0, MAGIC_V2.size)
                System.arraycopy(salt, 0, this, MAGIC_V2.size, SALT_LEN)
                System.arraycopy(iv, 0, this, MAGIC_V2.size + SALT_LEN, IV_LEN)
                System.arraycopy(encrypted, 0, this, MAGIC_V2.size + SALT_LEN + IV_LEN, encrypted.size)
            }
        } finally {
            payload.fill(0)
        }
    }

    fun decrypt(bytes: ByteArray, passphrase: String): TermdockBackupBundle {
        require(passphrase.isNotEmpty()) { "Passphrase cannot be empty" }
        val headerSize = MAGIC_V2.size + SALT_LEN + IV_LEN
        require(bytes.size > headerSize) { "Invalid backup file" }
        val magic = bytes.copyOfRange(0, MAGIC_V2.size)
        val iterations = when {
            magic.contentEquals(MAGIC_V2) -> ITERATIONS_V2
            magic.contentEquals(MAGIC_V1) -> ITERATIONS_V1
            else -> throw IllegalArgumentException("Not a Termdock backup file")
        }
        val salt = bytes.copyOfRange(MAGIC_V2.size, MAGIC_V2.size + SALT_LEN)
        val iv = bytes.copyOfRange(MAGIC_V2.size + SALT_LEN, headerSize)
        val ciphertext = bytes.copyOfRange(headerSize, bytes.size)
        val key = deriveKey(passphrase, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        val plainBytes = cipher.doFinal(ciphertext)
        return try {
            val plain = plainBytes.toString(Charsets.UTF_8)
            json.decodeFromString(plain)
        } finally {
            plainBytes.fill(0)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val secretBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return try {
            SecretKeySpec(secretBytes, "AES")
        } finally {
            secretBytes.fill(0)
        }
    }
}
