package org.lamina.android.core.runtime

interface PackageStorageGateway {
    suspend fun importFromUriString(
        uriString: String,
        existingPackageIds: Set<String>,
        allowReplaceExisting: Boolean = false,
    ): PackageImportResult

    suspend fun deleteThemeFiles(installRootPath: String): Boolean

    suspend fun rollbackCommittedPackage(installRootPath: String): Boolean

    suspend fun isPackageCommittedOnDisk(installRootPath: String): Boolean

    suspend fun reconcileDiskPackages(validInstallPaths: Set<String>): StorageReconciliationReport

    suspend fun computeInstalledStorageBytes(): Long
}
