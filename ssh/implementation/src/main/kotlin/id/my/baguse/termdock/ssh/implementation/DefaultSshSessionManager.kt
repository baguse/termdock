package id.my.baguse.termdock.ssh.implementation

import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.TransportConfig
import id.my.baguse.termdock.ssh.api.HostKeyVerifier
import id.my.baguse.termdock.ssh.api.SshSession
import id.my.baguse.termdock.ssh.api.SshSessionManager
import id.my.baguse.termdock.ssh.api.SshSessionSnapshot
import id.my.baguse.termdock.ssh.api.SshSessionState
import id.my.baguse.termdock.transport.api.SshTransportConfig
import id.my.baguse.termdock.transport.api.SshTransportProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.method.AuthKeyboardInteractive
import net.schmizz.sshj.userauth.method.AuthPassword
import net.schmizz.sshj.userauth.method.PasswordResponseProvider
import net.schmizz.sshj.userauth.password.PasswordUtils
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.StringReader
import java.security.Security
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Provides decrypted credentials on demand without leaking them into Room or logs.
 */
fun interface SecretResolver {
    suspend fun resolve(credentialId: String): ByteArray?
}

/**
 * Prompts the user when connecting to an unknown host key.
 */
fun interface UnknownHostPrompt {
    suspend fun confirmTrust(
        hostname: String,
        port: Int,
        algorithm: String,
        fingerprint: String,
    ): Boolean
}

