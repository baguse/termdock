package com.baguse.sshworkspace.core.database.repository

import com.baguse.sshworkspace.core.database.dao.KnownHostDao
import com.baguse.sshworkspace.core.database.entity.KnownHostEntity
import com.baguse.sshworkspace.ssh.api.HostKeyVerificationResult
import com.baguse.sshworkspace.ssh.api.HostKeyVerifier

internal class RoomHostKeyVerifier(
    private val dao: KnownHostDao,
) : HostKeyVerifier {

    override suspend fun verify(
        hostname: String,
        port: Int,
        algorithm: String,
        fingerprint: String,
    ): HostKeyVerificationResult {
        val existing = dao.getKnownHost(hostname, port)
            ?: return HostKeyVerificationResult.UnknownHost(fingerprint = fingerprint, algorithm = algorithm)

        return if (existing.fingerprint == fingerprint) {
            HostKeyVerificationResult.Trusted
        } else {
            HostKeyVerificationResult.Mismatch(
                expectedFingerprint = existing.fingerprint,
                actualFingerprint = fingerprint,
            )
        }
    }

    override suspend fun trustHost(
        hostname: String,
        port: Int,
        algorithm: String,
        fingerprint: String,
    ) {
        dao.upsertKnownHost(
            KnownHostEntity(
                hostname = hostname,
                port = port,
                algorithm = algorithm,
                fingerprint = fingerprint,
                trustedAt = System.currentTimeMillis(),
            ),
        )
    }
}
