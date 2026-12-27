package com.baguse.sshworkspace.core.security

/**
 * Securely stores sensitive credentials (passwords, passphrases, private keys) outside Room.
 */
interface CredentialStore {
    suspend fun saveSecret(id: String, secret: ByteArray)
    suspend fun getSecret(id: String): ByteArray?
    suspend fun deleteSecret(id: String)
}
