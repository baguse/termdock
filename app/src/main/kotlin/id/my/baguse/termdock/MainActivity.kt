package id.my.baguse.termdock

import android.Manifest
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.my.baguse.termdock.core.common.TerminalColorTheme
import id.my.baguse.termdock.core.designsystem.TermdockTheme
import id.my.baguse.termdock.feature.home.HomeViewModel
import id.my.baguse.termdock.feature.home.ui.HomeScreen
import id.my.baguse.termdock.feature.settings.AppPreferences
import id.my.baguse.termdock.feature.settings.SettingsViewModel
import id.my.baguse.termdock.feature.settings.TerminalPreferencesRepository
import id.my.baguse.termdock.feature.settings.ui.SettingsScreen
import id.my.baguse.termdock.feature.sftp.SftpViewModel
import id.my.baguse.termdock.feature.sftp.ui.SftpScreen
import id.my.baguse.termdock.feature.workspace.WorkspaceViewModel
import id.my.baguse.termdock.feature.workspace.ui.WorkspaceScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

private enum class AppDestination {
    HOME,
    WORKSPACE,
    FILES,
    SETTINGS,
}

class MainActivity : FragmentActivity() {
    private val hostTrustBridge: HostTrustBridge by inject()
    private val preferencesRepository: TerminalPreferencesRepository by inject()
    private val homeViewModel: HomeViewModel by viewModel()
    private val workspaceViewModel: WorkspaceViewModel by viewModel()
    private val sftpViewModel: SftpViewModel by viewModel()
    private val settingsViewModel: SettingsViewModel by viewModel()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    private val pendingSharedUri = mutableStateOf<Uri?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedUri(intent)?.let { uri ->
            pendingSharedUri.value = uri
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        pendingSharedUri.value = extractSharedUri(intent)
        setContent {
            val prefsOrNull by preferencesRepository.preferences.collectAsState(initial = null)
            val prefs = prefsOrNull ?: AppPreferences()
            var unlocked by rememberSaveable { mutableStateOf(false) }
            var biometricPromptInFlight by remember { mutableStateOf(false) }

            fun triggerBiometricPrompt() {
                if (biometricPromptInFlight || unlocked) return
                biometricPromptInFlight = true
                promptBiometricUnlock(
                    onSuccess = {
                        biometricPromptInFlight = false
                        unlocked = true
                    },
                    onDone = {
                        biometricPromptInFlight = false
                    },
                )
            }

            LaunchedEffect(prefs.keepScreenOn) {
                if (prefs.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(prefsOrNull, unlocked) {
                val shouldSecure = prefsOrNull == null || (prefs.biometricLockEnabled && !unlocked)
                if (shouldSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(prefsOrNull?.biometricLockEnabled) {
                val loaded = prefsOrNull ?: return@LaunchedEffect
                if (!loaded.biometricLockEnabled) {
                    unlocked = true
                } else if (!unlocked) {
                    triggerBiometricPrompt()
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, prefsOrNull?.biometricLockEnabled) {
                val observer = LifecycleEventObserver { _, event ->
                    val loaded = prefsOrNull ?: return@LifecycleEventObserver
                    if (!loaded.biometricLockEnabled) return@LifecycleEventObserver
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            unlocked = false
                            biometricPromptInFlight = false
                        }
                        Lifecycle.Event.ON_START -> if (!unlocked) {
                            triggerBiometricPrompt()
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val termTheme = TerminalColorTheme.fromId(prefs.terminalThemeId, prefs.darkTheme)
            TermdockTheme(
                darkTheme = prefs.darkTheme,
                accentColor = Color(termTheme.accentArgb),
            ) {
                val hostPrompt by hostTrustBridge.activePrompt.collectAsState()
                val sharedUploadUri = pendingSharedUri.value
                var destination by rememberSaveable {
                    mutableStateOf(if (sharedUploadUri != null) AppDestination.FILES else AppDestination.WORKSPACE)
                }

                Box(modifier = Modifier.fillMaxSize()) {

                LaunchedEffect(sharedUploadUri, prefsOrNull, unlocked) {
                    val loaded = prefsOrNull ?: return@LaunchedEffect
                    if (sharedUploadUri != null && (!loaded.biometricLockEnabled || unlocked)) {
                        destination = AppDestination.FILES
                        sftpViewModel.enqueueUploadUri(sharedUploadUri, contentResolver)
                        pendingSharedUri.value = null
                    }
                }

                if (prefsOrNull != null && (!prefs.biometricLockEnabled || unlocked)) {
                    hostPrompt?.let { prompt ->
                        AlertDialog(
                            onDismissRequest = { prompt.decision.complete(false) },
                            title = { Text("Verify SSH Host Key") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${prompt.hostname}:${prompt.port} (${prompt.algorithm})")
                                    Text(
                                        text = prompt.fingerprint,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Text("Trust this host key for future connections?")
                                }
                            },
                            confirmButton = {
                                Button(onClick = { prompt.decision.complete(true) }) {
                                    Text("Trust")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { prompt.decision.complete(false) }) {
                                    Text("Reject")
                                }
                            },
                        )
                    }
                }

                AnimatedContent(
                    targetState = destination,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "mainNavigation",
                ) { target ->
                    when (target) {
                        AppDestination.HOME -> HomeScreen(
                            edition = BuildConfig.FLAVOR,
                            viewModel = homeViewModel,
                            onOpenWorkspace = { workspaceId ->
                                workspaceViewModel.selectWorkspace(workspaceId)
                                destination = AppDestination.WORKSPACE
                            },
                            onConnectServer = { profile ->
                                destination = AppDestination.WORKSPACE
                                workspaceViewModel.connectInFocusedPane(profile)
                            },
                            onOpenFiles = { destination = AppDestination.FILES },
                            onOpenSettings = { destination = AppDestination.SETTINGS },
                        )

                        AppDestination.FILES -> SftpScreen(
                            viewModel = sftpViewModel,
                            onBackToWorkspace = { destination = AppDestination.WORKSPACE },
                        )

                        AppDestination.SETTINGS -> SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { destination = AppDestination.HOME },
                        )

                        AppDestination.WORKSPACE -> {
                            val termTheme = TerminalColorTheme.fromId(prefs.terminalThemeId, prefs.darkTheme)
                            WorkspaceScreen(
                                edition = BuildConfig.FLAVOR,
                                viewModel = workspaceViewModel,
                                fontSizeSp = prefs.fontSizeSp,
                                darkTheme = prefs.darkTheme,
                                terminalBgColor = Color(termTheme.backgroundArgb),
                                terminalFgColor = Color(termTheme.foregroundArgb),
                                extraKeysPreset = prefs.extraKeysPreset,
                                hapticKeyFeedback = prefs.hapticKeyFeedback,
                                onFontSizeChange = settingsViewModel::setFontSizeSp,
                                onOpenHome = { destination = AppDestination.HOME },
                                onOpenFiles = { destination = AppDestination.FILES },
                            )
                        }
                    }
                }

                if (prefsOrNull == null) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {},
                    ) {}
                } else if (prefs.biometricLockEnabled && !unlocked) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {},
                    ) {
                        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("Termdock Locked", style = MaterialTheme.typography.titleLarge)
                                Button(
                                    onClick = { triggerBiometricPrompt() },
                                    modifier = Modifier.padding(top = 12.dp),
                                ) {
                                    Text("Unlock")
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    private fun promptBiometricUnlock(
        onSuccess: () -> Unit,
        onDone: () -> Unit,
    ) {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onDone()
                }
            },
        )
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Termdock")
            .setSubtitle("Authenticate to access saved servers and SSH keys")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(promptInfo)
    }

    private fun extractSharedUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        return uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
    }
}
