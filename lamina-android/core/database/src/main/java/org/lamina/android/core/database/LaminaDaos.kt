package org.lamina.android.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ThemeDao {
    @Query("SELECT * FROM installed_themes ORDER BY isActive DESC, isFavorite DESC, installedAtEpochMs DESC")
    fun observeAllThemes(): Flow<List<InstalledThemeEntity>>

    @Query("SELECT * FROM installed_themes")
    suspend fun getAllThemes(): List<InstalledThemeEntity>

    @Query("SELECT * FROM installed_themes WHERE packageId = :packageId LIMIT 1")
    fun observeThemeById(packageId: String): Flow<InstalledThemeEntity?>

    @Query("SELECT packageId FROM installed_themes")
    suspend fun getAllPackageIds(): List<String>

    @Query("SELECT * FROM installed_themes WHERE packageId = :packageId LIMIT 1")
    suspend fun getThemeById(packageId: String): InstalledThemeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTheme(entity: InstalledThemeEntity)

    @Query("UPDATE installed_themes SET isFavorite = :favorite WHERE packageId = :packageId")
    suspend fun setFavorite(packageId: String, favorite: Boolean)

    @Query(
        "UPDATE installed_themes SET isActive = 0, " +
            "lifecycleState = CASE WHEN lifecycleState = 'APPLIED_TO_ANDROID_RESOURCE' THEN 'APPLIED_TO_ANDROID_RESOURCE' ELSE 'INSTALLED' END",
    )
    suspend fun clearAllActive()

    @Query(
        "UPDATE installed_themes SET isActive = 1, " +
            "lifecycleState = CASE WHEN lifecycleState = 'APPLIED_TO_ANDROID_RESOURCE' THEN 'APPLIED_TO_ANDROID_RESOURCE' ELSE 'ACTIVE_IN_LAMINA' END " +
            "WHERE packageId = :packageId",
    )
    suspend fun markActive(packageId: String)

    @Transaction
    suspend fun setActiveTheme(packageId: String) {
        clearAllActive()
        markActive(packageId)
    }

    @Query(
        "UPDATE installed_themes SET androidAppliedResourcesJson = :resourcesJson, lifecycleState = :lifecycleState " +
            "WHERE packageId = :packageId",
    )
    suspend fun updateAppliedAndroidResources(
        packageId: String,
        resourcesJson: String,
        lifecycleState: String,
    )

    @Query("DELETE FROM installed_themes WHERE packageId = :packageId")
    suspend fun deleteById(packageId: String)
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM backup_records ORDER BY createdAtEpochMs DESC")
    fun observeAllBackups(): Flow<List<BackupRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackup(record: BackupRecordEntity)

    @Query("DELETE FROM backup_records WHERE id = :id")
    suspend fun deleteBackup(id: String)
}

@Dao
interface OperationLogDao {
    @Query("SELECT * FROM operation_logs ORDER BY timestampEpochMs DESC LIMIT 100")
    fun observeRecentLogs(): Flow<List<OperationLogEntity>>

    @Insert
    suspend fun insertLog(entry: OperationLogEntity)

    @Query("DELETE FROM operation_logs")
    suspend fun clearLogs()
}

@Dao
interface LauncherDao {
    @Query("SELECT * FROM launcher_workspace WHERE id = 'default' LIMIT 1")
    fun observeWorkspace(): Flow<LauncherWorkspaceEntity?>

    @Query("SELECT * FROM launcher_workspace WHERE id = 'default' LIMIT 1")
    suspend fun getWorkspace(): LauncherWorkspaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkspace(entity: LauncherWorkspaceEntity)
}
