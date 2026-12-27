package id.my.baguse.termdock.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import id.my.baguse.termdock.core.database.dao.CommandSnippetDao
import id.my.baguse.termdock.core.database.dao.KnownHostDao
import id.my.baguse.termdock.core.database.dao.ServerDao
import id.my.baguse.termdock.core.database.dao.SshKeyDao
import id.my.baguse.termdock.core.database.dao.WorkspaceDao
import id.my.baguse.termdock.core.database.entity.CommandSnippetEntity
import id.my.baguse.termdock.core.database.entity.KnownHostEntity
import id.my.baguse.termdock.core.database.entity.ServerEntity
import id.my.baguse.termdock.core.database.entity.ServerGroupEntity
import id.my.baguse.termdock.core.database.entity.SshKeyEntity
import id.my.baguse.termdock.core.database.entity.WorkspaceEntity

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