class DefaultSshSessionManager(
    private val serverRepository: ServerRepository,
    private val transportProviders: List<SshTransportProvider>,
    private val hostKeyVerifier: HostKeyVerifier,
    private val secretResolver: SecretResolver,
    private val unknownHostPrompt: UnknownHostPrompt,
    private val dispatchers: AppDispatchers,
) : SshSessionManager {

    private val sessions = ConcurrentHashMap<String, SshjSession>()
    private val snapshots = MutableStateFlow<List<SshSessionSnapshot>>(emptyList())

    init {
        ensureFullBouncyCastleRegistered()
    }

    override suspend fun connect(profileId: String): SshSession {
        val profile = serverRepository.getServer(profileId)
            ?: throw SshException(SshError.Unknown("Server profile not found: $profileId"))
        return connectWithProfile(profile)
    }

    private class JumpChainContext(
        val visitedProfileIds: Set<String>,
    ) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<JumpChainContext>
    }

    suspend fun connectWithProfile(profile: SshConnectionProfile): SshSession {
        val existingChain = coroutineContext[JumpChainContext]?.visitedProfileIds.orEmpty()
        if (profile.id in existingChain) {
            throw SshException(
                SshError.ProxyConnectionFailed(
                    providerId = "ssh-jump",
                    reason = "Jump host cycle detected involving ${profile.name}",
                ),
            )
        }
        if (existingChain.size >= MAX_JUMP_DEPTH) {
            throw SshException(
                SshError.ProxyConnectionFailed(
                    providerId = "ssh-jump",
                    reason = "Maximum jump host depth ($MAX_JUMP_DEPTH) exceeded",
                ),
            )
        }
        return withContext(dispatchers.io + JumpChainContext(existingChain + profile.id)) {
            val transportConfig = profile.toTransportConfig()
            val provider = transportProviders.firstOrNull { it.supports(transportConfig) }
                ?: throw SshException(
                    SshError.ProxyConnectionFailed(
                        providerId = profile.transport::class.simpleName ?: "unknown",
                        reason = "No transport provider registered for ${profile.transport}",
                    ),
                )

            ConnectionLogBuffer.log("SSH", "Connecting ${profile.username}@${profile.hostname}:${profile.port} via ${provider.id}")
            val transport = provider.connect(transportConfig)
            val client = SSHClient(DefaultConfig())
            client.connectTimeout = profile.connectTimeoutMs
            client.timeout = profile.connectTimeoutMs
            client.socketFactory = SshTransportSocketFactory(transport)
            client.addHostKeyVerifier(
                SshjHostKeyVerifierAdapter(
                    delegate = hostKeyVerifier,
                    onUnknownHost = { host, port, algo, fp ->
                        unknownHostPrompt.confirmTrust(host, port, algo, fp)
                    },
                ),
            )
            client.connection.keepAlive.keepAliveInterval = profile.keepAliveIntervalSeconds

            try {
                ConnectionLogBuffer.log("SSH", "Starting SSH handshake...")
                client.connect(profile.hostname, profile.port)
                ConnectionLogBuffer.log("SSH", "Handshake complete, authenticating (${profile.authentication::class.simpleName})...")
                authenticate(client, profile)
                ConnectionLogBuffer.log("SSH", "Authenticated and connected")
            } catch (e: CancellationException) {
                runCatching { client.close() }
                runCatching { transport.close() }
                throw e
            } catch (e: SshException) {
                ConnectionLogBuffer.log("SSH", "Failed: ${e.message}")
                runCatching { client.close() }
                runCatching { transport.close() }
                throw e
            } catch (e: UserAuthException) {
                val allowed = runCatching { client.userAuth.allowedMethods }.getOrNull()
                ConnectionLogBuffer.log("SSH", "Auth failed: ${e.message} (server allowed: $allowed)")
                runCatching { client.close() }
                runCatching { transport.close() }
                throw SshException(SshError.AuthenticationFailed(e.message), cause = e)
            } catch (e: Exception) {
                ConnectionLogBuffer.log("SSH", "Error: ${e.message}")
                runCatching { client.close() }
                runCatching { transport.close() }
                val rootSsh = e.findSshException()
                if (rootSsh != null) throw rootSsh
                throw SshException(SshError.Unknown("SSH connection failed: ${e.message}", e), cause = e)
            }

            val sessionId = UUID.randomUUID().toString()
            val session = SshjSession(
                sessionId = sessionId,
                profileId = profile.id,
                client = client,
                transport = transport,
                dispatchers = dispatchers,
                onDisconnect = { id ->
                    sessions.remove(id)
                    publishSnapshots()
                },
            )
            sessions[sessionId] = session
            publishSnapshots()
            session
        }
    }

    override suspend fun disconnect(sessionId: String) {
        val session = sessions.remove(sessionId) ?: return
        publishSnapshots()
        session.disconnect()
    }

    override fun getSession(sessionId: String): SshSession? = sessions[sessionId]

    override fun observeSessions(): Flow<List<SshSessionSnapshot>> = snapshots.asStateFlow()

    private suspend fun authenticate(client: SSHClient, profile: SshConnectionProfile) {
        when (val auth = profile.authentication) {
            is AuthenticationConfig.Password -> {
                val passwordBytes = secretResolver.resolve(auth.credentialId)
                    ?: throw SshException(SshError.AuthenticationFailed("Missing password credential"))
                val charBuf = Charsets.UTF_8.decode(java.nio.ByteBuffer.wrap(passwordBytes))
                val passwordChars = CharArray(charBuf.remaining()).also { charBuf.get(it) }
                passwordBytes.fill(0)
                if (charBuf.hasArray()) charBuf.array().fill('\u0000')
                try {
                    client.auth(
                        profile.username,
                        AuthPassword(PasswordUtils.createOneOff(passwordChars.copyOf())),
                        AuthKeyboardInteractive(
                            PasswordResponseProvider(PasswordUtils.createOneOff(passwordChars.copyOf())),
                        ),
                    )
                } finally {
                    passwordChars.fill('\u0000')
                }
            }

            is AuthenticationConfig.PrivateKey -> {
                val keyBytes = secretResolver.resolve(auth.keyId)
                    ?: throw SshException(SshError.AuthenticationFailed("Missing private key"))
                val privateKeyPem = keyBytes.toString(Charsets.UTF_8)
                keyBytes.fill(0)
                val passphraseBytes = auth.passphraseCredentialId?.let { secretResolver.resolve(it) }
                val passphraseChars = passphraseBytes?.let { bytes ->
                    val buf = Charsets.UTF_8.decode(java.nio.ByteBuffer.wrap(bytes))
                    CharArray(buf.remaining()).also { buf.get(it) }.also {
                        bytes.fill(0)
                        if (buf.hasArray()) buf.array().fill('\u0000')
                    }
                }
                val keyProvider = try {
                    if (passphraseChars != null) {
                        client.loadKeys(privateKeyPem, null, PasswordUtils.createOneOff(passphraseChars.copyOf()))
                    } else {
                        client.loadKeys(privateKeyPem, null, null)
                    }
                } finally {
                    passphraseChars?.fill('\u0000')
                }
                client.authPublickey(profile.username, keyProvider)
            }

            is AuthenticationConfig.Agent -> {
                throw SshException(SshError.AuthenticationFailed("SSH agent authentication is not yet supported"))
            }
        }
    }

    private fun SshConnectionProfile.toTransportConfig(): SshTransportConfig =
        when (val t = transport) {
            is TransportConfig.Direct -> SshTransportConfig.DirectTcp(
                hostname = hostname,
                port = port,
                connectTimeoutMs = connectTimeoutMs,
            )

            is TransportConfig.Cloudflared -> SshTransportConfig.Cloudflared(
                hostname = t.hostname,
                connectorId = t.connectorId,
                connectTimeoutMs = connectTimeoutMs,
            )

            is TransportConfig.Socks5 -> SshTransportConfig.Socks5(
                proxyHost = t.proxyHost,
                proxyPort = t.proxyPort,
                targetHost = hostname,
                targetPort = port,
                connectTimeoutMs = connectTimeoutMs,
            )

            is TransportConfig.HttpConnect -> SshTransportConfig.HttpConnect(
                proxyHost = t.proxyHost,
                proxyPort = t.proxyPort,
                targetHost = hostname,
                targetPort = port,
                connectTimeoutMs = connectTimeoutMs,
            )

            is TransportConfig.JumpHost -> SshTransportConfig.JumpHost(
                jumpProfileId = t.jumpProfileId,
                targetHost = hostname,
                targetPort = port,
                connectTimeoutMs = connectTimeoutMs,
            )
        }

    private fun publishSnapshots() {
        snapshots.value = sessions.values.map {
            SshSessionSnapshot(
                sessionId = it.sessionId,
                profileId = it.profileId,
                state = it.state.value,
            )
        }
    }

    private fun Throwable.findSshException(): SshException? {
        var cur: Throwable? = this
        while (cur != null) {
            if (cur is SshException) return cur
            cur = cur.cause
        }
        return null
    }

    companion object {
        private const val MAX_JUMP_DEPTH = 5
        @Volatile
        private var bcInitialized = false

        fun ensureFullBouncyCastleRegistered() {
            if (bcInitialized) return
            synchronized(this) {
                if (bcInitialized) return
                Security.removeProvider("BC")
                Security.insertProviderAt(BouncyCastleProvider(), 1)
                SecurityUtils.setRegisterBouncyCastle(false)
                bcInitialized = true
            }
        }
    }
}
