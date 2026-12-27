package com.baguse.sshworkspace.feature.settings

import org.junit.Assert.assertTrue
import org.junit.Test

class SshKeyGeneratorTest {

    @Test
    fun generatesValidOpenSshEd25519KeyPair() {
        val pair = SshKeyGenerator.generate(GeneratedKeyAlgorithm.ED25519, comment = "test@android")
        assertTrue(pair.publicKeyOpenSsh.startsWith("ssh-ed25519 "))
        assertTrue(pair.publicKeyOpenSsh.endsWith(" test@android"))
        assertTrue(pair.privateKeyPem.contains("BEGIN OPENSSH PRIVATE KEY"))
        assertTrue(pair.privateKeyPem.contains("END OPENSSH PRIVATE KEY"))
    }
}
