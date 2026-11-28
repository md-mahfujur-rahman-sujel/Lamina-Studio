package org.lamina.android.core.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.runtime.PackageImportResult
import org.lamina.android.core.runtime.PackageStorageGateway
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import org.lamina.android.core.runtime.StorageReconciliationReport
import org.lamina.android.core.runtime.TransactionalPackageExtractor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemeRepositoryConsistencyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeThemeDao : ThemeDao {
        val rows = linkedMapOf<String, InstalledThemeEntity>()
        val flow = MutableStateFlow<List<InstalledThemeEntity>>(emptyList())
        var failNextUpsert: Boolean = false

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
            if (failNextUpsert) {
                failNextUpsert = false
                error("Simulated SQLite disk-full exception")
            }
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

    private class FakeBackupDao : BackupDao {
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

    private class FakeOperationLogDao : OperationLogDao {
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

    private class DiskPackageStorageGateway(
        private val themesRootDir: File,
        private val stagingRootDir: File,
        private val archives: Map<String, ByteArray>,
    ) : PackageStorageGateway {
        var simulateDeleteFailure = false

        override suspend fun importFromUriString(
            uriString: String,
            existingPackageIds: Set<String>,
            allowReplaceExisting: Boolean,
        ): PackageImportResult {
            val bytes = archives[uriString] ?: return PackageImportResult.Failure("saf-read", listOf("Missing archive"))
            return TransactionalPackageExtractor(themesRootDir, stagingRootDir)
                .importFromStream(
                    zipInputStream = ByteArrayInputStream(bytes),
                    existingPackageIds = existingPackageIds,
                    allowReplaceExisting = allowReplaceExisting,
                )
        }

        override suspend fun deleteThemeFiles(installRootPath: String): Boolean {
            if (simulateDeleteFailure) return false
            if (installRootPath.isBlank()) return true
            val f = File(installRootPath)
            return if (f.exists()) f.deleteRecursively() else true
        }

        override suspend fun rollbackCommittedPackage(installRootPath: String): Boolean {
            val f = File(installRootPath)
            return if (f.exists()) f.deleteRecursively() else true
        }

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

    private fun buildPackageZip(packageId: String): ByteArray {
        val launcher = """{"gridColumns":4,"iconSizePx":48,"maskShape":"squircle","squircleCurvature":24}""".toByteArray()
        val surface = """{"appearance":"dark","glassPreset":"obsidian-smoke","glassBlurPx":22,"glassOpacity":0.64,"accentTintHex":"#38BDF8"}""".toByteArray()
        val typography = """{"fontFamily":"sf-pro-style","displayWeight":600,"bodyWeight":400,"scale":1.0}""".toByteArray()
        val wall = """<svg xmlns="http://www.w3.org/2000/svg"><rect width="100" height="100" fill="#0f172a"/></svg>""".toByteArray()
        val manifest = """
            {
              "schemaVersion": 2,
              "format": "lamina-theme-package",
              "packageType": "standard-theme",
              "id": "$packageId",
              "name": "Cupertino Midnight",
              "version": "1.0.0",
              "components": {
                "wallpapers": ["assets/wallpapers/home.svg"],
                "launcher": "config/launcher.json",
                "surface": "config/surface.json",
                "typography": "config/typography.json"
              },
              "requirements": { "rootRequired": false, "minimumAndroidApi": 33 },
              "integrity": {
                "algorithm": "SHA-256",
                "assets": {
                  "config/launcher.json": "${Sha256IntegrityChecker.sha256Hex(launcher)}",
                  "config/surface.json": "${Sha256IntegrityChecker.sha256Hex(surface)}",
                  "config/typography.json": "${Sha256IntegrityChecker.sha256Hex(typography)}",
                  "assets/wallpapers/home.svg": "${Sha256IntegrityChecker.sha256Hex(wall)}"
                }
              }
            }
        """.trimIndent().toByteArray()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            listOf(
                "manifest.json" to manifest,
                "config/launcher.json" to launcher,
                "config/surface.json" to surface,
                "config/typography.json" to typography,
                "assets/wallpapers/home.svg" to wall,
            ).forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun directTxRunner() = object : DatabaseTransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }

    @Test
    fun `database insert failure rolls back committed theme directory cleanly`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val uri = "content://lamina/pkg.zip"
        val dao = FakeThemeDao()
        val storage = DiskPackageStorageGateway(themesDir, stagingDir, mapOf(uri to buildPackageZip("org.lamina.db.fail")))
        val repo = ThemeRepository(dao, FakeBackupDao(), FakeOperationLogDao(), storage, directTxRunner())

        dao.failNextUpsert = true
        val res = repo.importStandardThemeZip(uri)

        assertTrue(res is PackageImportResult.Failure)
        assertEquals("database-commit", (res as PackageImportResult.Failure).stage)
        assertEquals(0, themesDir.listFiles()?.size ?: 0)
        assertEquals(0, dao.getAllPackageIds().size)
    }

    @Test
    fun `startup reconciliation cleans interrupted staging, uncommitted folders, orphan folders, and missing-disk DB rows`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val uri = "content://lamina/ok.zip"
        val dao = FakeThemeDao()
        val storage = DiskPackageStorageGateway(themesDir, stagingDir, mapOf(uri to buildPackageZip("org.lamina.valid")))
        val repo = ThemeRepository(dao, FakeBackupDao(), FakeOperationLogDao(), storage, directTxRunner())

        repo.ensureSamplePresetsSeeded()
        val okRes = repo.importStandardThemeZip(uri)
        assertTrue(okRes is PackageImportResult.Success)

        // Simulate crash debris:
        File(stagingDir, "tx-interrupted").apply { mkdirs(); File(this, "partial.bin").writeText("x") }
        File(themesDir, "uncommitted.pkg").apply { mkdirs(); File(this, "manifest.json").writeText("{}") } // no .lamina_committed
        File(themesDir, "orphan.pkg").apply {
            mkdirs()
            File(this, TransactionalPackageExtractor.COMMIT_MARKER_FILE).writeText("orphan")
        }
        // Simulate stale DB row whose directory vanished on disk
        val validEntity = dao.getThemeById("org.lamina.valid")!!
        dao.upsertTheme(validEntity.copy(packageId = "org.lamina.missing.disk", installRootPath = File(themesDir, "does-not-exist").absolutePath, isActive = false))

        val report = repo.reconcileStorageWithDatabase()

        assertEquals(1, report.stagingDirsCleaned)
        assertEquals(1, report.uncommittedDirsCleaned)
        assertEquals(1, report.orphanedDirsCleaned)
        assertEquals(1, report.staleDbRecordsRemoved)
        assertFalse(File(themesDir, "uncommitted.pkg").exists())
        assertFalse(File(themesDir, "orphan.pkg").exists())
        assertTrue(File(validEntity.installRootPath).exists())
        assertEquals(null, dao.getThemeById("org.lamina.missing.disk"))
    }

    @Test
    fun `theme deletion removes files and DB row cleanly, or preserves DB row when disk delete fails`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val uri = "content://lamina/del.zip"
        val dao = FakeThemeDao()
        val storage = DiskPackageStorageGateway(themesDir, stagingDir, mapOf(uri to buildPackageZip("org.lamina.del")))
        val repo = ThemeRepository(dao, FakeBackupDao(), FakeOperationLogDao(), storage, directTxRunner())

        repo.ensureSamplePresetsSeeded()
        val imported = repo.importStandardThemeZip(uri) as PackageImportResult.Success
        val pkgDir = File(imported.installedTheme.installRootPath)
        assertTrue(pkgDir.exists())

        storage.simulateDeleteFailure = true
        val failedDelete = repo.deleteTheme("org.lamina.del")
        assertFalse(failedDelete.success)
        assertNotNull(dao.getThemeById("org.lamina.del"))

        storage.simulateDeleteFailure = false
        val okDelete = repo.deleteTheme("org.lamina.del")
        assertTrue(okDelete.success)
        assertEquals(null, dao.getThemeById("org.lamina.del"))
        assertFalse(pkgDir.exists())
        // Fallback sample preset became active
        assertTrue(dao.getAllThemes().any { it.isActive })
    }

    @Test
    fun `theme lifecycle states distinguish active in-app selection from applied Android resource`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val uri = "content://lamina/life.zip"
        val dao = FakeThemeDao()
        val storage = DiskPackageStorageGateway(themesDir, stagingDir, mapOf(uri to buildPackageZip("org.lamina.life")))
        val repo = ThemeRepository(dao, FakeBackupDao(), FakeOperationLogDao(), storage, directTxRunner())

        repo.ensureSamplePresetsSeeded()
        val imported = repo.importStandardThemeZip(uri) as PackageImportResult.Success
        assertEquals(ThemeLifecycleState.ACTIVE_IN_LAMINA, imported.installedTheme.lifecycleState)

        repo.markAndroidResourceApplied("org.lamina.life", "home_wallpaper")
        val afterApply = dao.getThemeById("org.lamina.life")!!.toDomain()
        assertEquals(ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE, afterApply.lifecycleState)
        assertEquals(listOf("home_wallpaper"), afterApply.androidAppliedResources)

        // Switching preview to sample preset leaves APPLIED_TO_ANDROID_RESOURCE intact while reverting non-applied active theme
        repo.setActiveTheme("org.lamina.sample.cupertino-frost")
        val frost = dao.getThemeById("org.lamina.sample.cupertino-frost")!!.toDomain()
        val lifeAfterSwitch = dao.getThemeById("org.lamina.life")!!.toDomain()
        assertEquals(ThemeLifecycleState.ACTIVE_IN_LAMINA, frost.lifecycleState)
        assertEquals(ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE, lifeAfterSwitch.lifecycleState)
        assertFalse(lifeAfterSwitch.isActive)
    }

    @Test
    fun `backup snapshot verifies SHA-256 on restore, restores overrides, and rejects tampered payloads`() = runTest {
        val themesDir = tempFolder.newFolder("lamina_themes")
        val stagingDir = tempFolder.newFolder("lamina_staging")
        val dao = FakeThemeDao()
        val storage = DiskPackageStorageGateway(themesDir, stagingDir, emptyMap())
        val repo = ThemeRepository(dao, FakeBackupDao(), FakeOperationLogDao(), storage, directTxRunner())

        repo.ensureSamplePresetsSeeded()
        val frost = dao.getThemeById("org.lamina.sample.cupertino-frost")!!.toDomain()
        val customized = frost.copy(
            launcherConfig = frost.launcherConfig.copy(gridColumns = 5),
            surfaceConfig = frost.surfaceConfig.copy(accentTintHex = "#FF2D55", glassOpacity = 0.85f),
        )
        repo.updateThemeCustomization(customized)
        val snapshot = repo.createBackupSnapshot("5-col pink", customized)

        // Mutate theme & switch active elsewhere
        repo.updateThemeCustomization(customized.copy(launcherConfig = customized.launcherConfig.copy(gridColumns = 4)))
        repo.setActiveTheme("org.lamina.sample.cupertino-midnight")

        // Tampered snapshot must fail SHA-256 check
        val tampered = snapshot.copy(serializedPayloadJson = snapshot.serializedPayloadJson.replace("#FF2D55", "#000000"))
        val tamperedResult = repo.restoreBackup(tampered)
        assertTrue(tamperedResult is BackupRestoreResult.IntegrityMismatch)
        assertTrue(dao.getThemeById("org.lamina.sample.cupertino-midnight")!!.isActive)

        // Valid snapshot restores active theme + saved overrides
        val validResult = repo.restoreBackup(snapshot)
        assertTrue(validResult is BackupRestoreResult.Restored)
        val restored = dao.getThemeById("org.lamina.sample.cupertino-frost")!!.toDomain()
        assertTrue(restored.isActive)
        assertEquals(5, restored.launcherConfig.gridColumns)
        assertEquals("#FF2D55", restored.surfaceConfig.accentTintHex)
    }
}
