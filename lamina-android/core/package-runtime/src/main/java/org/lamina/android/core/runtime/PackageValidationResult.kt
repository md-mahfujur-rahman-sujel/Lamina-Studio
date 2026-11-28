package org.lamina.android.core.runtime

import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.ThemeManifestV2

data class ManifestValidationResult(
    val valid: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val referencedPaths: List<String>,
    val manifest: ThemeManifestV2?,
)

data class FontValidationResult(
    val valid: Boolean,
    val renderableOnAndroidTypeface: Boolean,
    val format: String,
    val error: String? = null,
    val warning: String? = null,
)

data class StorageReconciliationReport(
    val stagingDirsCleaned: Int = 0,
    val uncommittedDirsCleaned: Int = 0,
    val orphanedDirsCleaned: Int = 0,
    val staleDbRecordsRemoved: Int = 0,
    val errors: List<String> = emptyList(),
) {
    val totalCleanedCount: Int
        get() = stagingDirsCleaned + uncommittedDirsCleaned + orphanedDirsCleaned + staleDbRecordsRemoved
}

sealed class PackageImportResult {
    data class Success(
        val installedTheme: InstalledTheme,
        val verifiedAssetCount: Int,
        val warnings: List<String>,
    ) : PackageImportResult()

    data class Failure(
        val stage: String,
        val errors: List<String>,
        val warnings: List<String> = emptyList(),
    ) : PackageImportResult()
}

data class PackageArchiveLimits(
    val maxEntries: Int = 256,
    val maxSingleEntryBytes: Long = 10L * 1024L * 1024L,
    val maxTotalExtractedBytes: Long = 40L * 1024L * 1024L,
    val maxCompressedArchiveBytes: Long = 25L * 1024L * 1024L,
    val maxCompressionRatio: Double = 100.0,
    val ratioCheckMinUncompressedBytes: Long = 64L * 1024L,
    val maxManifestBytes: Int = 262_144,
)
