package org.lamina.android.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        InstalledThemeEntity::class,
        BackupRecordEntity::class,
        OperationLogEntity::class,
        LauncherWorkspaceEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class LaminaDatabase : RoomDatabase() {
    abstract fun themeDao(): ThemeDao
    abstract fun backupDao(): BackupDao
    abstract fun operationLogDao(): OperationLogDao
    abstract fun launcherDao(): LauncherDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `launcher_workspace` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `workspaceJson` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
