package org.lamina.android.core.rootruntime

import kotlinx.serialization.json.Json
import org.lamina.android.core.model.SystemModificationPackageManifest
import org.lamina.android.core.runtime.PackageValidator
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed class RootPackageImportOutcome {
    data class ReadyForPlan(
        val manifest: SystemModificationPackageManifest,
        val assetsByPath: Map<String, ByteArray>,
    ) : RootPackageImportOutcome()

    data class Rejected(val errors: List<String>) : RootPackageImportOutcome()
}

/**
 * Safely parses a declarative root modification archive (.zip) without executing scripts,
 * enforcing path traversal protection, entry bounds, and size limits before passing the
 * manifest and payload bytes to [RootPackageVerifier].
 */
@Singleton
class RootModificationPackageImporter @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    fun parseDeclarativePackageZip(inputStream: InputStream): RootPackageImportOutcome {
        val entries = linkedMapOf<String, ByteArray>()
        val seenLower = hashSetOf<String>()
        var totalBytes = 0L
        var entryCount = 0

        val parseErr = runCatching {
            ZipInputStream(inputStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        if (++entryCount > MAX_ENTRIES) {
                            return RootPackageImportOutcome.Rejected(listOf("Root modification archive exceeds $MAX_ENTRIES entries."))
                        }
                        val normalized = PackageValidator.normalizeSafeArchivePath(entry.name)
                        if (normalized == null || normalized != entry.name) {
                            return RootPackageImportOutcome.Rejected(
                                listOf("Blocked unsafe, unnormalized, or executable archive entry: \"${entry.name}\"."),
                            )
                        }
                        if (!seenLower.add(normalized.lowercase())) {
                            return RootPackageImportOutcome.Rejected(
                                listOf("Duplicate archive entry path: \"${entry.name}\"."),
                            )
                        }
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val read = zis.read(buf)
                            if (read < 0) break
                            totalBytes += read
                            if (totalBytes > MAX_TOTAL_BYTES) {
                                return RootPackageImportOutcome.Rejected(
                                    listOf("Root modification archive exceeds ${MAX_TOTAL_BYTES / (1024 * 1024)} MiB expanded limit."),
                                )
                            }
                            out.write(buf, 0, read)
                        }
                        entries[normalized] = out.toByteArray()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            null
        }.exceptionOrNull()

        if (parseErr != null) {
            return RootPackageImportOutcome.Rejected(listOf("Malformed ZIP archive: ${parseErr.message}"))
        }

        val manifestBytes = entries["modification_manifest.json"] ?: entries["manifest.json"]
            ?: return RootPackageImportOutcome.Rejected(listOf("Missing modification_manifest.json at root of package."))

        val manifest = runCatching {
            json.decodeFromString(SystemModificationPackageManifest.serializer(), manifestBytes.toString(Charsets.UTF_8))
        }.getOrElse { ex ->
            return RootPackageImportOutcome.Rejected(listOf("Invalid modification manifest JSON: ${ex.message}"))
        }

        val assets = entries.filterKeys { it != "modification_manifest.json" && it != "manifest.json" }
        return RootPackageImportOutcome.ReadyForPlan(manifest = manifest, assetsByPath = assets)
    }

    companion object {
        private const val MAX_ENTRIES = 2048
        private const val MAX_TOTAL_BYTES = 128L * 1024L * 1024L
    }
}
