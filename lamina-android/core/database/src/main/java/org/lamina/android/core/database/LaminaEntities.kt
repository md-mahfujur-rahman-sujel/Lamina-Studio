package org.lamina.android.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.BackupRecord
import org.lamina.android.core.model.CompatibilityConfig
import org.lamina.android.core.model.FontDescriptor
import org.lamina.android.core.model.IconPackConfig
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherConfig
import org.lamina.android.core.model.LauncherWorkspaceState
import org.lamina.android.core.model.OperationLogEntry
import org.lamina.android.core.model.SurfaceConfig
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.model.TypographyConfig
import org.lamina.android.core.model.VerificationTier

private val dbJson = Json { ignoreUnknownKeys = true }

@Entity(tableName = "installed_themes")
data class InstalledThemeEntity(
    @PrimaryKey val packageId: String,
    val name: String,
    val version: String,
    val category: String,
    val author: String,
    val description: String,
    val appearance: String,
    val minimumAndroidApi: Int,
    val verificationTier: String,
    val compatibilityLabel: String,
    val installRootPath: String,
    val homeWallpaperPath: String?,
    val lockWallpaperPath: String?,
    val bundledFontPath: String?,
    val verifiedAssetCount: Int,
    val unsignedIntegrityNote: String,
    val isFavorite: Boolean,
    val isActive: Boolean,
    val isSamplePreset: Boolean,
    val installedAtEpochMs: Long,
    val launcherConfigJson: String,
    val surfaceConfigJson: String,
    val typographyConfigJson: String,
    val animationConfigJson: String,
    val iconPackConfigJson: String,
    val fontDescriptorJson: String,
    val compatibilityConfigJson: String,
    val lifecycleState: String = ThemeLifecycleState.INSTALLED.name,
    val androidAppliedResourcesJson: String = "[]",
    val fontRenderableOnAndroid: Boolean = false,
    val fontCompatibilityNote: String = "",
    val wallpaperRasterCompatible: Boolean = false,
)

@Entity(tableName = "backup_records")
data class BackupRecordEntity(
    @PrimaryKey val id: String,
    val label: String,
    val createdAtEpochMs: Long,
    val activePackageId: String?,
    val activeThemeName: String,
    val sha256Hex: String,
    val scopeNote: String,
    val serializedPayloadJson: String,
)

@Entity(tableName = "operation_logs")
data class OperationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampEpochMs: Long,
    val category: String,
    val message: String,
    val severity: String,
)

fun InstalledTheme.toEntity(): InstalledThemeEntity = InstalledThemeEntity(
    packageId = packageId,
    name = name,
    version = version,
    category = category,
    author = author,
    description = description,
    appearance = appearance,
    minimumAndroidApi = minimumAndroidApi,
    verificationTier = verificationTier.name,
    compatibilityLabel = compatibilityLabel,
    installRootPath = installRootPath,
    homeWallpaperPath = homeWallpaperPath,
    lockWallpaperPath = lockWallpaperPath,
    bundledFontPath = bundledFontPath,
    verifiedAssetCount = verifiedAssetCount,
    unsignedIntegrityNote = unsignedIntegrityNote,
    isFavorite = isFavorite,
    isActive = isActive,
    isSamplePreset = isSamplePreset,
    installedAtEpochMs = installedAtEpochMs,
    launcherConfigJson = dbJson.encodeToString(launcherConfig),
    surfaceConfigJson = dbJson.encodeToString(surfaceConfig),
    typographyConfigJson = dbJson.encodeToString(typographyConfig),
    animationConfigJson = dbJson.encodeToString(animationConfig),
    iconPackConfigJson = dbJson.encodeToString(iconPackConfig),
    fontDescriptorJson = dbJson.encodeToString(fontDescriptor),
    compatibilityConfigJson = dbJson.encodeToString(compatibilityConfig),
    lifecycleState = lifecycleState.name,
    androidAppliedResourcesJson = dbJson.encodeToString(androidAppliedResources),
    fontRenderableOnAndroid = fontRenderableOnAndroid,
    fontCompatibilityNote = fontCompatibilityNote,
    wallpaperRasterCompatible = wallpaperRasterCompatible,
)

