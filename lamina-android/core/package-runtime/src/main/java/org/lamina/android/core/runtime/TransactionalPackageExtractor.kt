package org.lamina.android.core.runtime

import kotlinx.serialization.json.Json
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.CompatibilityConfig
import org.lamina.android.core.model.FontDescriptor
import org.lamina.android.core.model.IconPackConfig
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherConfig
import org.lamina.android.core.model.SurfaceConfig
import org.lamina.android.core.model.SystemSpecConfig
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.model.TypographyConfig
import org.lamina.android.core.model.VerificationTier
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * Transactional Standard Theme Package v2 extractor:
 * 1. Spools incoming stream into a bounded temporary archive enforcing [PackageArchiveLimits.maxCompressedArchiveBytes].
 * 2. Inspects central-directory metadata for Unix symlinks and compressed sizes, then extracts into
 *    an isolated staging directory enforcing entry count, Zip Slip path confinement, normalized duplicate
 *    rejection, compression-ratio (ZIP bomb) protection, and executable extension bans.
 * 3. Validates manifest.json (schemaVersion 2), referenced assets, SHA-256 digests, SVG sanitization,
 *    icon assets, wallpaper headers, and font headers (distinguishing TTF/OTF vs WOFF2).
 * 4. Atomically commits the validated directory into [installedThemesDir] and writes [.lamina_committed]
 *    only as the final commit marker so crashes during copy/commit are cleanly recovered on startup.
 */
