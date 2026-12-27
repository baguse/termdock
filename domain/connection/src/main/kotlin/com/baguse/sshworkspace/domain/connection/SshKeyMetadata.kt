package com.baguse.sshworkspace.domain.connection

import kotlinx.coroutines.flow.Flow

data class SshKeyMetadata(
    val id: String,
    val name: String,
    val algorithm: String,
    val credentialId: String,
    val passphraseCredentialId: String? = null,
    val createdAt: Long,
)

interface SshKeyRepository {
    fun observeKeys(): Flow<List<SshKeyMetadata>>
    suspend fun getKey(id: String): SshKeyMetadata?
    suspend fun upsertKey(key: SshKeyMetadata)
    suspend fun deleteKey(id: String)
}