fun InstalledThemeEntity.toDomain(): InstalledTheme = InstalledTheme(
    packageId = packageId,
    name = name,
    version = version,
    category = category,
    author = author,
    description = description,
    appearance = appearance,
    minimumAndroidApi = minimumAndroidApi,
    verificationTier = runCatching { VerificationTier.valueOf(verificationTier) }.getOrDefault(VerificationTier.DECLARED),
    compatibilityLabel = compatibilityLabel,
    installRootPath = installRootPath,
    homeWallpaperPath = homeWallpaperPath,
    lockWallpaperPath = lockWallpaperPath,
    bundledFontPath = bundledFontPath,
    verifiedAssetCount = verifiedAssetCount,
    unsignedIntegrityNote = unsignedIntegrityNote,
    isFavorite = isFavorite,
    isActive = isActive,
    isSamplePreset = isSamplePreset,
    installedAtEpochMs = installedAtEpochMs,
    launcherConfig = decodeOrDefault(launcherConfigJson, LauncherConfig()),
    surfaceConfig = decodeOrDefault(surfaceConfigJson, SurfaceConfig()),
    typographyConfig = decodeOrDefault(typographyConfigJson, TypographyConfig()),
    animationConfig = decodeOrDefault(animationConfigJson, AnimationConfig()),
    iconPackConfig = decodeOrDefault(iconPackConfigJson, IconPackConfig()),
    fontDescriptor = decodeOrDefault(fontDescriptorJson, FontDescriptor()),
    compatibilityConfig = decodeOrDefault(compatibilityConfigJson, CompatibilityConfig()),
    lifecycleState = runCatching { ThemeLifecycleState.valueOf(lifecycleState) }
        .getOrDefault(if (isActive) ThemeLifecycleState.ACTIVE_IN_LAMINA else ThemeLifecycleState.INSTALLED),
    androidAppliedResources = decodeOrDefault(androidAppliedResourcesJson, emptyList()),
    fontRenderableOnAndroid = fontRenderableOnAndroid,
    fontCompatibilityNote = fontCompatibilityNote,
    wallpaperRasterCompatible = wallpaperRasterCompatible,
)

private inline fun <reified T> decodeOrDefault(raw: String, fallback: T): T =
    runCatching { dbJson.decodeFromString<T>(raw) }.getOrDefault(fallback)

fun BackupRecord.toEntity(): BackupRecordEntity = BackupRecordEntity(
    id = id,
    label = label,
    createdAtEpochMs = createdAtEpochMs,
    activePackageId = activePackageId,
    activeThemeName = activeThemeName,
    sha256Hex = sha256Hex,
    scopeNote = scopeNote,
    serializedPayloadJson = serializedPayloadJson,
)

fun BackupRecordEntity.toDomain(): BackupRecord = BackupRecord(
    id = id,
    label = label,
    createdAtEpochMs = createdAtEpochMs,
    activePackageId = activePackageId,
    activeThemeName = activeThemeName,
    sha256Hex = sha256Hex,
    scopeNote = scopeNote,
    serializedPayloadJson = serializedPayloadJson,
)

fun OperationLogEntry.toEntity(): OperationLogEntity = OperationLogEntity(
    id = id,
    timestampEpochMs = timestampEpochMs,
    category = category,
    message = message,
    severity = severity,
)

fun OperationLogEntity.toDomain(): OperationLogEntry = OperationLogEntry(
    id = id,
    timestampEpochMs = timestampEpochMs,
    category = category,
    message = message,
    severity = severity,
)

@Entity(tableName = "launcher_workspace")
data class LauncherWorkspaceEntity(
    @PrimaryKey val id: String = "default",
    val workspaceJson: String,
    val updatedAtEpochMs: Long,
)

fun LauncherWorkspaceState.toEntity(updatedAtEpochMs: Long): LauncherWorkspaceEntity =
    LauncherWorkspaceEntity(
        id = "default",
        workspaceJson = dbJson.encodeToString(this),
        updatedAtEpochMs = updatedAtEpochMs,
    )

fun LauncherWorkspaceEntity.toDomain(): LauncherWorkspaceState =
    decodeOrDefault(workspaceJson, LauncherWorkspaceState())
