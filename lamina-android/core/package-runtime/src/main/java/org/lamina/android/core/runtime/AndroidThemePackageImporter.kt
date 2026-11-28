package org.lamina.android.core.runtime

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidThemePackageImporter @Inject constructor(
    @ApplicationContext private val context: Context,
) : PackageStorageGateway {
    private val themesRootDir: File
        get() = File(context.filesDir, "lamina_themes")

    private val stagingRootDir: File
        get() = File(context.cacheDir, "lamina_staging")

    override suspend fun importFromUriString(
        uriString: String,
        existingPackageIds: Set<String>,
        allowReplaceExisting: Boolean,
    ): PackageImportResult = importFromUri(Uri.parse(uriString), existingPackageIds, allowReplaceExisting)

    suspend fun importFromUri(
        uri: Uri,
        existingPackageIds: Set<String>,
        allowReplaceExisting: Boolean = false,
    ): PackageImportResult = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: return@withContext PackageImportResult.Failure(
                stage = "saf-read",
                errors = listOf("Unable to open selected document URI via Storage Access Framework."),
            )
        stream.use { input ->
            val extractor = TransactionalPackageExtractor(
                installedThemesDir = themesRootDir,
                stagingRootDir = stagingRootDir,
            )
            extractor.importFromStream(
                zipInputStream = input,
                existingPackageIds = existingPackageIds,
                allowReplaceExisting = allowReplaceExisting,
            )
        }
    }

    override suspend fun deleteThemeFiles(installRootPath: String): Boolean = withContext(Dispatchers.IO) {
        if (installRootPath.isBlank()) return@withContext true
        val rootCanonical = themesRootDir.canonicalFile
        val targetCanonical = File(installRootPath).canonicalFile
        if (!targetCanonical.path.startsWith(rootCanonical.path + File.separator)) {
            return@withContext false
        }
        if (targetCanonical.exists()) targetCanonical.deleteRecursively() else true
    }

    override suspend fun rollbackCommittedPackage(installRootPath: String): Boolean =
        deleteThemeFiles(installRootPath)

    override suspend fun isPackageCommittedOnDisk(installRootPath: String): Boolean = withContext(Dispatchers.IO) {
        if (installRootPath.isBlank()) return@withContext false
        val rootCanonical = themesRootDir.canonicalFile
        val targetCanonical = File(installRootPath).canonicalFile
        if (!targetCanonical.path.startsWith(rootCanonical.path + File.separator)) {
            return@withContext false
        }
        targetCanonical.isDirectory && File(targetCanonical, TransactionalPackageExtractor.COMMIT_MARKER_FILE).isFile
    }

    override suspend fun reconcileDiskPackages(validInstallPaths: Set<String>): StorageReconciliationReport =
        withContext(Dispatchers.IO) {
            var stagingCleaned = 0
            var uncommittedCleaned = 0
            var orphanedCleaned = 0
            val errors = mutableListOf<String>()

            if (stagingRootDir.exists()) {
                stagingRootDir.listFiles().orEmpty().forEach { entry ->
                    if (entry.deleteRecursively()) {
                        stagingCleaned++
                    } else {
                        errors.add("Unable to delete leftover staging entry: ${entry.name}")
                    }
                }
            }

            val canonicalValidPaths = validInstallPaths
                .filter { it.isNotBlank() }
                .mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }
                .toSet()

            if (themesRootDir.exists()) {
                themesRootDir.listFiles().orEmpty().forEach { dir ->
                    val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: dir.absolutePath
                    val marker = File(dir, TransactionalPackageExtractor.COMMIT_MARKER_FILE)
                    when {
                        !dir.isDirectory || !marker.isFile -> {
                            if (dir.deleteRecursively()) {
                                uncommittedCleaned++
                            } else {
                                errors.add("Unable to clean uncommitted theme directory: ${dir.name}")
                            }
                        }
                        canonical !in canonicalValidPaths -> {
                            if (dir.deleteRecursively()) {
                                orphanedCleaned++
                            } else {
                                errors.add("Unable to clean orphaned theme directory: ${dir.name}")
                            }
                        }
                    }
                }
            }

            StorageReconciliationReport(
                stagingDirsCleaned = stagingCleaned,
                uncommittedDirsCleaned = uncommittedCleaned,
                orphanedDirsCleaned = orphanedCleaned,
                errors = errors,
            )
        }

    override suspend fun computeInstalledStorageBytes(): Long = withContext(Dispatchers.IO) {
        if (!themesRootDir.exists()) return@withContext 0L
        themesRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
