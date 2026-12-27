package com.baguse.sshworkspace.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.baguse.sshworkspace.core.database.dao.KnownHostDao
import com.baguse.sshworkspace.core.database.dao.ServerDao
import com.baguse.sshworkspace.core.database.dao.SshKeyDao
import com.baguse.sshworkspace.core.database.dao.WorkspaceDao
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
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun sshKeyDao(): SshKeyDao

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
    }
}
