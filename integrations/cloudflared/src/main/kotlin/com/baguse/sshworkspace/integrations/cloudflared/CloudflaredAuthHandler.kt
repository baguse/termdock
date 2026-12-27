package com.baguse.sshworkspace.integrations.cloudflared

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Handles interactive Cloudflare Access browser authentication prompts.
 */
fun interface CloudflareAuthHandler {
    suspend fun openAuthUrl(url: String)
}

class AndroidBrowserCloudflareAuthHandler(
    private val context: Context,
) : CloudflareAuthHandler {
    override suspend fun openAuthUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No browser available on device; transport will time out or report failure cleanly.
        }
    }
}

/**
 * Extracts Cloudflare Access authentication URLs from `cloudflared` stderr diagnostics
 * without logging sensitive tokens or cookies.
 */
internal object CloudflaredStderrParser {
    private val urlRegex = Regex("""https://[^\s"'<>]+""")

    fun extractAuthUrl(line: String): String? {
        val match = urlRegex.find(line)?.value ?: return null
        val cleaned = match.trimEnd('.', ',', ')', ']')
        return if (
            cleaned.contains("cloudflareaccess.com", ignoreCase = true) ||
            line.contains("browser", ignoreCase = true) ||
            line.contains("login", ignoreCase = true)
        ) {
            cleaned
        } else {
            null
        }
    }
}
