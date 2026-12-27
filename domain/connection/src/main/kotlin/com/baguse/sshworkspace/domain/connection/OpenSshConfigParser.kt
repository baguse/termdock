package com.baguse.sshworkspace.domain.connection

data class ImportedSshHost(
    val hostAlias: String,
    val hostname: String,
    val port: Int,
    val username: String,
    val identityFile: String?,
    val transport: TransportConfig,
    val connectTimeoutMs: Int,
    val keepAliveIntervalSeconds: Int,
    val warnings: List<String>,
)

data class OpenSshImportResult(
    val hosts: List<ImportedSshHost>,
    val globalWarnings: List<String>,
)

/**
 * Parses OpenSSH client config files into [ImportedSshHost] entries with explicit warnings
 * for unsupported directives and unavailable proxy providers.
 */
object OpenSshConfigParser {

    private data class MutableHostBlock(
        val alias: String,
        var hostname: String? = null,
        var port: Int? = null,
        var user: String? = null,
        var identityFile: String? = null,
        var connectTimeoutSec: Int? = null,
        var serverAliveIntervalSec: Int? = null,
        var proxyCommand: String? = null,
        var proxyJump: String? = null,
        val warnings: MutableList<String> = mutableListOf(),
    )

    fun parse(content: String, availableConnectorIds: Set<String>): OpenSshImportResult {
        val blocks = mutableListOf<MutableHostBlock>()
        val globalWarnings = mutableListOf<String>()
        var current: MutableHostBlock? = null

        content.lineSequence().forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            val stripped = stripComment(rawLine).trim()
            if (stripped.isEmpty()) return@forEachIndexed

            val parts = splitDirective(stripped) ?: return@forEachIndexed
            val key = parts.first.lowercase()
            val value = parts.second.trim()

            if (key == "host") {
                current = MutableHostBlock(alias = value).also { blocks.add(it) }
                return@forEachIndexed
            }

            val target = current
            if (target == null) {
                globalWarnings.add("Line $lineNumber: directive '$key' outside Host block")
                return@forEachIndexed
            }

            when (key) {
                "hostname" -> target.hostname = value
                "user" -> target.user = value
                "port" -> value.toIntOrNull()?.let { target.port = it }
                    ?: target.warnings.add("Line $lineNumber: invalid Port '$value'")

                "identityfile" -> target.identityFile = value
                "connecttimeout" -> value.toIntOrNull()?.let { target.connectTimeoutSec = it }
                    ?: target.warnings.add("Line $lineNumber: invalid ConnectTimeout '$value'")

                "serveraliveinterval" -> value.toIntOrNull()?.let { target.serverAliveIntervalSec = it }
                "proxycommand" -> target.proxyCommand = value
                "proxyjump" -> target.proxyJump = value
                "identitiesonly",
                "serveralivecountmax",
                "localforward",
                "remoteforward",
                "dynamicforward",
                -> Unit // Recognized directives handled outside basic profile fields

                else -> target.warnings.add("Line $lineNumber: unsupported directive '$key'")
            }
        }

        val wildcard = blocks.firstOrNull { it.alias == "*" }
        val concreteBlocks = blocks.filter { it.alias != "*" && !it.alias.contains('*') && !it.alias.contains('?') }

        val hosts = concreteBlocks.map { block ->
            val resolvedHostname = block.hostname ?: wildcard?.hostname ?: block.alias
            val resolvedPort = block.port ?: wildcard?.port ?: 22
            val resolvedUser = block.user ?: wildcard?.user ?: "root"
            val resolvedIdentity = block.identityFile ?: wildcard?.identityFile
            val resolvedTimeoutMs = ((block.connectTimeoutSec ?: wildcard?.connectTimeoutSec ?: 15) * 1_000)
                .coerceAtLeast(1_000)
            val resolvedKeepAlive = block.serverAliveIntervalSec ?: wildcard?.serverAliveIntervalSec ?: 30
            val warnings = block.warnings.toMutableList()

            val transport = resolveTransport(
                proxyCommand = block.proxyCommand ?: wildcard?.proxyCommand,
                proxyJump = block.proxyJump ?: wildcard?.proxyJump,
                resolvedHostname = resolvedHostname,
                availableConnectorIds = availableConnectorIds,
                warnings = warnings,
            )

            ImportedSshHost(
                hostAlias = block.alias,
                hostname = resolvedHostname,
                port = resolvedPort,
                username = resolvedUser,
                identityFile = resolvedIdentity,
                transport = transport,
                connectTimeoutMs = resolvedTimeoutMs,
                keepAliveIntervalSeconds = resolvedKeepAlive,
                warnings = warnings,
            )
        }

        return OpenSshImportResult(hosts = hosts, globalWarnings = globalWarnings)
    }

    private fun resolveTransport(
        proxyCommand: String?,
        proxyJump: String?,
        resolvedHostname: String,
        availableConnectorIds: Set<String>,
        warnings: MutableList<String>,
    ): TransportConfig {
        if (!proxyCommand.isNullOrBlank()) {
            val tokens = proxyCommand.trim().split(Regex("\\s+"))
            if (tokens.firstOrNull()?.endsWith("cloudflared") == true &&
                tokens.contains("access") &&
                tokens.contains("ssh")
            ) {
                val hostIdx = tokens.indexOf("--hostname")
                val rawTarget = if (hostIdx != -1 && hostIdx + 1 < tokens.size) {
                    tokens[hostIdx + 1]
                } else {
                    resolvedHostname
                }
                val expandedHost = rawTarget.replace("%h", resolvedHostname)
                if ("cloudflared" !in availableConnectorIds) {
                    warnings.add(
                        "ProxyCommand uses Cloudflared, which is unavailable in this edition; profile cannot connect until Extended edition is used.",
                    )
                }
                return TransportConfig.Cloudflared(hostname = expandedHost)
            }
            warnings.add("Unsupported ProxyCommand: '$proxyCommand'")
            return TransportConfig.Direct
        }

        if (!proxyJump.isNullOrBlank()) {
            warnings.add("ProxyJump '$proxyJump' imported; map to an existing jump profile before connecting.")
            return TransportConfig.JumpHost(jumpProfileId = proxyJump)
        }

        return TransportConfig.Direct
    }

    private fun stripComment(line: String): String {
        val hashIndex = line.indexOf('#')
        return if (hashIndex >= 0) line.substring(0, hashIndex) else line
    }

    private fun splitDirective(line: String): Pair<String, String>? {
        val eqIdx = line.indexOf('=')
        val spaceIdx = line.indexOfFirst { it.isWhitespace() }
        val splitIdx = when {
            eqIdx > 0 && (spaceIdx < 0 || eqIdx < spaceIdx) -> eqIdx
            spaceIdx > 0 -> spaceIdx
            else -> return null
        }
        return line.substring(0, splitIdx) to line.substring(splitIdx + 1)
    }
}
