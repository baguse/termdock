package id.my.baguse.termdock.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.security.CredentialStore
import id.my.baguse.termdock.domain.connection.AuthenticationConfig
import id.my.baguse.termdock.domain.connection.ServerRepository
import id.my.baguse.termdock.domain.connection.SshConnectionProfile
import id.my.baguse.termdock.domain.connection.SshKeyMetadata
import id.my.baguse.termdock.domain.connection.SshKeyRepository
import id.my.baguse.termdock.domain.workspace.CommandSnippet
import id.my.baguse.termdock.domain.workspace.SnippetRepository
import id.my.baguse.termdock.ssh.api.HostKeyVerifier
import id.my.baguse.termdock.ssh.api.SshSessionManager
import id.my.baguse.termdock.ssh.api.TrustedHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val keys: List<SshKeyMetadata> = emptyList(),
    val servers: List<SshConnectionProfile> = emptyList(),
    val knownHosts: List<TrustedHost> = emptyList(),
    val lastGeneratedPublicKey: String? = null,
    val isGeneratingKey: Boolean = false,
    val isPushingKey: Boolean = false,
    val keyActionMessage: String? = null,
)

class SettingsViewModel(
    private val preferencesRepository: TerminalPreferencesRepository,
    private val sshKeyRepository: SshKeyRepository,
    private val serverRepository: ServerRepository,
    private val snippetRepository: SnippetRepository,
    private val sshSessionManager: SshSessionManager,
    private val hostKeyVerifier: HostKeyVerifier,
    private val credentialStore: CredentialStore,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    private val lastPublicKey = MutableStateFlow<String?>(null)
    private val generating = MutableStateFlow(false)
    private val pushing = MutableStateFlow(false)
    private val actionMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferences,
        sshKeyRepository.observeKeys(),
        serverRepository.observeServers(),
        hostKeyVerifier.observeKnownHosts(),
        lastPublicKey,
        generating,
        pushing,
        actionMessage,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        SettingsUiState(
            preferences = values[0] as AppPreferences,
            keys = values[1] as List<SshKeyMetadata>,
            servers = values[2] as List<SshConnectionProfile>,
            knownHosts = values[3] as List<TrustedHost>,
            lastGeneratedPublicKey = values[4] as String?,
            isGeneratingKey = values[5] as Boolean,
            isPushingKey = values[6] as Boolean,
            keyActionMessage = values[7] as String?,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setFontSizeSp(sizeSp: Float) {
        viewModelScope.launch { preferencesRepository.setFontSizeSp(sizeSp) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDarkTheme(enabled) }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBiometricLockEnabled(enabled) }
    }

    fun setTerminalThemeId(themeId: String) {
        viewModelScope.launch { preferencesRepository.setTerminalThemeId(themeId) }
    }

    fun setExtraKeysPreset(preset: String) {
        viewModelScope.launch { preferencesRepository.setExtraKeysPreset(preset) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setKeepScreenOn(enabled) }
    }

    fun setHapticKeyFeedback(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setHapticKeyFeedback(enabled) }
    }

    fun generateKey(name: String, algorithm: GeneratedKeyAlgorithm) {
        if (generating.value) return
        viewModelScope.launch {
            generating.value = true
            actionMessage.value = null
            try {
                val pair = withContext(dispatchers.default) {
                    SshKeyGenerator.generate(algorithm, comment = name.ifBlank { "termdock" })
                }
                val credId = "key-${UUID.randomUUID()}"
                credentialStore.saveSecret(credId, pair.privateKeyPem.toByteArray(Charsets.UTF_8))
                sshKeyRepository.upsertKey(
                    SshKeyMetadata(
                        id = UUID.randomUUID().toString(),
                        name = name.ifBlank { "${algorithm.label} Key" },
                        algorithm = pair.algorithm,
                        credentialId = credId,
                        passphraseCredentialId = null,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                lastPublicKey.value = pair.publicKeyOpenSsh
                actionMessage.value = "Generated ${pair.algorithm} key."
            } finally {
                generating.value = false
            }
        }
    }

    suspend fun extractPublicKey(key: SshKeyMetadata): String? {
        val raw = credentialStore.getSecret(key.credentialId) ?: return null
        val pem = raw.toString(Charsets.UTF_8)
        raw.fill(0)
        return SshKeyGenerator.extractOpenSshPublicKey(pem, comment = key.name.ifBlank { "termdock" })
    }

    fun copyAndShowPublicKey(key: SshKeyMetadata, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val pub = withContext(dispatchers.default) { extractPublicKey(key) }
            if (pub != null) {
                lastPublicKey.value = pub
                actionMessage.value = "Public key copied for ${key.name}."
                onReady(pub)
            } else {
                actionMessage.value = "Unable to derive OpenSSH public key for ${key.name}."
            }
        }
    }

    fun pushKeyToServer(key: SshKeyMetadata, server: SshConnectionProfile) {
        if (pushing.value) return
        viewModelScope.launch {
            pushing.value = true
            actionMessage.value = null
            try {
                val pub = withContext(dispatchers.default) { extractPublicKey(key) }
                if (pub == null) {
                    actionMessage.value = "Cannot derive public key for ${key.name}."
                    return@launch
                }
                val existingSnapshot = sshSessionManager.observeSessions().firstOrNull()
                    ?.firstOrNull { it.profileId == server.id }
                val existingSession = existingSnapshot?.let { sshSessionManager.getSession(it.sessionId) }
                val session = existingSession ?: sshSessionManager.connect(server.id)
                val escapedPub = pub.replace("'", "'\"'\"'")
                val cmd = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && " +
                    "(grep -qxF '$escapedPub' ~/.ssh/authorized_keys 2>/dev/null || " +
                    "printf '%s\\n' '$escapedPub' >> ~/.ssh/authorized_keys) && " +
                    "chmod 600 ~/.ssh/authorized_keys"
                val result = session.executeCommand(cmd, timeoutMs = 15_000)
                if (existingSession == null) {
                    runCatching { sshSessionManager.disconnect(session.sessionId) }
                }
                actionMessage.value = if (result.exitCode == 0) {
                    "Pushed ${key.name} to ${server.name}."
                } else {
                    "Push failed (exit ${result.exitCode}): ${result.stderr.ifBlank { result.stdout }}"
                }
            } catch (e: Exception) {
                actionMessage.value = "Push failed: ${e.message}"
            } finally {
                pushing.value = false
            }
        }
    }

    fun deleteKey(key: SshKeyMetadata) {
        viewModelScope.launch {
            credentialStore.deleteSecret(key.credentialId)
            key.passphraseCredentialId?.let { credentialStore.deleteSecret(it) }
            sshKeyRepository.deleteKey(key.id)
        }
    }

    fun removeKnownHost(host: TrustedHost) {
        viewModelScope.launch {
            hostKeyVerifier.removeKnownHost(host.hostname, host.port)
            actionMessage.value = "Removed trusted host ${host.hostname}:${host.port}."
        }
    }

    fun exportBackup(
        passphrase: String,
        includeCredentials: Boolean = true,
        onEncrypted: (ByteArray) -> Unit,
    ) {
        viewModelScope.launch {
            runCatching {
                val servers = serverRepository.observeServers().firstOrNull().orEmpty()
                val snippets = snippetRepository.observeSnippets().firstOrNull().orEmpty().map {
                    BackupSnippetDto(
                        id = it.id,
                        name = it.name,
                        command = it.command,
                        category = it.category,
                        isFavorite = it.isFavorite,
                        requiresConfirmation = it.requiresConfirmation,
                    )
                }
                val encoder = java.util.Base64.getEncoder()
                val keyDtos = if (includeCredentials) {
                    val keys = sshKeyRepository.observeKeys().firstOrNull().orEmpty()
                    keys.mapNotNull { key ->
                        val rawPriv = credentialStore.getSecret(key.credentialId) ?: return@mapNotNull null
                        val privB64 = encoder.encodeToString(rawPriv)
                        rawPriv.fill(0)
                        val passB64 = key.passphraseCredentialId?.let { pId ->
                            credentialStore.getSecret(pId)?.let { rawPass ->
                                encoder.encodeToString(rawPass).also { rawPass.fill(0) }
                            }
                        }
                        BackupSshKeyDto(
                            id = key.id,
                            name = key.name,
                            algorithm = key.algorithm,
                            credentialId = key.credentialId,
                            passphraseCredentialId = key.passphraseCredentialId,
                            createdAt = key.createdAt,
                            privateKeyBase64 = privB64,
                            passphraseBase64 = passB64,
                        )
                    }
                } else {
                    emptyList()
                }
                val credDtos = if (includeCredentials) {
                    val credIds = servers.mapNotNull {
                        (it.authentication as? AuthenticationConfig.Password)?.credentialId
                    }.distinct()
                    credIds.mapNotNull { credId ->
                        val raw = credentialStore.getSecret(credId) ?: return@mapNotNull null
                        val b64 = encoder.encodeToString(raw)
                        raw.fill(0)
                        BackupCredentialDto(credentialId = credId, secretBase64 = b64)
                    }
                } else {
                    emptyList()
                }
                val knownHostDtos = if (includeCredentials) {
                    hostKeyVerifier.observeKnownHosts().firstOrNull().orEmpty().map {
                        BackupKnownHostDto(
                            hostname = it.hostname,
                            port = it.port,
                            algorithm = it.algorithm,
                            fingerprint = it.fingerprint,
                            trustedAt = it.trustedAt,
                        )
                    }
                } else {
                    emptyList()
                }
                withContext(dispatchers.default) {
                    BackupCrypto.encrypt(
                        TermdockBackupBundle(
                            servers = servers,
                            snippets = snippets,
                            sshKeys = keyDtos,
                            credentials = credDtos,
                            knownHosts = knownHostDtos,
                        ),
                        passphrase,
                    )
                }
            }.onSuccess { bytes ->
                actionMessage.value = if (includeCredentials) {
                    "Full encrypted backup ready."
                } else {
                    "Encrypted config backup ready."
                }
                onEncrypted(bytes)
            }.onFailure { e ->
                actionMessage.value = "Backup export failed: ${e.message}"
            }
        }
    }

    fun importBackup(bytes: ByteArray, passphrase: String) {
        viewModelScope.launch {
            runCatching {
                val bundle = withContext(dispatchers.default) {
                    BackupCrypto.decrypt(bytes, passphrase)
                }
                val decoder = java.util.Base64.getDecoder()
                bundle.credentials.forEach { cred ->
                    val raw = decoder.decode(cred.secretBase64)
                    credentialStore.saveSecret(cred.credentialId, raw)
                    raw.fill(0)
                }
                bundle.sshKeys.forEach { keyDto ->
                    val rawPriv = decoder.decode(keyDto.privateKeyBase64)
                    credentialStore.saveSecret(keyDto.credentialId, rawPriv)
                    rawPriv.fill(0)
                    val passId = keyDto.passphraseCredentialId
                    val passB64 = keyDto.passphraseBase64
                    if (passId != null && passB64 != null) {
                        val rawPass = decoder.decode(passB64)
                        credentialStore.saveSecret(passId, rawPass)
                        rawPass.fill(0)
                    }
                    sshKeyRepository.upsertKey(
                        SshKeyMetadata(
                            id = keyDto.id,
                            name = keyDto.name,
                            algorithm = keyDto.algorithm,
                            credentialId = keyDto.credentialId,
                            passphraseCredentialId = keyDto.passphraseCredentialId,
                            createdAt = keyDto.createdAt,
                        ),
                    )
                }
                bundle.servers.forEach { serverRepository.upsertServer(it) }
                bundle.knownHosts.forEach { kh ->
                    hostKeyVerifier.trustHost(
                        hostname = kh.hostname,
                        port = kh.port,
                        algorithm = kh.algorithm,
                        fingerprint = kh.fingerprint,
                    )
                }
                bundle.snippets.forEach { dto ->
                    snippetRepository.upsertSnippet(
                        CommandSnippet(
                            id = dto.id,
                            name = dto.name,
                            command = dto.command,
                            category = dto.category,
                            isFavorite = dto.isFavorite,
                            requiresConfirmation = dto.requiresConfirmation,
                        ),
                    )
                }
                bundle
            }.onSuccess { bundle ->
                actionMessage.value =
                    "Restored ${bundle.servers.size} server(s), ${bundle.sshKeys.size} key(s), " +
                    "${bundle.knownHosts.size} host(s), ${bundle.snippets.size} snippet(s)."
            }.onFailure { e ->
                actionMessage.value = "Backup import failed: ${e.message ?: "Wrong passphrase or corrupt file"}"
            }
        }
    }

    fun reportActionMessage(message: String) {
        actionMessage.value = message
    }
}
