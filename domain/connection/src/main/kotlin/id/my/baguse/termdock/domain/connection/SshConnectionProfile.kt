package id.my.baguse.termdock.domain.connection

import kotlinx.serialization.Serializable

@Serializable
data class SshConnectionProfile(
    val id: String,
    val name: String,
    val hostname: String,
    val port: Int = 22,
    val username: String,
    val authentication: AuthenticationConfig,
    val transport: TransportConfig = TransportConfig.Direct,
    val groupId: String? = null,
    val tags: List<String> = emptyList(),
    val description: String = "",
    val connectTimeoutMs: Int = 15_000,
    val keepAliveIntervalSeconds: Int = 30,
    val terminalSettings: TerminalSettings? = null,
    val isFavorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
sealed interface AuthenticationConfig {
    @Serializable
    data class Password(
        val credentialId: String,
    ) : AuthenticationConfig

    @Serializable
    data class PrivateKey(
        val keyId: String,
        val passphraseCredentialId: String? = null,
    ) : AuthenticationConfig

    @Serializable
    data class Agent(
        val agentId: String,
    ) : AuthenticationConfig
}

@Serializable
sealed interface TransportConfig {
    @Serializable
    data object Direct : TransportConfig

    @Serializable
    data class Cloudflared(
        val hostname: String,
        val connectorId: String? = null,
    ) : TransportConfig

    @Serializable
    data class Socks5(
        val proxyHost: String,
        val proxyPort: Int,
    ) : TransportConfig

    @Serializable
    data class HttpConnect(
        val proxyHost: String,
        val proxyPort: Int,
    ) : TransportConfig

    @Serializable
    data class JumpHost(
        val jumpProfileId: String,
    ) : TransportConfig
}

@Serializable
data class PortForwardPreset(
    val id: String,
    val mode: String,
    val bindPort: Int,
    val destHost: String = "127.0.0.1",
    val destPort: Int = 0,
) {
    fun label(): String = when (mode) {
        "D" -> "D :$bindPort"
        "R" -> "R :$bindPort → $destHost:$destPort"
        else -> "L :$bindPort → $destHost:$destPort"
    }
}

@Serializable
data class TerminalSettings(
    val fontSizeSp: Float = 13f,
    val fontFamily: String = "monospace",
    val scrollbackLines: Int = 5_000,
    val cursorBlinking: Boolean = true,
    val themeId: String = "dark-high-contrast",
    val startupCommand: String? = null,
    val portForwardPresets: List<PortForwardPreset> = emptyList(),
)

data class ServerGroup(
    val id: String,
    val name: String,
    val sortOrder: Int = 0,
)

/**
 * Describes a network transport capability available in the current edition.
 */
data class NetworkConnector(
    val id: String,
    val displayName: String,
    val isBundled: Boolean,
)

/**
 * Edition-specific registry of available network connectors (Standard vs Extended).
 */
interface ConnectorRegistry {
    fun availableConnectors(): List<NetworkConnector>
}
