package com.baguse.sshworkspace.domain.workspace

import kotlinx.coroutines.flow.Flow

data class CommandSnippet(
    val id: String,
    val name: String,
    val command: String,
    val category: String = "General",
    val isFavorite: Boolean = false,
    val requiresConfirmation: Boolean = false,
)

interface SnippetRepository {
    fun observeSnippets(): Flow<List<CommandSnippet>>
    suspend fun upsertSnippet(snippet: CommandSnippet)
    suspend fun deleteSnippet(id: String)
}
