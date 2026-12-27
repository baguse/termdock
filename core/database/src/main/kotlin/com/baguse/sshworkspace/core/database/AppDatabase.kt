package com.baguse.sshworkspace.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.baguse.sshworkspace.core.database.dao.KnownHostDao
import com.baguse.sshworkspace.core.database.dao.ServerDao
import com.baguse.sshworkspace.core.database.dao.WorkspaceDao
import com.baguse.sshworkspace.core.database.entity.KnownHostEntity
import com.baguse.sshworkspace.core.database.entity.ServerEntity
import com.baguse.sshworkspace.core.database.entity.ServerGroupEntity
import com.baguse.sshworkspace.core.database.entity.WorkspaceEntity

@Database(
    entities = [
        ServerEntity::class,
        ServerGroupEntity::class,
        WorkspaceEntity::class,
        KnownHostEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun knownHostDao(): KnownHostDao
}
