package id.my.baguse.termdock.feature.settings

import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.RSAKeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.RSAKeyGenerationParameters
import org.bouncycastle.crypto.params.RSAKeyParameters
import org.bouncycastle.crypto.params.RSAPrivateCrtKeyParameters
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil
import org.bouncycastle.crypto.util.OpenSSHPublicKeyUtil
import org.bouncycastle.util.io.pem.PemObject
import org.bouncycastle.util.io.pem.PemReader
import org.bouncycastle.util.io.pem.PemWriter
import java.io.StringReader
import java.io.StringWriter
import java.math.BigInteger
import java.security.SecureRandom
import java.util.Base64

enum class GeneratedKeyAlgorithm(val label: String) {
    ED25519("Ed25519"),
    RSA_4096("RSA-4096"),
}

data class GeneratedKeyPair(
    val algorithm: String,
    val privateKeyPem: String,
    val publicKeyOpenSsh: String,
)

object SshKeyGenerator {

    fun generate(
        algorithm: GeneratedKeyAlgorithm,
        comment: String = "termdock",
    ): GeneratedKeyPair {
        val random = SecureRandom()
        val keyPair = when (algorithm) {
            GeneratedKeyAlgorithm.ED25519 -> {
                Ed25519KeyPairGenerator().apply {
                    init(Ed25519KeyGenerationParameters(random))
                }.generateKeyPair()
            }

            GeneratedKeyAlgorithm.RSA_4096 -> {
                RSAKeyPairGenerator().apply {
                    init(
                        RSAKeyGenerationParameters(
                            BigInteger.valueOf(0x10001),
                            random,
                            4096,
                            80,
                        ),
                    )
                }.generateKeyPair()
            }
        }

        val pubBytes = OpenSSHPublicKeyUtil.encodePublicKey(keyPair.public)
        val pubPrefix = when (algorithm) {
            GeneratedKeyAlgorithm.ED25519 -> "ssh-ed25519"
            GeneratedKeyAlgorithm.RSA_4096 -> "ssh-rsa"
        }
        val safeComment = sanitizeComment(comment)
        val publicKeyOpenSsh = "$pubPrefix ${Base64.getEncoder().encodeToString(pubBytes)} $safeComment"

        val privBytes = OpenSSHPrivateKeyUtil.encodePrivateKey(keyPair.private)
        val privateKeyPem = StringWriter().use { sw ->
            PemWriter(sw).use { pw ->
                pw.writeObject(PemObject("OPENSSH PRIVATE KEY", privBytes))
            }
            sw.toString()
        }

        return GeneratedKeyPair(
            algorithm = algorithm.label,
            privateKeyPem = privateKeyPem,
            publicKeyOpenSsh = publicKeyOpenSsh,
        )
    }

    fun extractOpenSshPublicKey(
        privateKeyPem: String,
        comment: String = "termdock",
    ): String? = runCatching {
        val pemObj = PemReader(StringReader(privateKeyPem)).use { it.readPemObject() } ?: return null
        val params = OpenSSHPrivateKeyUtil.parsePrivateKeyBlob(pemObj.content)
        val (prefix, pubParams) = when (params) {
            is Ed25519PrivateKeyParameters -> "ssh-ed25519" to params.generatePublicKey()
            is RSAPrivateCrtKeyParameters -> "ssh-rsa" to RSAKeyParameters(false, params.modulus, params.publicExponent)
            else -> return null
        }
        val pubBytes = OpenSSHPublicKeyUtil.encodePublicKey(pubParams)
        val safeComment = sanitizeComment(comment)
        "$prefix ${Base64.getEncoder().encodeToString(pubBytes)} $safeComment"
    }.getOrNull()

    private fun sanitizeComment(comment: String): String =
        comment.replace(Regex("[\\r\\n\\u0000-\\u001F\\u007F]"), " ").trim().ifEmpty { "termdock" }
}
