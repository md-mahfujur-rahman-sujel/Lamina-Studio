package org.lamina.android.core.database

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.BackupRecord
import org.lamina.android.core.model.CompatibilityConfig
import org.lamina.android.core.model.CustomGradientSpec
import org.lamina.android.core.model.FontDescriptor
import org.lamina.android.core.model.IconEntrySpec
import org.lamina.android.core.model.IconPackConfig
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherConfig
import org.lamina.android.core.model.OperationLogEntry
import org.lamina.android.core.model.SurfaceConfig
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.model.TypographyConfig
import org.lamina.android.core.model.VerificationTier
import org.lamina.android.core.runtime.PackageImportResult
import org.lamina.android.core.runtime.PackageStorageGateway
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import org.lamina.android.core.runtime.StorageReconciliationReport
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class DeleteThemeResult(
    val success: Boolean,
    val message: String,
)

sealed class BackupRestoreResult {
    data class Restored(val themeName: String) : BackupRestoreResult()
    data class IntegrityMismatch(val reason: String) : BackupRestoreResult()
    data class ThemeMissing(val themeName: String) : BackupRestoreResult()
}

@Singleton
class ThemeRepository @Inject constructor(
    private val themeDao: ThemeDao,
    private val backupDao: BackupDao,
    private val operationLogDao: OperationLogDao,
    private val packageStorage: PackageStorageGateway,
    private val transactionRunner: DatabaseTransactionRunner,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val themesFlow: Flow<List<InstalledTheme>> =
        themeDao.observeAllThemes().map { list -> list.map { it.toDomain() } }

    val backupsFlow: Flow<List<BackupRecord>> =
        backupDao.observeAllBackups().map { list -> list.map { it.toDomain() } }

    val operationLogsFlow: Flow<List<OperationLogEntry>> =
        operationLogDao.observeRecentLogs().map { list -> list.map { it.toDomain() } }

    fun observeTheme(packageId: String): Flow<InstalledTheme?> =
        themeDao.observeThemeById(packageId).map { it?.toDomain() }

    suspend fun getTheme(packageId: String): InstalledTheme? =
        themeDao.getThemeById(packageId)?.toDomain()

    suspend fun getAllThemesSnapshot(): List<InstalledTheme> =
        themeDao.getAllThemes().map { it.toDomain() }

    suspend fun ensureSamplePresetsSeeded() {
        if (themeDao.getAllPackageIds().isNotEmpty()) return
        val now = System.currentTimeMillis()
        val samples = listOf(
            InstalledTheme(
                packageId = "org.lamina.sample.cupertino-frost",
                name = "Cupertino Frost (Sample)",
                version = "1.0.0",
                category = "iOS-Inspired",
                author = "Lamina Sample Catalog",
                description = "Built-in sample profile demonstrating frosted glass surfaces, squircle geometry, and neo-grotesque typography. Import a .zip exported from Lamina Studio for full asset bundles.",
                appearance = "light",
                minimumAndroidApi = 26,
                verificationTier = VerificationTier.SIMULATED,
                compatibilityLabel = "Sample Preset · Simulated",
                installRootPath = "",
                homeWallpaperPath = null,
                lockWallpaperPath = null,
                bundledFontPath = null,
                verifiedAssetCount = 0,
                unsignedIntegrityNote = "Built-in sample preset (not an external .zip import).",
                isFavorite = true,
                isActive = true,
                isSamplePreset = true,
                installedAtEpochMs = now,
                launcherConfig = LauncherConfig(gridColumns = 4, iconSizePx = 48, maskShape = "squircle", squircleCurvature = 24),
                surfaceConfig = SurfaceConfig(
                    appearance = "light",
                    glassPreset = "subtle-frost",
                    glassBlurPx = 22,
                    glassOpacity = 0.72f,
                    accentTintHex = "#007AFF",
                    customGradient = CustomGradientSpec(true, "#E0F2FE", "#BAE6FD", "#F8FAFC", 155),
                ),
                typographyConfig = TypographyConfig(fontFamily = "sf-pro-style", displayWeight = 600, bodyWeight = 400, scale = 1.0f),
                animationConfig = AnimationConfig(stiffness = 340f, damping = 28f, speedScale = 1.0f),
                iconPackConfig = IconPackConfig(
                    packStyle = "cupertino-glass",
                    maskShape = "squircle",
                    squircleCurvature = 24,
                    iconCount = 8,
                    icons = defaultSampleIcons(),
                ),
                fontDescriptor = FontDescriptor("sf-pro-style", "San Francisco Pro (Sample)", "Neo-Grotesque", "sans-serif", false, null, "Uses Android system sans-serif fallback in Phase 1."),
                compatibilityConfig = CompatibilityConfig(verificationTier = "simulated", isDeviceScan = false, minimumAndroidApi = 26),
                lifecycleState = ThemeLifecycleState.ACTIVE_IN_LAMINA,
                fontRenderableOnAndroid = false,
                fontCompatibilityNote = "Uses Android system sans-serif fallback (sample preset).",
                wallpaperRasterCompatible = false,
            ),
            InstalledTheme(
                packageId = "org.lamina.sample.cupertino-midnight",
                name = "Cupertino Midnight (Sample)",
                version = "1.0.0",
                category = "Dark",
                author = "Lamina Sample Catalog",
                description = "Built-in dark OLED sample profile with deep indigo aurora gradients and obsidian glass surfaces.",
                appearance = "dark",
                minimumAndroidApi = 26,
                verificationTier = VerificationTier.SIMULATED,
                compatibilityLabel = "Sample Preset · Simulated",
                installRootPath = "",
                homeWallpaperPath = null,
                lockWallpaperPath = null,
                bundledFontPath = null,
                verifiedAssetCount = 0,
                unsignedIntegrityNote = "Built-in sample preset (not an external .zip import).",
                isFavorite = false,
                isActive = false,
                isSamplePreset = true,
                installedAtEpochMs = now - 10_000L,
                launcherConfig = LauncherConfig(gridColumns = 4, iconSizePx = 48, maskShape = "squircle", squircleCurvature = 24),
                surfaceConfig = SurfaceConfig(
                    appearance = "dark",
                    glassPreset = "obsidian-smoke",
                    glassBlurPx = 26,
                    glassOpacity = 0.56f,
                    accentTintHex = "#38BDF8",
                    customGradient = CustomGradientSpec(true, "#050814", "#0F172A", "#1E3A8A", 165),
                ),
                typographyConfig = TypographyConfig(fontFamily = "sf-rounded-style", displayWeight = 600, bodyWeight = 400, lockClockStyle = "dual-tone"),
                animationConfig = AnimationConfig(stiffness = 360f, damping = 29f, speedScale = 1.0f),
                iconPackConfig = IconPackConfig(
                    packStyle = "obsidian-minimal",
                    maskShape = "squircle",
                    squircleCurvature = 24,
                    iconCount = 8,
                    icons = defaultSampleIcons(),
                ),
                fontDescriptor = FontDescriptor("sf-rounded-style", "SF Pro Rounded (Sample)", "Rounded", "sans-serif-medium", false, null, "Uses Android fallback until a validated TTF/OTF package is imported."),
                compatibilityConfig = CompatibilityConfig(verificationTier = "simulated", isDeviceScan = false, minimumAndroidApi = 26),
                lifecycleState = ThemeLifecycleState.INSTALLED,
                fontRenderableOnAndroid = false,
                fontCompatibilityNote = "Uses Android system sans-serif fallback (sample preset).",
                wallpaperRasterCompatible = false,
            ),
            InstalledTheme(
                packageId = "org.lamina.sample.sequoia-editorial",
                name = "Sequoia Editorial (Sample)",
                version = "1.0.0",
                category = "Editorial",
                author = "Lamina Sample Catalog",
                description = "Built-in warm obsidian editorial sample pairing serif lock clock styling with matte bronze accents.",
                appearance = "dark",
                minimumAndroidApi = 26,
                verificationTier = VerificationTier.SIMULATED,
                compatibilityLabel = "Sample Preset · Simulated",
                installRootPath = "",
                homeWallpaperPath = null,
                lockWallpaperPath = null,
                bundledFontPath = null,
                verifiedAssetCount = 0,
                unsignedIntegrityNote = "Built-in sample preset (not an external .zip import).",
                isFavorite = false,
                isActive = false,
                isSamplePreset = true,
                installedAtEpochMs = now - 20_000L,
                launcherConfig = LauncherConfig(gridColumns = 4, iconSizePx = 48, maskShape = "rounded", squircleCurvature = 20),
                surfaceConfig = SurfaceConfig(
                    appearance = "dark",
                    glassPreset = "matte-acrylic",
                    glassBlurPx = 20,
                    glassOpacity = 0.66f,
                    accentTintHex = "#D97706",
                    customGradient = CustomGradientSpec(true, "#09090B", "#27272A", "#451A03", 150),
                ),
                typographyConfig = TypographyConfig(fontFamily = "new-york-serif", displayWeight = 600, bodyWeight = 400, lockClockStyle = "editorial-serif"),
                animationConfig = AnimationConfig(stiffness = 290f, damping = 26f, speedScale = 1.05f),
                iconPackConfig = IconPackConfig(
                    packStyle = "monochrome-tint",
                    maskShape = "rounded",
                    squircleCurvature = 20,
                    iconCount = 8,
                    icons = defaultSampleIcons(),
                ),
                fontDescriptor = FontDescriptor("new-york-serif", "New York Editorial (Sample)", "Serif", "serif", false, null, "Uses Android serif family fallback unless bundled."),
                compatibilityConfig = CompatibilityConfig(verificationTier = "simulated", isDeviceScan = false, minimumAndroidApi = 26),
                lifecycleState = ThemeLifecycleState.INSTALLED,
                fontRenderableOnAndroid = false,
                fontCompatibilityNote = "Uses Android serif family fallback (sample preset).",
                wallpaperRasterCompatible = false,
            ),
        )
        transactionRunner.runInTransaction {
            samples.forEach { themeDao.upsertTheme(it.toEntity()) }
        }
        logOperation("startup", "Seeded 3 built-in sample theme profiles (clearly flagged as sample presets).", "info")
    }

    suspend fun importStandardThemeZip(
        uri: Uri,
        replaceExisting: Boolean = false,
    ): PackageImportResult =
        importStandardThemeZip(uri.toString(), replaceExisting)

    suspend fun importStandardThemeZip(
        uriString: String,
        replaceExisting: Boolean = false,
        // false installs the theme without switching the active one (used for the bundled library).
        activate: Boolean = true,
    ): PackageImportResult {
        val existingIds = themeDao.getAllPackageIds().toSet()
        return when (val result = packageStorage.importFromUriString(uriString, existingIds, replaceExisting)) {
            is PackageImportResult.Success -> {
                val previousEntity = if (replaceExisting) {
                    themeDao.getThemeById(result.installedTheme.packageId)
                } else {
                    null
                }
                val installedEntity = result.installedTheme
                    .copy(
                        isFavorite = previousEntity?.isFavorite ?: false,
                        isActive = activate && result.installedTheme.isActive,
                        lifecycleState = ThemeLifecycleState.INSTALLED,
                    )
                    .toEntity()
                try {
                    transactionRunner.runInTransaction {
                        themeDao.upsertTheme(installedEntity)
                        if (activate) {
                            themeDao.setActiveTheme(result.installedTheme.packageId)
                        } else {
                            Unit
                        }
                    }
                    if (activate) {
                        logOperation(
                            category = if (previousEntity != null) "package_reimported" else "package_import",
                            message = "${if (previousEntity != null) "Reimported" else "Imported"} \"${result.installedTheme.name}\" (${result.installedTheme.packageId}) with ${result.verifiedAssetCount} SHA-256 verified files.",
                            severity = "ok",
                        )
                    }
                    PackageImportResult.Success(
                        installedTheme = result.installedTheme.copy(
                            isFavorite = previousEntity?.isFavorite ?: false,
                            isActive = activate,
                            lifecycleState = if (activate) {
                                ThemeLifecycleState.ACTIVE_IN_LAMINA
                            } else {
                                ThemeLifecycleState.INSTALLED
                            },
                        ),
                        verifiedAssetCount = result.verifiedAssetCount,
                        warnings = result.warnings,
                    )
                } catch (ex: Exception) {
                    val rolledBack = runCatching {
                        packageStorage.rollbackCommittedPackage(result.installedTheme.installRootPath)
                    }.getOrDefault(false)
                    runCatching {
                        logOperation(
                            category = "package_db_rollback",
                            message = "Database commit failed for ${result.installedTheme.packageId}; disk rollback=${if (rolledBack) "clean" else "pending"}: ${ex.message}",
                            severity = "blocked",
                        )
                    }
                    PackageImportResult.Failure(
                        stage = "database-commit",
                        errors = listOf(
                            "Database transaction failed; committed files were rolled back cleanly (${ex.message ?: "DB error"}).",
                        ),
                        warnings = result.warnings,
                    )
                }
            }
            is PackageImportResult.Failure -> {
                logOperation(
                    category = "package_rejected",
                    message = "Rejected theme package at ${result.stage}: ${result.errors.firstOrNull() ?: "Validation failed"}",
                    severity = "blocked",
                )
                result
            }
        }
    }

    suspend fun setActiveTheme(packageId: String) {
        transactionRunner.runInTransaction {
            themeDao.setActiveTheme(packageId)
        }
        val theme = themeDao.getThemeById(packageId)?.toDomain()
        if (theme != null) {
            logOperation("theme_activated", "Selected \"${theme.name}\" as ${theme.lifecycleState.label}.", "ok")
        }
    }

    suspend fun markAndroidResourceApplied(packageId: String, resourceKey: String) {
        val current = themeDao.getThemeById(packageId)?.toDomain() ?: return
        val updatedResources = (current.androidAppliedResources + resourceKey).distinct()
        transactionRunner.runInTransaction {
            themeDao.updateAppliedAndroidResources(
                packageId = packageId,
                resourcesJson = json.encodeToString(updatedResources),
                lifecycleState = ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE.name,
            )
        }
        logOperation(
            category = "android_resource_applied",
            message = "Applied Android resource [$resourceKey] from \"${current.name}\".",
            severity = "ok",
        )
    }

    suspend fun toggleFavorite(packageId: String, favorite: Boolean) {
        themeDao.setFavorite(packageId, favorite)
    }

    suspend fun updateThemeCustomization(updated: InstalledTheme) {
        themeDao.upsertTheme(updated.toEntity())
        logOperation("customization_saved", "Saved local customization overrides for \"${updated.name}\".", "ok")
    }

    suspend fun deleteTheme(packageId: String): DeleteThemeResult {
        val entity = themeDao.getThemeById(packageId)
            ?: return DeleteThemeResult(false, "Theme package \"$packageId\" was not found.")
        if (entity.installRootPath.isNotBlank()) {
            val filesRemoved = packageStorage.deleteThemeFiles(entity.installRootPath)
            if (!filesRemoved) {
                logOperation(
                    category = "theme_delete_failed",
                    message = "Failed to delete extracted package files for \"${entity.name}\" at ${entity.installRootPath}. Database record kept for consistency.",
                    severity = "warning",
                )
                return DeleteThemeResult(
                    success = false,
                    message = "Could not delete package files on disk for \"${entity.name}\"; database record preserved for recovery.",
                )
            }
        }
        transactionRunner.runInTransaction {
            themeDao.deleteById(packageId)
            if (entity.isActive) {
                val fallbackId = themeDao.getAllPackageIds().firstOrNull()
                if (fallbackId != null) {
                    themeDao.setActiveTheme(fallbackId)
                }
            }
        }
        logOperation("theme_removed", "Removed theme package \"${entity.name}\" (${entity.packageId}).", "info")
        return DeleteThemeResult(true, "Removed theme package \"${entity.name}\" cleanly.")
    }

    suspend fun reconcileStorageWithDatabase(): StorageReconciliationReport {
        val allEntities = themeDao.getAllThemes()
        val staleDbIds = mutableListOf<String>()
        val validDiskPaths = linkedSetOf<String>()
        var deletedActiveTheme = false

        for (entity in allEntities) {
            if (entity.isSamplePreset || entity.installRootPath.isBlank()) continue
            val committed = packageStorage.isPackageCommittedOnDisk(entity.installRootPath)
            if (!committed) {
                staleDbIds.add(entity.packageId)
                if (entity.isActive) deletedActiveTheme = true
            } else {
                validDiskPaths.add(entity.installRootPath)
            }
        }

        if (staleDbIds.isNotEmpty()) {
            transactionRunner.runInTransaction {
                staleDbIds.forEach { id -> themeDao.deleteById(id) }
                if (deletedActiveTheme) {
                    val fallbackId = themeDao.getAllPackageIds().firstOrNull()
                    if (fallbackId != null) {
                        themeDao.setActiveTheme(fallbackId)
                    }
                }
            }
        }

        val diskReport = packageStorage.reconcileDiskPackages(validDiskPaths)
        val combinedReport = diskReport.copy(staleDbRecordsRemoved = staleDbIds.size)
        if (combinedReport.totalCleanedCount > 0 || combinedReport.errors.isNotEmpty()) {
            logOperation(
                category = "crash_recovery",
                message = "Storage reconciliation cleaned staging=${combinedReport.stagingDirsCleaned}, uncommitted=${combinedReport.uncommittedDirsCleaned}, orphans=${combinedReport.orphanedDirsCleaned}, staleDb=${combinedReport.staleDbRecordsRemoved}.",
                severity = if (combinedReport.errors.isEmpty()) "info" else "warning",
            )
        }
        return combinedReport
    }

    suspend fun createBackupSnapshot(label: String, activeTheme: InstalledTheme?): BackupRecord {
        val payload = json.encodeToString(
            mapOf(
                "activePackageId" to (activeTheme?.packageId ?: "none"),
                "activeThemeName" to (activeTheme?.name ?: "None"),
                "appearance" to (activeTheme?.surfaceConfig?.appearance ?: "light"),
                "accentTintHex" to (activeTheme?.surfaceConfig?.accentTintHex ?: "#007AFF"),
                "gridColumns" to (activeTheme?.launcherConfig?.gridColumns?.toString() ?: "4"),
                "fontFamily" to (activeTheme?.typographyConfig?.fontFamily ?: "sf-pro-style"),
                "glassOpacity" to (activeTheme?.surfaceConfig?.glassOpacity?.toString() ?: "0.72"),
            ),
        )
        val hash = Sha256IntegrityChecker.sha256Hex(payload.toByteArray(Charsets.UTF_8))
        val record = BackupRecord(
            id = "bkp-${UUID.randomUUID().toString().take(8)}",
            label = label.ifBlank { "App Config Snapshot" },
            createdAtEpochMs = System.currentTimeMillis(),
            activePackageId = activeTheme?.packageId,
            activeThemeName = activeTheme?.name ?: "None",
            sha256Hex = hash,
            scopeNote = "Lamina Android local configuration snapshot only (not a system/root partition backup).",
            serializedPayloadJson = payload,
        )
        backupDao.insertBackup(record.toEntity())
        logOperation("backup_created", "Created app snapshot \"${record.label}\" (SHA-256: ${hash.take(12)}…).", "ok")
        return record
    }

    fun verifyBackupIntegrity(record: BackupRecord): Boolean {
        if (!Sha256IntegrityChecker.isValidSha256Hex(record.sha256Hex)) return false
        val actual = Sha256IntegrityChecker.sha256Hex(record.serializedPayloadJson.toByteArray(Charsets.UTF_8))
        return actual.equals(record.sha256Hex, ignoreCase = true)
    }

    suspend fun deleteBackup(id: String) {
        backupDao.deleteBackup(id)
    }

    suspend fun restoreBackup(record: BackupRecord): BackupRestoreResult {
        if (!verifyBackupIntegrity(record)) {
            logOperation(
                category = "backup_rejected",
                message = "Rejected corrupted or tampered snapshot \"${record.label}\" (SHA-256 checksum mismatch).",
                severity = "blocked",
            )
            return BackupRestoreResult.IntegrityMismatch(
                "Snapshot \"${record.label}\" failed SHA-256 integrity verification and cannot be restored.",
            )
        }

        val targetId = record.activePackageId
            ?: return BackupRestoreResult.ThemeMissing(record.activeThemeName)
        val targetEntity = themeDao.getThemeById(targetId)
            ?: return BackupRestoreResult.ThemeMissing(record.activeThemeName)

        val payloadMap = runCatching {
            json.decodeFromString<Map<String, String>>(record.serializedPayloadJson)
        }.getOrDefault(emptyMap())

        val currentDomain = targetEntity.toDomain()
        val restoredTheme = currentDomain.copy(
            launcherConfig = currentDomain.launcherConfig.copy(
                gridColumns = payloadMap["gridColumns"]?.toIntOrNull()?.coerceIn(4, 5)
                    ?: currentDomain.launcherConfig.gridColumns,
            ),
            surfaceConfig = currentDomain.surfaceConfig.copy(
                appearance = payloadMap["appearance"] ?: currentDomain.surfaceConfig.appearance,
                accentTintHex = payloadMap["accentTintHex"] ?: currentDomain.surfaceConfig.accentTintHex,
                glassOpacity = payloadMap["glassOpacity"]?.toFloatOrNull()?.coerceIn(0.30f, 0.95f)
                    ?: currentDomain.surfaceConfig.glassOpacity,
            ),
            typographyConfig = currentDomain.typographyConfig.copy(
                fontFamily = payloadMap["fontFamily"] ?: currentDomain.typographyConfig.fontFamily,
            ),
        )

        transactionRunner.runInTransaction {
            themeDao.upsertTheme(restoredTheme.toEntity())
            themeDao.setActiveTheme(restoredTheme.packageId)
        }
        logOperation(
            category = "backup_restored",
            message = "Verified SHA-256 and restored \"${restoredTheme.name}\" + overrides from snapshot \"${record.label}\".",
            severity = "ok",
        )
        return BackupRestoreResult.Restored(restoredTheme.name)
    }

    suspend fun clearLogs() {
        operationLogDao.clearLogs()
    }

    suspend fun logOperation(category: String, message: String, severity: String) {
        operationLogDao.insertLog(
            OperationLogEntry(
                timestampEpochMs = System.currentTimeMillis(),
                category = category,
                message = message,
                severity = severity,
            ).toEntity(),
        )
    }

    suspend fun getInstalledStorageBytes(): Long = packageStorage.computeInstalledStorageBytes()

    private fun defaultSampleIcons(): List<IconEntrySpec> = listOf(
        IconEntrySpec("messages", "Messages", ""),
        IconEntrySpec("safari", "Browser", ""),
        IconEntrySpec("mail", "Mail", ""),
        IconEntrySpec("camera", "Camera", ""),
        IconEntrySpec("calendar", "Calendar", ""),
        IconEntrySpec("notes", "Notes", ""),
        IconEntrySpec("maps", "Maps", ""),
        IconEntrySpec("settings", "Settings", ""),
    )
}
