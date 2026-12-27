package com.baguse.sshworkspace.ssh.implementation

import com.baguse.sshworkspace.core.common.SshError
import com.baguse.sshworkspace.core.common.SshException
import com.baguse.sshworkspace.ssh.api.HostKeyVerificationResult
import com.baguse.sshworkspace.ssh.api.HostKeyVerifier
import kotlinx.coroutines.runBlocking
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.common.SecurityUtils
import java.security.PublicKey
import net.schmizz.sshj.transport.verification.HostKeyVerifier as SshjVerifier

/**
 * Bridges SSHJ host key verification to the app's [HostKeyVerifier] policy.
 * Never silently accepts mismatched host keys.
 */
internal class SshjHostKeyVerifierAdapter(
    private val delegate: HostKeyVerifier,
    private val onUnknownHost: suspend (hostname: String, port: Int, algorithm: String, fingerprint: String) -> Boolean,
) : SshjVerifier {

    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
        val algorithm = KeyType.fromKey(key).toString()
        val fingerprint = SecurityUtils.getFingerprint(key)

        return runBlocking {
            when (val result = delegate.verify(hostname, port, algorithm, fingerprint)) {
                is HostKeyVerificationResult.Trusted -> true
                is HostKeyVerificationResult.Mismatch -> throw SshException(
                    SshError.HostKeyMismatch(
                        hostname = hostname,
                        port = port,
                        expectedFingerprint = result.expectedFingerprint,
                        actualFingerprint = result.actualFingerprint,
                    ),
                )

                is HostKeyVerificationResult.UnknownHost -> {
                    val accepted = onUnknownHost(hostname, port, algorithm, fingerprint)
                    if (accepted) {
                        delegate.trustHost(hostname, port, algorithm, fingerprint)
                    }
                    accepted
                }
            }
        }
    }

    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
}
