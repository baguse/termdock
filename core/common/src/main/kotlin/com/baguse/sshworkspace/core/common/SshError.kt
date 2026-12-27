package com.baguse.sshworkspace.core.common

/**
 * Structured error categories for SSH connections, transports, and authentication.
 */
sealed interface SshError {
    data class DnsResolutionFailed(val hostname: String) : SshError
    data class ConnectionTimeout(val hostname: String, val port: Int) : SshError
    data class AuthenticationFailed(val reason: String? = null) : SshError
    data class HostKeyMismatch(
        val hostname: String,
        val port: Int,
        val expectedFingerprint: String,
        val actualFingerprint: String,
    ) : SshError

    data object NetworkUnavailable : SshError
    data class ProxyConnectionFailed(val providerId: String, val reason: String? = null) : SshError
    data class CloudflareAuthenticationRequired(val authUrl: String) : SshError
    data class ConnectionLost(val reason: String? = null) : SshError
    data class Unknown(val message: String, val cause: Throwable? = null) : SshError
}

class SshException(
    val error: SshError,
    message: String = error.toString(),
    cause: Throwable? = null,
) : Exception(message, cause)
