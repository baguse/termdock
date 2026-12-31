package id.my.baguse.termdock.ssh.implementation

import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.ssh.api.HostKeyVerificationResult
import id.my.baguse.termdock.ssh.api.HostKeyVerifier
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
            ConnectionLogBuffer.log("SSH", "Verifying host key ($algorithm)")
            when (val result = delegate.verify(hostname, port, algorithm, fingerprint)) {
                is HostKeyVerificationResult.Trusted -> {
                    ConnectionLogBuffer.log("SSH", "Host key trusted (known)")
                    true
                }
                is HostKeyVerificationResult.Mismatch -> {
                    ConnectionLogBuffer.log("SSH", "Host key mismatch!")
                    throw SshException(
                        SshError.HostKeyMismatch(
                            hostname = hostname,
                            port = port,
                            expectedFingerprint = result.expectedFingerprint,
                            actualFingerprint = result.actualFingerprint,
                        ),
                    )
                }

                is HostKeyVerificationResult.UnknownHost -> {
                    ConnectionLogBuffer.log("SSH", "Prompting user to trust unknown host key...")
                    val accepted = onUnknownHost(hostname, port, algorithm, fingerprint)
                    ConnectionLogBuffer.log("SSH", if (accepted) "Host key accepted by user" else "Host key rejected by user")
                    if (accepted) {
                        delegate.trustHost(hostname, port, algorithm, fingerprint)
                    }
                    accepted
                }
            }
        }
    }

    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> =
        runBlocking { delegate.findKnownAlgorithms(hostname, port) }
}