class TransactionalPackageExtractor(
    private val installedThemesDir: File,
    private val stagingRootDir: File,
    private val limits: PackageArchiveLimits = PackageArchiveLimits(),
) {
    companion object {
        const val COMMIT_MARKER_FILE = ".lamina_committed"
        private const val TEMP_ARCHIVE_NAME = ".incoming-archive.tmp.zip"
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun importFromStream(
        zipInputStream: InputStream,
        existingPackageIds: Set<String> = emptySet(),
        nowEpochMs: Long = System.currentTimeMillis(),
        allowReplaceExisting: Boolean = false,
    ): PackageImportResult {
        val txDir = File(stagingRootDir, "tx-${UUID.randomUUID()}")
        val extractDir = File(txDir, "payload")
        if (!extractDir.mkdirs()) {
            return PackageImportResult.Failure("staging", listOf("Unable to create staging directory."))
        }

        val tempZip = File(txDir, TEMP_ARCHIVE_NAME)

        try {
            // 1. Spool incoming compressed stream with strict compressed-byte limit.
            var totalCompressedBytes = 0L
            val copyBuffer = ByteArray(DEFAULT_BUFFER_SIZE)
            FileOutputStream(tempZip).use { out ->
                var read = zipInputStream.read(copyBuffer)
                while (read != -1) {
                    totalCompressedBytes += read
                    if (totalCompressedBytes > limits.maxCompressedArchiveBytes) {
                        return PackageImportResult.Failure(
                            "archive-limits",
                            listOf("Compressed archive exceeds ${limits.maxCompressedArchiveBytes} byte limit."),
                        )
                    }
                    out.write(copyBuffer, 0, read)
                    read = zipInputStream.read(copyBuffer)
                }
            }

            if (tempZip.length() == 0L) {
                return PackageImportResult.Failure("archive-read", listOf("Selected ZIP archive is empty (0 bytes)."))
            }

            // 2. Fail-closed Central Directory inspection for symlinks, bounds, ZIP64, and compressed sizes.
            val centralMeta = when (val cdResult = inspectCentralDirectory(tempZip)) {
                is CentralDirectoryResult.Invalid -> {
                    return PackageImportResult.Failure(
                        cdResult.stage,
                        listOf(cdResult.reason),
                    )
                }
                is CentralDirectoryResult.Valid -> cdResult
            }
            if (centralMeta.symlinkEntries.isNotEmpty()) {
                return PackageImportResult.Failure(
                    "archive-symlink",
                    listOf("Blocked symlink entry inside ZIP archive: \"${centralMeta.symlinkEntries.first()}\"."),
                )
            }

            val zipCompressedSizes = linkedMapOf<String, Long>()
            try {
                ZipFile(tempZip).use { zf ->
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val ze = entries.nextElement()
                        if (!ze.isDirectory && ze.compressedSize >= 0L) {
                            zipCompressedSizes[ze.name] = ze.compressedSize
                        }
                    }
                }
            } catch (ex: Exception) {
                return PackageImportResult.Failure(
                    "archive-central-directory",
                    listOf("Unable to open ZIP archive structure: ${ex.message ?: "Invalid ZIP container"}"),
                )
            }

            // 3. Stream-extract into isolated payload staging directory.
            val stagingCanonical = extractDir.canonicalFile
            val extractedFiles = linkedMapOf<String, File>()
            val seenLowerPaths = hashSetOf<String>()
            var totalExtractedBytes = 0L
            var entryCount = 0

            ZipInputStream(BufferedInputStream(FileInputStream(tempZip))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val rawEntryName = entry.name
                    if (!entry.isDirectory) {
                        entryCount++
                        if (entryCount > limits.maxEntries) {
                            return PackageImportResult.Failure(
                                "archive-limits",
                                listOf("Archive exceeds maximum entry limit (${limits.maxEntries})."),
                            )
                        }
                        val normalized = PackageValidator.normalizeSafeArchivePath(rawEntryName)
                        if (normalized == null || normalized != rawEntryName) {
                            return PackageImportResult.Failure(
                                "archive-path-safety",
                                listOf("Blocked unsafe, unnormalized, or executable archive entry: \"$rawEntryName\"."),
                            )
                        }
                        if (!seenLowerPaths.add(normalized.lowercase())) {
                            return PackageImportResult.Failure(
                                "archive-duplicate",
                                listOf("Duplicate or case-colliding entry path inside archive: \"$rawEntryName\"."),
                            )
                        }

                        val destFile = File(stagingCanonical, normalized)
                        val destCanonical = destFile.canonicalFile
                        if (!destCanonical.path.startsWith(stagingCanonical.path + File.separator)) {
                            return PackageImportResult.Failure(
                                "archive-path-safety",
                                listOf("Blocked Zip Slip path escape for \"$rawEntryName\"."),
                            )
                        }
                        if (Files.isSymbolicLink(destFile.toPath()) || Files.isSymbolicLink(destCanonical.toPath())) {
                            return PackageImportResult.Failure(
                                "archive-symlink",
                                listOf("Blocked symbolic link target for \"$rawEntryName\"."),
                            )
                        }

                        destCanonical.parentFile?.mkdirs()
                        val reportedCompressed = zipCompressedSizes[rawEntryName]
                            ?: centralMeta.compressedSizes[rawEntryName]
                            ?: entry.compressedSize

                        var entryBytesWritten = 0L
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        FileOutputStream(destCanonical).use { fos ->
                            var read = zis.read(buffer)
                            while (read != -1) {
                                entryBytesWritten += read
                                totalExtractedBytes += read
                                if (entryBytesWritten > limits.maxSingleEntryBytes) {
                                    return PackageImportResult.Failure(
                                        "archive-limits",
                                        listOf("Entry \"$rawEntryName\" exceeds ${limits.maxSingleEntryBytes} byte limit."),
                                    )
                                }
                                if (totalExtractedBytes > limits.maxTotalExtractedBytes) {
                                    return PackageImportResult.Failure(
                                        "archive-limits",
                                        listOf("Total extracted package exceeds ${limits.maxTotalExtractedBytes} byte limit."),
                                    )
                                }
                                // Defend against ZIP bombs by enforcing decompression ratio limit.
                                if (entryBytesWritten >= limits.ratioCheckMinUncompressedBytes) {
                                    val divisor = when {
                                        reportedCompressed > 0L -> reportedCompressed
                                        totalCompressedBytes > 0L -> totalCompressedBytes
                                        else -> 1L
                                    }
                                    val ratio = entryBytesWritten.toDouble() / divisor.toDouble()
                                    if (ratio > limits.maxCompressionRatio) {
                                        return PackageImportResult.Failure(
                                            "archive-zip-bomb",
                                            listOf(
                                                "Blocked potential ZIP bomb on \"$rawEntryName\" (compression ratio ${"%.1f".format(ratio)}:1 exceeds ${limits.maxCompressionRatio}:1 limit).",
                                            ),
                                        )
                                    }
                                }
                                fos.write(buffer, 0, read)
                                read = zis.read(buffer)
                            }
                        }
                        extractedFiles[normalized] = destCanonical
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (extractedFiles.isEmpty()) {
                return PackageImportResult.Failure("archive-read", listOf("ZIP archive contains no readable files."))
            }

            // 4. Parse & validate manifest.json.
            val manifestFile = extractedFiles["manifest.json"]
                ?: return PackageImportResult.Failure(
                    "manifest",
                    listOf("Missing required manifest.json at archive root."),
                )

            val manifestText = manifestFile.readText(Charsets.UTF_8)
            val manifestCheck = PackageValidator.validateManifestJson(
                rawJson = manifestText,
                existingPackageIds = if (allowReplaceExisting) emptySet() else existingPackageIds,
                limits = limits,
            )
            if (!manifestCheck.valid || manifestCheck.manifest == null) {
                return PackageImportResult.Failure("manifest", manifestCheck.errors, manifestCheck.warnings)
            }

            val manifest = manifestCheck.manifest
            val validationErrors = mutableListOf<String>()
            val warnings = manifestCheck.warnings.toMutableList()

            // Verify every manifest-referenced asset exists in staging and is non-empty.
            for (refPath in manifestCheck.referencedPaths) {
                val assetFile = extractedFiles[refPath]
                if (assetFile == null || !assetFile.exists()) {
                    validationErrors.add("Missing referenced asset in package: \"$refPath\".")
                } else if (assetFile.length() == 0L) {
                    validationErrors.add("Referenced asset is empty (0 bytes): \"$refPath\".")
                }
            }

            // Verify SHA-256 digests under manifest.integrity.assets.
            var verifiedSha256Count = 0
            val integrityAssets = manifest.integrity?.assets.orEmpty()
            val seenIntegrityLower = hashSetOf<String>()
            for ((assetPath, expectedHex) in integrityAssets) {
                val normalizedAsset = PackageValidator.normalizeSafeArchivePath(assetPath)
                if (normalizedAsset == null || normalizedAsset != assetPath) {
                    validationErrors.add("Integrity map contains unsafe or unnormalized asset path: \"$assetPath\".")
                    continue
                }
                if (!seenIntegrityLower.add(normalizedAsset.lowercase())) {
                    validationErrors.add("Integrity map contains duplicate asset path: \"$assetPath\".")
                    continue
                }
                if (!Sha256IntegrityChecker.isValidSha256Hex(expectedHex)) {
                    validationErrors.add("Invalid SHA-256 hex digest format for \"$assetPath\".")
                    continue
                }
                val assetFile = extractedFiles[normalizedAsset]
                if (assetFile == null) {
                    validationErrors.add("Integrity map references missing file \"$assetPath\".")
                    continue
                }
                val actualHex = Sha256IntegrityChecker.sha256Hex(assetFile)
                if (!actualHex.equals(expectedHex, ignoreCase = true)) {
                    validationErrors.add("SHA-256 mismatch for \"$assetPath\" (package corrupted or modified).")
                } else {
                    verifiedSha256Count++
                }
            }

            // Parse component JSON configs strictly; malformed referenced JSON fails validation.
            val launcherConfig = readJsonConfigStrict(extractedFiles[manifest.components.launcher], manifest.components.launcher, LauncherConfig(), validationErrors)
            val surfaceConfig = readJsonConfigStrict(extractedFiles[manifest.components.surface], manifest.components.surface, SurfaceConfig(), validationErrors)
            val typographyConfig = readJsonConfigStrict(extractedFiles[manifest.components.typography], manifest.components.typography, TypographyConfig(), validationErrors)
            val animationConfig = readJsonConfigStrict(extractedFiles[manifest.components.animations], manifest.components.animations, AnimationConfig(), validationErrors)
            val iconPackConfig = readJsonConfigStrict(extractedFiles[manifest.components.iconPackConfig], manifest.components.iconPackConfig, IconPackConfig(), validationErrors)
            val fontDescriptor = readJsonConfigStrict(extractedFiles[manifest.components.fontDescriptor], manifest.components.fontDescriptor, FontDescriptor(), validationErrors)
            val compatibilityConfig = readJsonConfigStrict(extractedFiles[manifest.components.compatibility], manifest.components.compatibility, CompatibilityConfig(), validationErrors)
            val systemSpecConfig = readJsonConfigStrict(extractedFiles[manifest.components.systemSpec], manifest.components.systemSpec, SystemSpecConfig(), validationErrors)

            if (systemSpecConfig.requiresRoot) {
                validationErrors.add("config/system_spec.json declares requiresRoot: true, which is disallowed in Standard Theme Packages.")
            }
            if (systemSpecConfig.modifiesSystemPartition) {
                validationErrors.add("config/system_spec.json declares modifiesSystemPartition: true, which is disallowed in Standard Theme Packages.")
            }
            if (systemSpecConfig.modifiesLockScreenSecurity) {
                validationErrors.add("config/system_spec.json declares modifiesLockScreenSecurity: true, which is disallowed in Standard Theme Packages.")
            }
            if (systemSpecConfig.operatingMode.isNotBlank() && !systemSpecConfig.operatingMode.equals("standard", ignoreCase = true)) {
                validationErrors.add("config/system_spec.json operatingMode (\"${systemSpecConfig.operatingMode}\") must be \"standard\".")
            }

            // Validate wallpapers (raster headers + strict SVG sanitization).
            for (wallPath in manifest.components.wallpapers) {
                val wallFile = extractedFiles[wallPath] ?: continue
                val (ok, err) = PackageValidator.validateWallpaperAsset(wallPath, wallFile.readBytes())
                if (!ok && err != null) validationErrors.add(err)
            }

            // Validate icon assets referenced by manifest.components.icons and pack.json.
            val allIconPaths = linkedSetOf<String>().apply {
                addAll(manifest.components.icons)
                iconPackConfig.icons.map { it.asset }.filter { it.isNotBlank() }.forEach { rawIconPath ->
                    val norm = PackageValidator.normalizeSafeArchivePath(rawIconPath)
                    if (norm == null || norm != rawIconPath) {
                        validationErrors.add("Icon pack references unsafe icon path: \"$rawIconPath\".")
                    } else {
                        add(norm)
                    }
                }
            }
            for (iconPath in allIconPaths) {
                val iconFile = extractedFiles[iconPath]
                if (iconFile == null || !iconFile.exists()) {
                    validationErrors.add("Missing referenced icon asset in package: \"$iconPath\".")
                } else {
                    val (ok, err) = PackageValidator.validateIconAsset(iconPath, iconFile.readBytes())
                    if (!ok && err != null) validationErrors.add(err)
                }
            }

            // Validate fonts and distinguish TTF/OTF (Android Typeface compatible) vs WOFF2 (container-only).
            var fontRenderableOnAndroid = false
            var fontCompatibilityNote = if (manifest.components.fonts.isEmpty()) {
                "No bundled font binary; in-app preview uses Android system family (${fontDescriptor.androidFallbackFamily})."
            } else {
                ""
            }
            for (fontPath in manifest.components.fonts) {
                val fontFile = extractedFiles[fontPath] ?: continue
                val fontCheck = PackageValidator.validateFontAsset(fontPath, fontFile.readBytes())
                if (!fontCheck.valid) {
                    fontCheck.error?.let(validationErrors::add)
                } else {
                    if (fontCheck.renderableOnAndroidTypeface) {
                        fontRenderableOnAndroid = true
                        fontCompatibilityNote = "Validated ${fontCheck.format.uppercase()} font supported by Android Typeface (in-app preview only)."
                    } else {
                        fontCheck.warning?.let { warn ->
                            warnings.add(warn)
                            if (fontCompatibilityNote.isBlank()) fontCompatibilityNote = warn
                        }
                    }
                }
            }

            val firstWallpaper = manifest.components.wallpapers.firstOrNull()
            val wallpaperRasterCompatible = firstWallpaper != null &&
                firstWallpaper.lowercase().let {
                    it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") || it.endsWith(".webp")
                }
            if (firstWallpaper != null && !wallpaperRasterCompatible) {
                warnings.add("Home wallpaper \"$firstWallpaper\" is SVG; Coil renders vector previews in-app, while Android WallpaperManager requires raster .jpg/.png/.webp.")
            }

            if (validationErrors.isNotEmpty()) {
                return PackageImportResult.Failure("asset-integrity", validationErrors, warnings)
            }

            // 5. Commit verified payload directory into installedThemesDir and write final commit marker.
            if (!installedThemesDir.exists() && !installedThemesDir.mkdirs()) {
                return PackageImportResult.Failure("commit", listOf("Unable to initialize private themes directory."))
            }
            val safeFolderName = manifest.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetDir = File(installedThemesDir, safeFolderName)
            val previousBackupDir = File(txDir, "previous-backup")
            var backedUpExisting = false
            if (targetDir.exists()) {
                if (!allowReplaceExisting) {
                    return PackageImportResult.Failure(
                        "commit",
                        listOf("Target directory for package \"${manifest.id}\" already exists."),
                    )
                }
                val movedOld = targetDir.renameTo(previousBackupDir) ||
                    (copyRecursively(targetDir, previousBackupDir) && targetDir.deleteRecursively())
                if (!movedOld || targetDir.exists()) {
                    return PackageImportResult.Failure(
                        "commit",
                        listOf("Unable to stage existing package directory for safe replacement."),
                    )
                }
                backedUpExisting = true
            }

            val movedOrCopied = extractDir.renameTo(targetDir) || copyRecursively(extractDir, targetDir)
            if (!movedOrCopied) {
                targetDir.deleteRecursively()
                if (backedUpExisting) {
                    previousBackupDir.renameTo(targetDir) || copyRecursively(previousBackupDir, targetDir)
                }
                return PackageImportResult.Failure("commit", listOf("Failed to commit validated package into storage."))
            }

            val markerOk = runCatching {
                File(targetDir, COMMIT_MARKER_FILE).writeText(
                    "packageId=${manifest.id}\ncommittedAtEpochMs=$nowEpochMs\nverifiedAssets=$verifiedSha256Count\n",
                    Charsets.UTF_8,
                )
                true
            }.getOrDefault(false)
            if (!markerOk) {
                targetDir.deleteRecursively()
                if (backedUpExisting) {
                    previousBackupDir.renameTo(targetDir) || copyRecursively(previousBackupDir, targetDir)
                }
                return PackageImportResult.Failure("commit", listOf("Failed to write commit completion marker."))
            }

            val homeWallPath = manifest.components.wallpapers.getOrNull(0)?.let { File(targetDir, it).absolutePath }
            val lockWallPath = manifest.components.wallpapers.getOrNull(1)?.let { File(targetDir, it).absolutePath }
            val bundledFont = manifest.components.fonts.firstOrNull()?.let { File(targetDir, it).absolutePath }

            val verificationTier = when (manifest.compatibility?.verificationTier?.lowercase()) {
                "device-tested" -> VerificationTier.DEVICE_TESTED
                "validated" -> VerificationTier.VALIDATED
                "simulated" -> VerificationTier.SIMULATED
                "unverified" -> VerificationTier.UNVERIFIED
                else -> VerificationTier.DECLARED
            }

            val installedTheme = InstalledTheme(
                packageId = manifest.id,
                name = manifest.name.trim(),
                version = manifest.version,
                category = manifest.category,
                author = manifest.author,
                description = manifest.description,
                appearance = manifest.appearance,
                minimumAndroidApi = manifest.requirements?.minimumAndroidApi ?: 26,
                verificationTier = verificationTier,
                compatibilityLabel = "${verificationTier.label} · API ${manifest.requirements?.minimumAndroidApi ?: 26}+",
                installRootPath = targetDir.absolutePath,
                homeWallpaperPath = homeWallPath,
                lockWallpaperPath = lockWallPath,
                bundledFontPath = bundledFont,
                verifiedAssetCount = verifiedSha256Count,
                unsignedIntegrityNote = manifest.integrity?.note?.ifBlank {
                    "Unsigned SHA-256 content hashes verify payload integrity only."
                } ?: "Unsigned SHA-256 content hashes verify payload integrity only.",
                isFavorite = false,
                isActive = false,
                isSamplePreset = false,
                installedAtEpochMs = nowEpochMs,
                launcherConfig = launcherConfig,
                surfaceConfig = surfaceConfig,
                typographyConfig = typographyConfig,
                animationConfig = animationConfig,
                iconPackConfig = iconPackConfig,
                fontDescriptor = fontDescriptor,
                compatibilityConfig = compatibilityConfig,
                lifecycleState = ThemeLifecycleState.IMPORTED,
                androidAppliedResources = emptyList(),
                fontRenderableOnAndroid = fontRenderableOnAndroid,
                fontCompatibilityNote = fontCompatibilityNote,
                wallpaperRasterCompatible = wallpaperRasterCompatible,
            )

            return PackageImportResult.Success(
                installedTheme = installedTheme,
                verifiedAssetCount = verifiedSha256Count,
                warnings = warnings,
            )
        } catch (ex: Exception) {
            return PackageImportResult.Failure(
                "unexpected",
                listOf("Import aborted cleanly: ${ex.message ?: "Unknown ZIP stream error"}"),
            )
        } finally {
            if (tempZip.exists()) {
                tempZip.delete()
            }
            if (txDir.exists()) {
                txDir.deleteRecursively()
            }
        }
    }

    private sealed class CentralDirectoryResult {
        data class Valid(
            val symlinkEntries: Set<String>,
            val compressedSizes: Map<String, Long>,
        ) : CentralDirectoryResult()

        data class Invalid(
            val stage: String,
            val reason: String,
        ) : CentralDirectoryResult()
    }

    private fun inspectCentralDirectory(zipFile: File): CentralDirectoryResult {
        return try {
            RandomAccessFile(zipFile, "r").use { raf ->
                val fileLen = raf.length()
                if (fileLen < 22L) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Malformed ZIP archive: smaller than minimum 22-byte EOCD header.",
                    )
                }

                val searchWindow = minOf(fileLen, 65_557L).toInt()
                val tail = ByteArray(searchWindow)
                raf.seek(fileLen - searchWindow)
                raf.readFully(tail)

                var eocdIndex = -1
                for (i in searchWindow - 22 downTo 0) {
                    if (tail[i] == 0x50.toByte() &&
                        tail[i + 1] == 0x4B.toByte() &&
                        tail[i + 2] == 0x05.toByte() &&
                        tail[i + 3] == 0x06.toByte()
                    ) {
                        val candidateBuf = ByteBuffer.wrap(tail, i, searchWindow - i)
                            .slice()
                            .order(ByteOrder.LITTLE_ENDIAN)
                        val commentLen = candidateBuf.getShort(20).toInt() and 0xFFFF
                        if (i + 22 + commentLen == searchWindow) {
                            eocdIndex = i
                            break
                        }
                    }
                }
                if (eocdIndex < 0) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Malformed ZIP archive: End of Central Directory (EOCD) record not found or comment bounds invalid.",
                    )
                }

                val eocdAbsOffset = fileLen - (searchWindow - eocdIndex)
                if (eocdAbsOffset >= 20L) {
                    val locatorBytes = ByteArray(4)
                    raf.seek(eocdAbsOffset - 20L)
                    raf.readFully(locatorBytes)
                    val locatorSig = ByteBuffer.wrap(locatorBytes).order(ByteOrder.LITTLE_ENDIAN).getInt(0)
                    if (locatorSig == 0x07064B50) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Unsupported ZIP64 archive format (ZIP64 EOCD locator present).",
                        )
                    }
                }

                val eocdBuf = ByteBuffer.wrap(tail, eocdIndex, searchWindow - eocdIndex)
                    .slice()
                    .order(ByteOrder.LITTLE_ENDIAN)

                val diskNumber = eocdBuf.getShort(4).toInt() and 0xFFFF
                val cdStartDisk = eocdBuf.getShort(6).toInt() and 0xFFFF
                val entriesOnDisk = eocdBuf.getShort(8).toInt() and 0xFFFF
                val totalEntries = eocdBuf.getShort(10).toInt() and 0xFFFF
                val cdSize = eocdBuf.getInt(12).toLong() and 0xFFFF_FFFFL
                val cdOffset = eocdBuf.getInt(16).toLong() and 0xFFFF_FFFFL

                if (diskNumber == 0xFFFF ||
                    cdStartDisk == 0xFFFF ||
                    entriesOnDisk == 0xFFFF ||
                    totalEntries == 0xFFFF ||
                    cdSize == 0xFFFF_FFFFL ||
                    cdOffset == 0xFFFF_FFFFL
                ) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Unsupported ZIP64 archive markers in EOCD record.",
                    )
                }

                if (diskNumber != 0 || cdStartDisk != 0 || entriesOnDisk != totalEntries) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Unsupported multi-disk ZIP archive (disk=$diskNumber, cdDisk=$cdStartDisk).",
                    )
                }

                if (cdSize == 0L || totalEntries == 0) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Malformed ZIP archive: central directory contains zero entries.",
                    )
                }

                if (cdOffset + cdSize > eocdAbsOffset) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Invalid ZIP central directory bounds: offset ($cdOffset) + size ($cdSize) exceeds EOCD position ($eocdAbsOffset).",
                    )
                }

                val maxCentralDirectoryBytes = 16L * 1024L * 1024L
                if (cdSize > maxCentralDirectoryBytes) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "ZIP central directory size ($cdSize bytes) exceeds $maxCentralDirectoryBytes byte limit.",
                    )
                }

                val cdBytes = ByteArray(cdSize.toInt())
                raf.seek(cdOffset)
                raf.readFully(cdBytes)

                val symlinks = linkedSetOf<String>()
                val compSizes = linkedMapOf<String, Long>()
                val buf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
                var pos = 0
                var parsedEntries = 0

                while (pos < cdBytes.size) {
                    if (pos + 46 > cdBytes.size) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Truncated ZIP central directory entry header at byte offset $pos.",
                        )
                    }
                    if (buf.getInt(pos) != 0x02014B50) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Invalid ZIP central directory entry signature at byte offset $pos.",
                        )
                    }

                    val versionMadeBy = buf.getShort(pos + 4).toInt() and 0xFFFF
                    val hostOs = (versionMadeBy ushr 8) and 0xFF
                    val compSize = buf.getInt(pos + 20).toLong() and 0xFFFF_FFFFL
                    val uncompSize = buf.getInt(pos + 24).toLong() and 0xFFFF_FFFFL
                    val fnLen = buf.getShort(pos + 28).toInt() and 0xFFFF
                    val exLen = buf.getShort(pos + 30).toInt() and 0xFFFF
                    val cmLen = buf.getShort(pos + 32).toInt() and 0xFFFF
                    val diskStart = buf.getShort(pos + 34).toInt() and 0xFFFF
                    val extAttr = buf.getInt(pos + 38).toLong() and 0xFFFF_FFFFL
                    val localHeaderOffset = buf.getInt(pos + 42).toLong() and 0xFFFF_FFFFL

                    val recordEnd = pos.toLong() + 46L + fnLen.toLong() + exLen.toLong() + cmLen.toLong()
                    if (recordEnd > cdBytes.size.toLong()) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Truncated ZIP central directory entry fields at byte offset $pos.",
                        )
                    }
                    if (diskStart != 0) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Unsupported multi-disk ZIP entry (diskStart=$diskStart).",
                        )
                    }
                    if (compSize == 0xFFFF_FFFFL ||
                        uncompSize == 0xFFFF_FFFFL ||
                        localHeaderOffset == 0xFFFF_FFFFL ||
                        hasZip64ExtraField(cdBytes, pos + 46 + fnLen, exLen)
                    ) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Unsupported ZIP64 entry metadata detected in central directory.",
                        )
                    }
                    if (localHeaderOffset >= cdOffset) {
                        return CentralDirectoryResult.Invalid(
                            "archive-central-directory",
                            "Invalid local header offset ($localHeaderOffset >= $cdOffset) in central directory.",
                        )
                    }

                    val name = String(cdBytes, pos + 46, fnLen, Charsets.UTF_8)
                    compSizes[name] = compSize

                    val unixFileType = (extAttr ushr 16) and 0xF000L
                    if ((hostOs == 3 || hostOs == 19) && unixFileType == 0xA000L) {
                        symlinks.add(name)
                    }

                    pos = recordEnd.toInt()
                    parsedEntries++
                }

                if (pos != cdBytes.size) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Central directory length mismatch (parsed $pos of ${cdBytes.size} bytes).",
                    )
                }
                if (parsedEntries != totalEntries) {
                    return CentralDirectoryResult.Invalid(
                        "archive-central-directory",
                        "Central directory entry count mismatch (EOCD=$totalEntries, parsed=$parsedEntries).",
                    )
                }

                CentralDirectoryResult.Valid(symlinks, compSizes)
            }
        } catch (ex: Exception) {
            CentralDirectoryResult.Invalid(
                "archive-central-directory",
                "Failed to parse ZIP central directory: ${ex.message ?: "Corrupted ZIP structure"}",
            )
        }
    }

    private fun hasZip64ExtraField(cdBytes: ByteArray, extraStart: Int, exLen: Int): Boolean {
        val extraEnd = extraStart + exLen
        if (exLen <= 0 || extraEnd > cdBytes.size) return false
        val buf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
        var cursor = extraStart
        while (cursor + 4 <= extraEnd) {
            val headerId = buf.getShort(cursor).toInt() and 0xFFFF
            val dataSize = buf.getShort(cursor + 2).toInt() and 0xFFFF
            if (headerId == 0x0001) return true
            if (cursor + 4 + dataSize > extraEnd) break
            cursor += 4 + dataSize
        }
        return false
    }

    private inline fun <reified T> readJsonConfigStrict(
        file: File?,
        logicalPath: String?,
        fallback: T,
        errors: MutableList<String>,
    ): T {
        if (file == null || !file.exists()) return fallback
        return try {
            json.decodeFromString<T>(file.readText(Charsets.UTF_8))
        } catch (ex: Exception) {
            errors.add("Malformed JSON in referenced config \"${logicalPath ?: file.name}\": ${ex.message ?: "parse error"}")
            fallback
        }
    }

    private fun copyRecursively(src: File, dst: File): Boolean = try {
        src.copyRecursively(dst, overwrite = false)
    } catch (_: Exception) {
        false
    }
}
