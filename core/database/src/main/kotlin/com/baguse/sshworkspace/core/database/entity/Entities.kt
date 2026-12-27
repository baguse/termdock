package com.baguse.sshworkspace.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "server_groups")
data class ServerGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
)

@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val hostname: String,
    val port: Int,
    val username: String,
    val authenticationJson: String,
    val transportJson: String,
    val groupId: String?,
    val tagsJson: String,
    val description: String,
    val connectTimeoutMs: Int,
    val keepAliveIntervalSeconds: Int,
    val terminalSettingsJson: String?,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tabsJson: String,
    val activeTabId: String?,
    val schemaVersion: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "known_hosts", primaryKeys = ["hostname", "port"])
data class KnownHostEntity(
    val hostname: String,
    val port: Int,
    val algorithm: String,
    val fingerprint: String,
    val trustedAt: Long,
)

@Entity(tableName = "ssh_keys")
data class SshKeyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val algorithm: String,
    val credentialId: String,
    val passphraseCredentialId: String?,
    val createdAt: Long,
)

@Entity(tableName = "command_snippets")
data class CommandSnippetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val command: String,
    val category: String,
    val isFavorite: Boolean,
    val requiresConfirmation: Boolean,
)
