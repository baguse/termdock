package com.baguse.sshworkspace.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.baguse.sshworkspace.core.database.dao.CommandSnippetDao
import com.baguse.sshworkspace.core.database.dao.KnownHostDao
import com.baguse.sshworkspace.core.database.dao.ServerDao
import com.baguse.sshworkspace.core.database.dao.SshKeyDao
import com.baguse.sshworkspace.core.database.dao.WorkspaceDao
import com.baguse.sshworkspace.core.database.entity.CommandSnippetEntity
import com.baguse.sshworkspace.core.database.entity.KnownHostEntity
import com.baguse.sshworkspace.core.database.entity.ServerEntity
import com.baguse.sshworkspace.core.database.entity.ServerGroupEntity
import com.baguse.sshworkspace.core.database.entity.SshKeyEntity
import com.baguse.sshworkspace.core.database.entity.WorkspaceEntity

@Database(
    entities = [
        ServerEntity::class,
        ServerGroupEntity::class,
        WorkspaceEntity::class,
        KnownHostEntity::class,
        SshKeyEntity::class,
        CommandSnippetEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun sshKeyDao(): SshKeyDao
    abstract fun commandSnippetDao(): CommandSnippetDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ssh_keys` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `algorithm` TEXT NOT NULL,
                        `credentialId` TEXT NOT NULL,
                        `passphraseCredentialId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `command_snippets` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `command` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `requiresConfirmation` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
