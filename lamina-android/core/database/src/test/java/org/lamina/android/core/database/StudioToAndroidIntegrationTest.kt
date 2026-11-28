package org.lamina.android.core.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.runtime.PackageImportResult
import org.lamina.android.core.runtime.PackageStorageGateway
import org.lamina.android.core.runtime.StorageReconciliationReport
import org.lamina.android.core.runtime.TransactionalPackageExtractor
import java.io.ByteArrayInputStream
import java.io.File

/**
 * End-to-end Phase 1.5 integration tests verifying real .zip archives exported by Lamina Studio
 * (`src/engine/themeEngine.ts`) against Lamina Android's runtime extractor, validator, repository,
 * lifecycle state machine, persistence/restart reconciliation, reimport flows, and error rejection.
 */
class StudioToAndroidIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryThemeDao : ThemeDao {
        val rows = linkedMapOf<String, InstalledThemeEntity>()
        val flow = MutableStateFlow<List<InstalledThemeEntity>>(emptyList())

        private fun publish() {
            flow.value = rows.values.toList()
        }

        override fun observeAllThemes(): Flow<List<InstalledThemeEntity>> = flow
        override suspend fun getAllThemes(): List<InstalledThemeEntity> = rows.values.toList()
        override fun observeThemeById(packageId: String): Flow<InstalledThemeEntity?> =
            flow.map { list -> list.firstOrNull { it.packageId == packageId } }
        override suspend fun getAllPackageIds(): List<String> = rows.keys.toList()
        override suspend fun getThemeById(packageId: String): InstalledThemeEntity? = rows[packageId]

        override suspend fun upsertTheme(entity: InstalledThemeEntity) {
            rows[entity.packageId] = entity
            publish()
        }

        override suspend fun setFavorite(packageId: String, favorite: Boolean) {
            rows[packageId]?.let { rows[packageId] = it.copy(isFavorite = favorite) }
            publish()
        }

        override suspend fun clearAllActive() {
            rows.replaceAll { _, e ->
                val nextState = if (e.lifecycleState == ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE.name) {
                    ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE.name
                } else {
                    ThemeLifecycleState.INSTALLED.name
                }
                e.copy(isActive = false, lifecycleState = nextState)
            }
            publish()
        }

        override suspend fun markActive(packageId: String) {
            rows[packageId]?.let { e ->
                val nextState = if (e.lifecycleState == ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE.name) {
                    ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE.name
                } else {
                    ThemeLifecycleState.ACTIVE_IN_LAMINA.name
                }
                rows[packageId] = e.copy(isActive = true, lifecycleState = nextState)
            }
            publish()
        }

        override suspend fun updateAppliedAndroidResources(
            packageId: String,
            resourcesJson: String,
            lifecycleState: String,
        ) {
            rows[packageId]?.let {
                rows[packageId] = it.copy(
                    androidAppliedResourcesJson = resourcesJson,
                    lifecycleState = lifecycleState,
                )
            }
            publish()
        }

