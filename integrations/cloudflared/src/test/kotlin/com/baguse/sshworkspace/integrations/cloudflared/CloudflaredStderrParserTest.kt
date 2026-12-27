package com.baguse.sshworkspace.integrations.cloudflared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudflaredStderrParserTest {

    @Test
    fun extractsCloudflareAccessAuthUrlFromPromptLine() {
        val line = "Please open the following URL in your browser: https://bagus.cloudflareaccess.com/cdn-cgi/access/cli?token=abc123"
        assertEquals(
            "https://bagus.cloudflareaccess.com/cdn-cgi/access/cli?token=abc123",
            CloudflaredStderrParser.extractAuthUrl(line),
        )
    }

    @Test
    fun ignoresNonAuthDiagnosticLines() {
        assertNull(CloudflaredStderrParser.extractAuthUrl("ERR failed to connect to origin"))
        assertNull(CloudflaredStderrParser.extractAuthUrl("INF Starting cloudflared tunnel"))
    }
}
