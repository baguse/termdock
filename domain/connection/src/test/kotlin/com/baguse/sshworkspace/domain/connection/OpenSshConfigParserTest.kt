package com.baguse.sshworkspace.domain.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSshConfigParserTest {

    @Test
    fun parsesCloudflaredProxyCommandAndReportsUnsupportedDirectives() {
        val config = """
            Host *
                ServerAliveInterval 60

            Host ssh-mac.baguse.my.id
                HostName ssh-mac.baguse.my.id
                User bagus
                Port 2222
                IdentityFile ~/.ssh/id_ed25519
                ProxyCommand cloudflared access ssh --hostname %h
                ForwardAgent yes
        """.trimIndent()

        val result = OpenSshConfigParser.parse(config, availableConnectorIds = setOf("direct-tcp", "cloudflared"))
        assertEquals(1, result.hosts.size)

        val host = result.hosts.first()
        assertEquals("ssh-mac.baguse.my.id", host.hostname)
        assertEquals(2222, host.port)
        assertEquals("bagus", host.username)
        assertEquals(60, host.keepAliveIntervalSeconds)
        assertEquals(TransportConfig.Cloudflared(hostname = "ssh-mac.baguse.my.id"), host.transport)
        assertTrue(host.warnings.any { it.contains("forwardagent", ignoreCase = true) })
    }

    @Test
    fun warnsWhenCloudflaredIsUnavailableInStandardEdition() {
        val config = """
            Host homelab
                HostName tunnel.example.com
                User admin
                ProxyCommand cloudflared access ssh --hostname %h
        """.trimIndent()

        val result = OpenSshConfigParser.parse(config, availableConnectorIds = setOf("direct-tcp"))
        val host = result.hosts.single()
        assertEquals(TransportConfig.Cloudflared(hostname = "tunnel.example.com"), host.transport)
        assertTrue(host.warnings.any { it.contains("unavailable in this edition", ignoreCase = true) })
    }
}
