package com.baguse.sshworkspace.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baguse.sshworkspace.core.common.AppDispatchers
import com.baguse.sshworkspace.core.security.CredentialStore
import com.baguse.sshworkspace.domain.connection.SshKeyMetadata
import com.baguse.sshworkspace.domain.connection.SshKeyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val keys: List<SshKeyMetadata> = emptyList(),
    val lastGeneratedPublicKey: String? = null,
    val isGeneratingKey: Boolean = false,
)

class SettingsViewModel(
    private val preferencesRepository: TerminalPreferencesRepository,
    private val sshKeyRepository: SshKeyRepository,
    private val credentialStore: CredentialStore,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    private val lastPublicKey = MutableStateFlow<String?>(null)
    private val generating = MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferences,
        sshKeyRepository.observeKeys(),
        lastPublicKey,
        generating,
    ) { prefs, keys, pubKey, isGen ->
        SettingsUiState(
            preferences = prefs,
            keys = keys,
            lastGeneratedPublicKey = pubKey,
            isGeneratingKey = isGen,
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

    fun generateKey(name: String, algorithm: GeneratedKeyAlgorithm) {
        if (generating.value) return
        viewModelScope.launch {
            generating.value = true
            try {
                val pair = withContext(dispatchers.default) {
                    SshKeyGenerator.generate(algorithm, comment = name.ifBlank { "android-ssh-workspace" })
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
            } finally {
                generating.value = false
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
}
