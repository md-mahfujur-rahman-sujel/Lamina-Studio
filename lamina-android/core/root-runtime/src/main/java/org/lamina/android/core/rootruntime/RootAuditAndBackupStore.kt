package org.lamina.android.core.rootruntime

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.InstalledSystemModificationRecord
import org.lamina.android.core.model.RootAuditLogEntry
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupManifestMetadata(
    val modificationId: String,
    val createdAtEpochMs: Long,
    val backedUpFiles: Map<String, String> = emptyMap(),
    val previousGlobalSettings: Map<String, String> = emptyMap(),
    val notes: String = "",
)

sealed class RootBackupCreateResult {
    data class Created(
        val backupDir: File,
        val manifestSha256: String,
        val metadata: BackupManifestMetadata,
    ) : RootBackupCreateResult()

    data class Failed(val reason: String) : RootBackupCreateResult()
}

@Singleton
class RootAuditAndBackupStore(
    private val rootRuntimeDir: File,
) : RootAuditAndBackupGateway {

    @Inject
    constructor(@ApplicationContext context: Context) : this(File(context.filesDir, "root_runtime"))

    init {
        rootRuntimeDir.mkdirs()
    }

    private val backupsRoot = File(rootRuntimeDir, "backups").apply { mkdirs() }
    private val stagingRoot = File(rootRuntimeDir, "staging").apply { mkdirs() }
    private val auditLogFile = File(rootRuntimeDir, "root_audit_log.json")
    private val installedModsFile = File(rootRuntimeDir, "installed_modifications.json")
    private val trustedPublishersFile = File(rootRuntimeDir, "trusted_publishers.json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _auditLogs = MutableStateFlow(loadAuditLogs())
    override val auditLogs: StateFlow<List<RootAuditLogEntry>> = _auditLogs.asStateFlow()

    private val _installedMods = MutableStateFlow(loadInstalledMods())
    override val installedMods: StateFlow<List<InstalledSystemModificationRecord>> = _installedMods.asStateFlow()

    override fun stagingDirFor(modificationId: String): File =
        File(stagingRoot, modificationId.replace(Regex("[^a-zA-Z0-9._-]"), "_")).apply { mkdirs() }

    override fun backupDirFor(modificationId: String): File =
        File(backupsRoot, modificationId.replace(Regex("[^a-zA-Z0-9._-]"), "_"))

    override fun createBackup(
        modificationId: String,
        filesToBackup: Map<String, ByteArray>,
        previousGlobalSettings: Map<String, String>,
        notes: String,
    ): RootBackupCreateResult {
        return runCatching {
            val dir = backupDirFor(modificationId)
            if (dir.exists()) dir.deleteRecursively()
            if (!dir.mkdirs()) {
                return RootBackupCreateResult.Failed("Unable to create backup directory ${dir.absolutePath}.")
            }

            val savedFileDigests = linkedMapOf<String, String>()
            for ((relativeName, bytes) in filesToBackup) {
                val safeName = relativeName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val targetFile = File(dir, safeName)
                targetFile.writeBytes(bytes)
                savedFileDigests[safeName] = Sha256IntegrityChecker.sha256Hex(bytes)
            }

            val metadata = BackupManifestMetadata(
                modificationId = modificationId,
                createdAtEpochMs = System.currentTimeMillis(),
                backedUpFiles = savedFileDigests,
                previousGlobalSettings = previousGlobalSettings,
                notes = notes,
            )
            val metaBytes = json.encodeToString(metadata).toByteArray(Charsets.UTF_8)
            val metaFile = File(dir, "backup_manifest.json")
            metaFile.writeBytes(metaBytes)
            val manifestSha = Sha256IntegrityChecker.sha256Hex(metaBytes)

            RootBackupCreateResult.Created(
                backupDir = dir,
                manifestSha256 = manifestSha,
                metadata = metadata,
            )
        }.getOrElse { ex ->
            RootBackupCreateResult.Failed("Backup creation failed: ${ex.message ?: "I/O error"}")
        }
    }

    override fun verifyAndReadBackup(
        modificationId: String,
        expectedManifestSha256: String,
    ): Result<BackupManifestMetadata> {
        val dir = backupDirFor(modificationId)
        val metaFile = File(dir, "backup_manifest.json")
        if (!metaFile.exists()) {
            return Result.failure(IllegalStateException("Backup manifest missing for $modificationId."))
        }
        val metaBytes = runCatching { metaFile.readBytes() }.getOrElse {
            return Result.failure(it)
        }
        val actualSha = Sha256IntegrityChecker.sha256Hex(metaBytes)
        if (!actualSha.equals(expectedManifestSha256, ignoreCase = true)) {
            return Result.failure(IllegalStateException("Backup manifest SHA-256 verification failed."))
        }
        val metadata = runCatching {
            json.decodeFromString<BackupManifestMetadata>(metaBytes.toString(Charsets.UTF_8))
        }.getOrElse { return Result.failure(it) }

        for ((fileName, expectedFileSha) in metadata.backedUpFiles) {
            val f = File(dir, fileName)
            if (!f.exists()) {
                return Result.failure(IllegalStateException("Backed-up file $fileName is missing."))
            }
            val actualFileSha = Sha256IntegrityChecker.sha256Hex(f.readBytes())
            if (!actualFileSha.equals(expectedFileSha, ignoreCase = true)) {
                return Result.failure(IllegalStateException("Backed-up file $fileName failed SHA-256 check."))
            }
        }
        return Result.success(metadata)
    }

    override fun recordInstalledModification(record: InstalledSystemModificationRecord) {
        val updated = (_installedMods.value.filterNot { it.modificationId == record.modificationId } + record)
            .sortedByDescending { it.installedAtEpochMs }
        _installedMods.value = updated
        persistInstalledMods(updated)
    }

    override fun updateModificationEnabled(modificationId: String, enabled: Boolean) {
        val updated = _installedMods.value.map {
            if (it.modificationId == modificationId) it.copy(enabled = enabled) else it
        }
        _installedMods.value = updated
        persistInstalledMods(updated)
    }

    override fun removeInstalledModification(modificationId: String) {
        val updated = _installedMods.value.filterNot { it.modificationId == modificationId }
        _installedMods.value = updated
        persistInstalledMods(updated)
    }

    override fun appendAuditLog(
        environment: RootEnvironmentType,
        action: String,
        targetId: String,
        dryRun: Boolean,
        authorizedByUser: Boolean,
        exitCode: Int?,
        outcome: String,
        detail: String,
    ) {
        val entry = RootAuditLogEntry(
            id = "raudit-${UUID.randomUUID().toString().take(8)}",
            timestampEpochMs = System.currentTimeMillis(),
            environment = environment,
            action = action,
            targetId = targetId,
            dryRun = dryRun,
            authorizedByUser = authorizedByUser,
            exitCode = exitCode,
            outcome = outcome,
            detail = detail,
        )
        val updated = (listOf(entry) + _auditLogs.value).take(250)
        _auditLogs.value = updated
        runCatching {
            auditLogFile.writeText(json.encodeToString(updated))
        }
    }

    override fun clearAuditLogs() {
        _auditLogs.value = emptyList()
        runCatching { auditLogFile.delete() }
    }

    private fun loadAuditLogs(): List<RootAuditLogEntry> {
        if (!auditLogFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<RootAuditLogEntry>>(auditLogFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun loadInstalledMods(): List<InstalledSystemModificationRecord> {
        if (!installedModsFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<InstalledSystemModificationRecord>>(installedModsFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun persistInstalledMods(records: List<InstalledSystemModificationRecord>) {
        runCatching {
            installedModsFile.writeText(json.encodeToString(records))
        }
    }

    companion object {
        fun createForTesting(baseDir: File): RootAuditAndBackupStore = RootAuditAndBackupStore(baseDir)
    }
}

interface RootAuditAndBackupGateway {
    val auditLogs: StateFlow<List<RootAuditLogEntry>>
    val installedMods: StateFlow<List<InstalledSystemModificationRecord>>
    fun stagingDirFor(modificationId: String): File
    fun backupDirFor(modificationId: String): File
    fun createBackup(
        modificationId: String,
        filesToBackup: Map<String, ByteArray>,
        previousGlobalSettings: Map<String, String> = emptyMap(),
        notes: String = "",
    ): RootBackupCreateResult
    fun verifyAndReadBackup(
        modificationId: String,
        expectedManifestSha256: String,
    ): Result<BackupManifestMetadata>
    fun recordInstalledModification(record: InstalledSystemModificationRecord)
    fun updateModificationEnabled(modificationId: String, enabled: Boolean)
    fun removeInstalledModification(modificationId: String)
    fun appendAuditLog(
        environment: RootEnvironmentType,
        action: String,
        targetId: String,
        dryRun: Boolean,
        authorizedByUser: Boolean,
        exitCode: Int? = null,
        outcome: String,
        detail: String,
    )
    fun clearAuditLogs()
}
