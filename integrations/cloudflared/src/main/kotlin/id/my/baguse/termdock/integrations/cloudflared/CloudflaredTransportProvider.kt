package id.my.baguse.termdock.integrations.cloudflared

import android.content.Context
import android.util.Log
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.core.common.ConnectionLogBuffer
import id.my.baguse.termdock.core.common.SshError
import id.my.baguse.termdock.core.common.SshException
import id.my.baguse.termdock.transport.api.SshTransport
import id.my.baguse.termdock.transport.api.SshTransportConfig
import id.my.baguse.termdock.transport.api.SshTransportProvider
import id.my.baguse.termdock.transport.api.TransportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * [SshTransportProvider] that launches the bundled Android `libcloudflared.so` binary
 * in `access ssh --hostname <host>` mode and exposes its stdin/stdout as an [SshTransport].
 */
class CloudflaredTransportProvider(
    private val context: Context,
    private val authHandler: CloudflareAuthHandler,
    private val dispatchers: AppDispatchers,
) : SshTransportProvider {

    override val id: String = PROVIDER_ID

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)

    override fun supports(config: SshTransportConfig): Boolean =
        config is SshTransportConfig.Cloudflared

    override suspend fun connect(config: SshTransportConfig): SshTransport {
        require(config is SshTransportConfig.Cloudflared) {
            "CloudflaredTransportProvider only supports Cloudflared config, got ${config::class.simpleName}"
        }

        val binary = File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
        if (!binary.exists() || !binary.canExecute()) {
            throw SshException(
                SshError.ProxyConnectionFailed(
                    providerId = PROVIDER_ID,
                    reason = "Bundled cloudflared binary not available at ${binary.absolutePath}",
                ),
            )
        }

        return withContext(dispatchers.io) {
            val cleanHostname = normalizeHostname(config.hostname)
            if (!HOSTNAME_REGEX.matches(cleanHostname)) {
                throw SshException(
                    SshError.ProxyConnectionFailed(
                        providerId = PROVIDER_ID,
                        reason = "Invalid Cloudflared hostname",
                    ),
                )
            }
            ConnectionLogBuffer.log("Cloudflared", "Starting access ssh --hostname $cleanHostname")
            val cloudflaredHome = File(context.filesDir, "cloudflared").apply { mkdirs() }
            val process = try {
                ProcessBuilder(
                    binary.absolutePath,
                    "access",
                    "ssh",
                    "--hostname",
                    cleanHostname,
                ).apply {
                    environment()["HOME"] = cloudflaredHome.absolutePath
                    environment()["TMPDIR"] = context.cacheDir.absolutePath
                    environment()["SSL_CERT_DIR"] = "/system/etc/security/cacerts"
                    redirectErrorStream(false)
                }.start()
            } catch (e: Exception) {
                ConnectionLogBuffer.log("Cloudflared", "Failed to start: ${e.message}")
                throw SshException(
                    SshError.ProxyConnectionFailed(
                        providerId = PROVIDER_ID,
                        reason = "Failed to start cloudflared: ${e.message}",
                    ),
                    cause = e,
                )
            }

            val seenUrls = mutableSetOf<String>()
            val stderrJob = scope.launch {
                runCatching {
                    process.errorStream.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            val authUrl = CloudflaredStderrParser.extractAuthUrl(line)
                            if (authUrl != null && seenUrls.add(authUrl)) {
                                ConnectionLogBuffer.log("Cloudflared", "Opening browser auth URL")
                                authHandler.openAuthUrl(authUrl)
                            } else {
                                ConnectionLogBuffer.log("Cloudflared", line)
                            }
                        }
                    }
                }
            }

            ProcessSshTransport(
                process = process,
                stderrJob = stderrJob,
                dispatchers = dispatchers,
            )
        }
    }

    companion object {
        const val PROVIDER_ID = "cloudflared"
        private const val BINARY_NAME = "libcloudflared.so"
        private val HOSTNAME_REGEX = Regex("""^[a-zA-Z0-9](?:[a-zA-Z0-9.-]{0,251}[a-zA-Z0-9])?$""")

        internal fun normalizeHostname(raw: String): String = raw
            .trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("ssh://")
            .substringAfter('@')
            .substringBefore('/')
            .substringBefore(':')
            .trim()
    }
}

private class ProcessSshTransport(
    private val process: Process,
    private val stderrJob: Job,
    private val dispatchers: AppDispatchers,
) : SshTransport {

    private val _state = MutableStateFlow<TransportState>(TransportState.Connected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    override val input: InputStream = process.inputStream
    override val output: OutputStream = process.outputStream

    override suspend fun close() {
        withContext(dispatchers.io) {
            stderrJob.cancel()
            runCatching { output.close() }
            runCatching { input.close() }
            runCatching {
                process.destroy()
                if (!process.waitFor(500, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly()
                }
            }
            _state.value = TransportState.Disconnected()
        }
    }
}
