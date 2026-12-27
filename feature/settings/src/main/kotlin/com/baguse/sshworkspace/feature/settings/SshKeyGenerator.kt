package com.baguse.sshworkspace.feature.settings

import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.RSAKeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.RSAKeyGenerationParameters
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil
import org.bouncycastle.crypto.util.OpenSSHPublicKeyUtil
import org.bouncycastle.util.io.pem.PemObject
import org.bouncycastle.util.io.pem.PemWriter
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
        comment: String = "android-ssh-workspace",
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
        val publicKeyOpenSsh = "$pubPrefix ${Base64.getEncoder().encodeToString(pubBytes)} $comment"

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
}