        override suspend fun deleteById(packageId: String) {
            rows.remove(packageId)
            publish()
        }
    }

    private class InMemoryBackupDao : BackupDao {
        val rows = linkedMapOf<String, BackupRecordEntity>()
        val flow = MutableStateFlow<List<BackupRecordEntity>>(emptyList())
        override fun observeAllBackups(): Flow<List<BackupRecordEntity>> = flow
        override suspend fun insertBackup(record: BackupRecordEntity) {
            rows[record.id] = record
            flow.value = rows.values.toList()
        }
        override suspend fun deleteBackup(id: String) {
            rows.remove(id)
            flow.value = rows.values.toList()
        }
    }

    private class InMemoryOperationLogDao : OperationLogDao {
        val entries = mutableListOf<OperationLogEntity>()
        val flow = MutableStateFlow<List<OperationLogEntity>>(emptyList())
        override fun observeRecentLogs(): Flow<List<OperationLogEntity>> = flow
        override suspend fun insertLog(entry: OperationLogEntity) {
            entries.add(entry)
            flow.value = entries.toList()
        }
        override suspend fun clearLogs() {
            entries.clear()
            flow.value = emptyList()
        }
    }

    private class RealDiskStorageGateway(
        private val themesRootDir: File,
        private val stagingRootDir: File,
        private val archives: MutableMap<String, ByteArray>,
    ) : PackageStorageGateway {
        override suspend fun importFromUriString(
            uriString: String,
            existingPackageIds: Set<String>,
            allowReplaceExisting: Boolean,
        ): PackageImportResult {
            val bytes = archives[uriString]
                ?: return PackageImportResult.Failure("saf-read", listOf("Archive not found: $uriString"))
            return TransactionalPackageExtractor(themesRootDir, stagingRootDir)
                .importFromStream(
                    zipInputStream = ByteArrayInputStream(bytes),
                    existingPackageIds = existingPackageIds,
                    allowReplaceExisting = allowReplaceExisting,
                )
        }

        override suspend fun deleteThemeFiles(installRootPath: String): Boolean {
            if (installRootPath.isBlank()) return true
            val f = File(installRootPath)
            return if (f.exists()) f.deleteRecursively() else true
        }

        override suspend fun rollbackCommittedPackage(installRootPath: String): Boolean =
            deleteThemeFiles(installRootPath)

        override suspend fun isPackageCommittedOnDisk(installRootPath: String): Boolean {
            val dir = File(installRootPath)
            return dir.isDirectory && File(dir, TransactionalPackageExtractor.COMMIT_MARKER_FILE).isFile
        }

        override suspend fun reconcileDiskPackages(validInstallPaths: Set<String>): StorageReconciliationReport {
            var stagingCleaned = 0
            var uncommittedCleaned = 0
            var orphanedCleaned = 0
            if (stagingRootDir.exists()) {
                stagingRootDir.listFiles().orEmpty().forEach {
                    if (it.deleteRecursively()) stagingCleaned++
                }
            }
            val canonicalValid = validInstallPaths.map { File(it).canonicalPath }.toSet()
            if (themesRootDir.exists()) {
                themesRootDir.listFiles().orEmpty().forEach { dir ->
                    val marker = File(dir, TransactionalPackageExtractor.COMMIT_MARKER_FILE)
                    when {
                        !dir.isDirectory || !marker.isFile -> if (dir.deleteRecursively()) uncommittedCleaned++
                        dir.canonicalPath !in canonicalValid -> if (dir.deleteRecursively()) orphanedCleaned++
                    }
                }
            }
            return StorageReconciliationReport(stagingCleaned, uncommittedCleaned, orphanedCleaned)
        }

        override suspend fun computeInstalledStorageBytes(): Long =
            if (!themesRootDir.exists()) 0L else themesRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun loadFixtureBytes(resourceName: String): ByteArray =
        requireNotNull(javaClass.classLoader?.getResourceAsStream(resourceName)) {
            "Missing test fixture: $resourceName"
        }.use { it.readBytes() }

    private fun directTxRunner() = object : DatabaseTransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }

    @Test
    fun `real Studio Cupertino Frost and Midnight packages import end-to-end, persist across restart, and preserve lifecycle separation`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val dao = InMemoryThemeDao()
        val backupDao = InMemoryBackupDao()
        val logDao = InMemoryOperationLogDao()

        val frostBytes = loadFixtureBytes("studio_cupertino_frost_v2.zip")
        val midnightBytes = loadFixtureBytes("studio_cupertino_midnight_raster_ttf_v2.zip")

        val archives = mutableMapOf(
            "content://studio/frost.zip" to frostBytes,
            "content://studio/midnight.zip" to midnightBytes,
        )
        val storage = RealDiskStorageGateway(themesDir, stagingDir, archives)
        val repo = ThemeRepository(dao, backupDao, logDao, storage, directTxRunner())

        repo.ensureSamplePresetsSeeded()

        // 1. Import real Studio SVG/fallback package (Cupertino Frost)
        val frostRes = repo.importStandardThemeZip("content://studio/frost.zip")
        assertTrue(frostRes is PackageImportResult.Success)
        val frost = (frostRes as PackageImportResult.Success).installedTheme
        assertEquals("org.lamina.theme.cupertino-frost", frost.packageId)
        assertEquals("Cupertino Frost", frost.name)
        assertEquals("Lamina Design System", frost.author)
        assertEquals("1.0.0", frost.version)
        assertEquals(22, frostRes.verifiedAssetCount)
        assertEquals(12, frost.iconPackConfig.icons.size)
        assertEquals(4, frost.launcherConfig.gridColumns)
        assertEquals(0.72f, frost.surfaceConfig.glassOpacity, 0.001f)
        assertEquals(340f, frost.animationConfig.stiffness, 0.01f)
        assertFalse(frost.wallpaperRasterCompatible)
        assertFalse(frost.fontRenderableOnAndroid)
        assertEquals(ThemeLifecycleState.ACTIVE_IN_LAMINA, frost.lifecycleState)
        assertTrue(frostRes.warnings.any { it.contains("WallpaperManager") })

        // 2. Import real Studio Raster JPEG + TTF package (Cupertino Midnight)
        val midnightRes = repo.importStandardThemeZip("content://studio/midnight.zip")
        assertTrue(midnightRes is PackageImportResult.Success)
        val midnight = (midnightRes as PackageImportResult.Success).installedTheme
        assertEquals("org.lamina.theme.cupertino-midnight", midnight.packageId)
        assertEquals(23, midnightRes.verifiedAssetCount)
        assertTrue(midnight.wallpaperRasterCompatible)
        assertTrue(midnight.fontRenderableOnAndroid)
        assertNotNull(midnight.bundledFontPath)
        assertTrue(File(midnight.bundledFontPath!!).exists())
        assertTrue(File(midnight.homeWallpaperPath!!).exists())

        // 3. Apply Android resource on Midnight and verify lifecycle separation when switching active theme
        repo.markAndroidResourceApplied(midnight.packageId, "home_wallpaper")
        repo.setActiveTheme(frost.packageId)

        // 4. Simulate cold app restart with new ThemeRepository instance over persisted DAO + disk
        val restartedRepo = ThemeRepository(dao, backupDao, logDao, storage, directTxRunner())
        val reconcileReport = restartedRepo.reconcileStorageWithDatabase()
        assertEquals(0, reconcileReport.totalCleanedCount)

        val persistedFrost = dao.getThemeById(frost.packageId)!!.toDomain()
        val persistedMidnight = dao.getThemeById(midnight.packageId)!!.toDomain()
        assertTrue(persistedFrost.isActive)
        assertEquals(ThemeLifecycleState.ACTIVE_IN_LAMINA, persistedFrost.lifecycleState)
        assertFalse(persistedMidnight.isActive)
        assertEquals(ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE, persistedMidnight.lifecycleState)
        assertEquals(listOf("home_wallpaper"), persistedMidnight.androidAppliedResources)
        assertTrue(restartedRepo.getInstalledStorageBytes() > 500_000L)
    }

    @Test
    fun `Studio root dev scaffold is rejected cleanly and reimport workflows protect against invalid replacements`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val dao = InMemoryThemeDao()
        val storage = RealDiskStorageGateway(
            themesDir,
            stagingDir,
            mutableMapOf(
                "content://studio/frost.zip" to loadFixtureBytes("studio_cupertino_frost_v2.zip"),
                "content://studio/scaffold.zip" to loadFixtureBytes("studio_root_dev_scaffold.zip"),
                "content://studio/corrupt.zip" to "corrupted-non-zip-payload".toByteArray(),
            ),
        )
        val repo = ThemeRepository(dao, InMemoryBackupDao(), InMemoryOperationLogDao(), storage, directTxRunner())

        // 1. Studio Root Dev Scaffold must be rejected cleanly
        val scaffoldRes = repo.importStandardThemeZip("content://studio/scaffold.zip")
        assertTrue(scaffoldRes is PackageImportResult.Failure)
        assertEquals(0, dao.getAllPackageIds().size)
        assertEquals(0, themesDir.listFiles()?.size ?: 0)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)

        // 2. Import Frost normally, favorite it, verify duplicate rejection by default
        val firstImport = repo.importStandardThemeZip("content://studio/frost.zip")
        assertTrue(firstImport is PackageImportResult.Success)
        repo.toggleFavorite("org.lamina.theme.cupertino-frost", true)

        val dupImport = repo.importStandardThemeZip("content://studio/frost.zip", replaceExisting = false)
        assertTrue(dupImport is PackageImportResult.Failure)
        assertTrue((dupImport as PackageImportResult.Failure).errors.any { it.contains("Duplicate package identifier") })

        // 3. Invalid replacement archive must fail BEFORE touching existing installed package
        val failedReplace = repo.importStandardThemeZip("content://studio/corrupt.zip", replaceExisting = true)
        assertTrue(failedReplace is PackageImportResult.Failure)
        val intactEntity = dao.getThemeById("org.lamina.theme.cupertino-frost")
        assertNotNull(intactEntity)
        assertTrue(File(intactEntity!!.installRootPath, TransactionalPackageExtractor.COMMIT_MARKER_FILE).exists())

        // 4. Valid replacement reimport succeeds and preserves favorite flag
        val okReplace = repo.importStandardThemeZip("content://studio/frost.zip", replaceExisting = true)
        assertTrue(okReplace is PackageImportResult.Success)
        val replacedDomain = (okReplace as PackageImportResult.Success).installedTheme
        assertTrue(replacedDomain.isFavorite)
        assertTrue(File(replacedDomain.installRootPath, TransactionalPackageExtractor.COMMIT_MARKER_FILE).exists())

        // 5. Delete + Reimport cleans folder & DB row then imports fresh
        val delRes = repo.deleteTheme("org.lamina.theme.cupertino-frost")
        assertTrue(delRes.success)
        assertNull(dao.getThemeById("org.lamina.theme.cupertino-frost"))
        assertEquals(0, themesDir.listFiles()?.size ?: 0)

        val reimportedAfterDelete = repo.importStandardThemeZip("content://studio/frost.zip", replaceExisting = false)
        assertTrue(reimportedAfterDelete is PackageImportResult.Success)
        assertFalse((reimportedAfterDelete as PackageImportResult.Success).installedTheme.isFavorite)
        assertEquals(0, stagingDir.listFiles()?.size ?: 0)
    }
}
