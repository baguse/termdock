package id.my.baguse.termdock.core.database.repository

import id.my.baguse.termdock.core.database.dao.KnownHostDao
import id.my.baguse.termdock.core.database.entity.KnownHostEntity
import id.my.baguse.termdock.ssh.api.HostKeyVerificationResult
import id.my.baguse.termdock.ssh.api.HostKeyVerifier
import id.my.baguse.termdock.ssh.api.TrustedHost
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

        return if (existing.algorithm == algorithm && existing.fingerprint == fingerprint) {
            HostKeyVerificationResult.Trusted
        } else {
            HostKeyVerificationResult.Mismatch(
                expectedFingerprint = "${existing.algorithm} ${existing.fingerprint}",
                actualFingerprint = "$algorithm $fingerprint",
            )
        }
    }

    override suspend fun findKnownAlgorithms(hostname: String, port: Int): List<String> =
        listOfNotNull(dao.getKnownHost(hostname, port)?.algorithm)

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

    override fun observeKnownHosts(): Flow<List<TrustedHost>> =
        dao.observeKnownHosts().map { list ->
            list.map {
                TrustedHost(
                    hostname = it.hostname,
                    port = it.port,
                    algorithm = it.algorithm,
                    fingerprint = it.fingerprint,
                    trustedAt = it.trustedAt,
                )
            }
        }

    override suspend fun removeKnownHost(hostname: String, port: Int) {
        dao.deleteKnownHost(hostname, port)
    }
}
