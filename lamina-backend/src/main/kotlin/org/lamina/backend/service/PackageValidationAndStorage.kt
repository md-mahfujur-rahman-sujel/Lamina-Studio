package org.lamina.backend.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.springframework.beans.factory.annotation.Value
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.Path
import java.nio.file.Paths
import java.net.InetSocketAddress
import java.net.Socket
import java.io.DataOutputStream
import io.minio.BucketExistsArgs
import io.minio.GetObjectArgs
import io.minio.MakeBucketArgs
import io.minio.MinioClient
import io.minio.PutObjectArgs
import io.minio.RemoveObjectArgs
import io.minio.errors.ErrorResponseException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class PackageScanResult(
    val valid: Boolean,
    val packageId: String? = null,
    val name: String? = null,
    val version: String? = null,
    val schemaVersion: Int = 2,
    val requiresRoot: Boolean = false,
    val packageSha256Hex: String = "",
    val declaredCompatibilityJson: String = "{}",
    val packageFormat: String = "",
    val packageType: String = "",
    val errors: List<String> = emptyList(),
)

interface ObjectStorageService {
    fun putPackageBytes(objectKey: String, bytes: ByteArray): String
    fun getPackageBytes(objectKey: String): ByteArray?
    fun deletePackageBytes(objectKey: String): Boolean
}

enum class MalwareScanStatus { CLEAN, INFECTED, UNAVAILABLE, UNSCANNED }
data class MalwareScanResult(val status: MalwareScanStatus, val summary: String)

interface PackageMalwareScanner {
    fun scan(archiveBytes: ByteArray): MalwareScanResult
}

@Service
class PackageMalwareScanService(private val scanners: ObjectProvider<PackageMalwareScanner>) {
    fun scan(archiveBytes: ByteArray): MalwareScanResult = scanners.ifAvailable?.let { scanner ->
        runCatching { scanner.scan(archiveBytes) }
            .getOrElse { MalwareScanResult(MalwareScanStatus.UNAVAILABLE, "Malware scanning service failed.") }
    } ?: MalwareScanResult(MalwareScanStatus.UNAVAILABLE, "No malware scanner is configured; package publication is blocked.")
}

@Service
@ConditionalOnProperty(name = ["lamina.malware.clamav.enabled"], havingValue = "true")
class ClamAvTcpPackageScanner(
    @Value("\${lamina.malware.clamav.host:127.0.0.1}") private val host: String,
    @Value("\${lamina.malware.clamav.port:3310}") private val port: Int,
    @Value("\${lamina.malware.clamav.connect-timeout-ms:2000}") private val connectTimeoutMs: Int,
    @Value("\${lamina.malware.clamav.read-timeout-ms:30000}") private val readTimeoutMs: Int,
) : PackageMalwareScanner {
    override fun scan(archiveBytes: ByteArray): MalwareScanResult = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs.coerceIn(250, 10_000))
            socket.soTimeout = readTimeoutMs.coerceIn(1_000, 120_000)
            val output = DataOutputStream(socket.getOutputStream())
            output.write(byteArrayOf('z'.code.toByte()) + "INSTREAM\u0000".toByteArray(Charsets.US_ASCII))
            var offset = 0
            while (offset < archiveBytes.size) {
                val count = minOf(MAX_CHUNK_BYTES, archiveBytes.size - offset)
                output.writeInt(count)
                output.write(archiveBytes, offset, count)
                offset += count
            }
            output.writeInt(0)
            output.flush()

            val response = readDaemonResponse(socket.getInputStream())
            when {
                response == "stream: OK" -> MalwareScanResult(MalwareScanStatus.CLEAN, "ClamAV scan completed: no detection.")
                response.startsWith("stream: ") && response.endsWith(" FOUND") ->
                    MalwareScanResult(MalwareScanStatus.INFECTED, "ClamAV detected an unsafe package payload.")
                else -> MalwareScanResult(MalwareScanStatus.UNAVAILABLE, "ClamAV returned an invalid or error response.")
            }
        }
    } catch (_: Exception) {
        MalwareScanResult(MalwareScanStatus.UNAVAILABLE, "ClamAV could not complete the package scan.")
    }

    private fun readDaemonResponse(input: java.io.InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() < MAX_RESPONSE_BYTES) {
            val value = input.read()
            if (value < 0 || value == 0 || value == '\n'.code) break
            bytes.write(value)
        }
        return bytes.toByteArray().toString(Charsets.UTF_8).trim()
    }

    companion object {
        private const val MAX_CHUNK_BYTES = 64 * 1024
        private const val MAX_RESPONSE_BYTES = 4 * 1024
    }
}

@Service
@ConditionalOnProperty(name = ["lamina.storage.backend"], havingValue = "filesystem", matchIfMissing = true)
class FileSystemObjectStorageService(
    @Value("\${lamina.storage.root-dir:./storage}") rootDir: String,
    @Value("\${lamina.storage.max-package-bytes:52428800}") private val maxPackageBytes: Long,
) : ObjectStorageService {
    private val baseDir: Path = Paths.get(rootDir).toAbsolutePath().normalize().also {
        Files.createDirectories(it)
    }.toRealPath()

    init {
        require(maxPackageBytes > 0) { "Maximum object size must be positive." }
    }

    override fun putPackageBytes(objectKey: String, bytes: ByteArray): String {
        val cleanKey = validateObjectKey(objectKey)
        require(bytes.isNotEmpty() && bytes.size.toLong() <= maxPackageBytes) {
            "Package object is empty or exceeds the configured storage limit."
        }
        val normalized = baseDir.resolve(cleanKey).normalize()
        require(normalized.startsWith(baseDir)) { "Path traversal outside object storage root blocked." }
        Files.createDirectories(normalized.parent)
        val parent = normalized.parent.toRealPath()
        require(parent.startsWith(baseDir)) { "Symbolic link escaped object storage root." }
        val target = parent.resolve(normalized.fileName)
        require(!Files.isSymbolicLink(target)) { "Symbolic link object target is not allowed." }
        val temporary = Files.createTempFile(parent, ".lamina-upload-", ".tmp")
        try {
            Files.write(temporary, bytes)
            runCatching {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }.getOrElse {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
        return cleanKey
    }

    override fun getPackageBytes(objectKey: String): ByteArray? {
        val target = resolveSafeTarget(objectKey) ?: return null
        if (!Files.isRegularFile(target, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null
        if (Files.size(target) > maxPackageBytes) throw IllegalStateException("Stored package exceeds the configured storage limit.")
        return Files.readAllBytes(target)
    }

    override fun deletePackageBytes(objectKey: String): Boolean {
        val target = resolveSafeTarget(objectKey) ?: return false
        return Files.deleteIfExists(target)
    }

    private fun resolveSafeTarget(objectKey: String): Path? = runCatching {
        val key = validateObjectKey(objectKey)
        val normalized = baseDir.resolve(key).normalize()
        if (!normalized.startsWith(baseDir)) return null
        val parent = normalized.parent?.toRealPath() ?: return null
        if (!parent.startsWith(baseDir)) return null
        val target = parent.resolve(normalized.fileName)
        if (Files.isSymbolicLink(target)) return null
        target
    }.getOrNull()

    private fun validateObjectKey(objectKey: String): String {
        require(objectKey.length <= 512 && OBJECT_KEY_REGEX.matches(objectKey) &&
            !objectKey.startsWith('/') && !objectKey.contains('\\') &&
            objectKey.split('/').none { it.isBlank() || it == "." || it == ".." }
        ) { "Unsafe object storage key blocked." }
        return objectKey
    }

    private companion object {
        val OBJECT_KEY_REGEX = Regex("^[a-zA-Z0-9._/-]+$")
    }
}

@Service
@ConditionalOnProperty(name = ["lamina.storage.backend"], havingValue = "minio")
class MinioObjectStorageService(
    @Value("\${lamina.storage.minio.endpoint:http://localhost:9000}") endpoint: String,
    @Value("\${lamina.storage.minio.access-key:}") accessKey: String,
    @Value("\${lamina.storage.minio.secret-key:}") secretKey: String,
    @Value("\${lamina.storage.minio.bucket:lamina-marketplace}") private val bucket: String,
    @Value("\${lamina.storage.max-package-bytes:52428800}") private val maxObjectBytes: Int,
) : ObjectStorageService {
    private val client = MinioClient.builder()
        .endpoint(endpoint)
        .credentials(accessKey, secretKey)
        .build()
    @Volatile private var bucketReady = false

    init {
        require(BUCKET_REGEX.matches(bucket) && bucket.length in 3..63 && bucket == bucket.lowercase()) {
            "MinIO bucket name must be a lowercase 3–63 character safe identifier."
        }
        require(accessKey.isNotBlank() && secretKey.isNotBlank()) { "MinIO credentials must be configured when object storage backend is MinIO." }
        require(maxObjectBytes in 1 until Int.MAX_VALUE) { "Maximum object size must be positive and bounded." }
    }

    override fun putPackageBytes(objectKey: String, bytes: ByteArray): String {
        val key = validateObjectKey(objectKey)
        require(bytes.isNotEmpty() && bytes.size <= maxObjectBytes) { "Package object is empty or exceeds the configured storage limit." }
        ensureBucket()
        client.putObject(
            PutObjectArgs.builder()
                .bucket(bucket)
                .`object`(key)
                .stream(ByteArrayInputStream(bytes), bytes.size.toLong(), -1)
                .contentType("application/zip")
                .build(),
        )
        return key
    }

    override fun getPackageBytes(objectKey: String): ByteArray? {
        val key = validateObjectKey(objectKey)
        ensureBucket()
        return try {
            client.getObject(GetObjectArgs.builder().bucket(bucket).`object`(key).build()).use { stream ->
                val bytes = stream.readNBytes(maxObjectBytes + 1)
                if (bytes.size > maxObjectBytes) throw IllegalStateException("Stored package exceeds the configured object size limit.")
                bytes
            }
        } catch (error: ErrorResponseException) {
            if (error.errorResponse().code() == "NoSuchKey" || error.errorResponse().code() == "NoSuchObject") null else throw error
        }
    }

    override fun deletePackageBytes(objectKey: String): Boolean {
        val key = validateObjectKey(objectKey)
        ensureBucket()
        client.removeObject(RemoveObjectArgs.builder().bucket(bucket).`object`(key).build())
        return true
    }

    private fun ensureBucket() {
        if (bucketReady) return
        synchronized(this) {
            if (bucketReady) return
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build())
            }
            bucketReady = true
        }
    }

    private fun validateObjectKey(objectKey: String): String {
        require(OBJECT_KEY_REGEX.matches(objectKey) && objectKey.length <= 512 &&
            !objectKey.startsWith('/') && !objectKey.contains('\\') &&
            objectKey.split('/').none { it.isBlank() || it == "." || it == ".." }
        ) { "Unsafe object storage key blocked." }
        return objectKey
    }

    companion object {
        private val OBJECT_KEY_REGEX = Regex("^[a-zA-Z0-9._/-]+$")
        private val BUCKET_REGEX = Regex("^[a-z0-9][a-z0-9.-]*[a-z0-9]$")
    }
}

@Service
class PackageValidationService(
    @Value("\${lamina.storage.max-package-bytes:52428800}") private val maxPackageBytes: Long,
) {
    private val mapper = jacksonObjectMapper()
    private val blockedExtensions = Regex(
        "\\.(sh|apk|so|dex|bat|exe|bin|elf|jar|ps1|cmd|com|vbs|js|mjs|py|pl|rb)$",
        RegexOption.IGNORE_CASE,
    )
    private val semverRegex = Regex("^\\d+\\.\\d+\\.\\d+(-[a-zA-Z0-9.]+)?$")
    private val packageIdRegex = Regex("^[a-zA-Z0-9._-]{3,80}$")
    private val sha256Regex = Regex("^[a-fA-F0-9]{64}$")
    private val maxArchiveEntries = 2_000

    fun validateStandardPackageZip(zipBytes: ByteArray): PackageScanResult {
        val errors = mutableListOf<String>()
        if (zipBytes.isEmpty() || zipBytes.size.toLong() > maxPackageBytes) {
            return PackageScanResult(
                valid = false,
                errors = listOf("Package size invalid or exceeds ${maxPackageBytes / (1024 * 1024)} MB limit."),
            )
        }

        val shaHex = MessageDigest.getInstance("SHA-256")
            .digest(zipBytes)
            .joinToString("") { "%02x".format(it) }

        var manifestRaw: String? = null
        val entriesMap = linkedMapOf<String, ByteArray>()
        val normalizedNames = hashSetOf<String>()
        var totalUncompressed = 0L

        runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                var entryCount = 0
                while (entry != null) {
                    entryCount += 1
                    if (entryCount > maxArchiveEntries) {
                        errors.add("ZIP archive contains more than $maxArchiveEntries entries.")
                        break
                    }
                    val name = entry.name
                    if (!isSafeArchivePath(name)) {
                        errors.add("Blocked unsafe ZIP path \"$name\".")
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }
                    val normalizedName = name.trimEnd('/').lowercase()
                    if (!normalizedNames.add(normalizedName)) {
                        errors.add("Duplicate or case-colliding ZIP path \"$name\".")
                    }
                    if (!entry.isDirectory && blockedExtensions.containsMatchIn(name)) {
                        errors.add("Malware scan rejected executable/script entry \"$name\".")
                    }
                    if (!entry.isDirectory) {
                        val entryBytes = readEntryBounded(zis, maxPackageBytes * 2 - totalUncompressed)
                        totalUncompressed += entryBytes.bytes.size
                        if (entryBytes.overflowed) {
                            errors.add("ZIP bomb protection triggered: uncompressed payload too large.")
                            break
                        }
                        entriesMap.putIfAbsent(name, entryBytes.bytes)
                        if (name == "manifest.json") {
                            manifestRaw = entryBytes.bytes.toString(Charsets.UTF_8)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }.onFailure {
            errors.add("Malformed ZIP archive: ${it.message}")
        }

        if (manifestRaw.isNullOrBlank()) {
            errors.add("Missing required manifest.json in package root.")
            return PackageScanResult(valid = false, packageSha256Hex = shaHex, errors = errors)
        }

        val root: JsonNode = runCatching { mapper.readTree(manifestRaw) }.getOrElse {
            errors.add("Invalid manifest.json JSON syntax.")
            return PackageScanResult(valid = false, packageSha256Hex = shaHex, errors = errors)
        }

        for (forbidden in listOf("root", "scripts", "installScript", "postFsData")) {
            if (root.has(forbidden)) {
                errors.add("Rejected unsafe top-level \"$forbidden\" script/execution block.")
            }
        }

        val schemaVersion = root.path("schemaVersion").asInt(0)
        if (schemaVersion != 2 && schemaVersion != 3) {
            errors.add("Unsupported schemaVersion ($schemaVersion). Expected 2 or 3.")
        }

        val packageFormat = root.path("format").asText("")
        if (packageFormat != "lamina-theme-package") {
            errors.add("Unsupported package format \"$packageFormat\".")
        }
        val packageType = root.path("packageType").asText("")
        val allowedPackageTypes = if (schemaVersion == 3) setOf("standard-theme", "hybrid-theme") else setOf("standard-theme")
        if (packageType !in allowedPackageTypes) {
            errors.add("Unsupported packageType \"$packageType\" for schemaVersion $schemaVersion.")
        }

        val pkgId = root.path("id").asText("")
        if (!packageIdRegex.matches(pkgId)) {
            errors.add("Invalid package id \"$pkgId\".")
        }

        val name = root.path("name").asText("").trim()
        if (name.length !in 2..64) {
            errors.add("Theme name must be 2–64 characters.")
        }

        val version = root.path("version").asText("")
        if (!semverRegex.matches(version)) {
            errors.add("Theme version \"$version\" must use SemVer.")
        }

        val requiresRoot = root.path("requirements").path("rootRequired").asBoolean(false)
        if (requiresRoot && schemaVersion == 2) {
            errors.add("schemaVersion 2 packages cannot declare rootRequired: true.")
        }

        val componentNode = root.path("components")
        if (!componentNode.isObject) {
            errors.add("manifest.json requires a components object.")
        }
        val referencedPaths = linkedSetOf<String>()
        collectComponentPaths(componentNode, referencedPaths, errors)
        val modifications = root.path("systemModifications")
        if (modifications.isArray) {
            modifications.forEachIndexed { index, modification ->
                val manifestPath = modification.path("manifestPath").asText("")
                if (manifestPath.isBlank() || !isSafeArchivePath(manifestPath)) {
                    errors.add("systemModifications[$index].manifestPath is missing or unsafe.")
                } else {
                    referencedPaths.add(manifestPath)
                }
            }
        }
        referencedPaths.forEach { path ->
            if (path !in entriesMap) errors.add("Manifest references missing package asset \"$path\".")
        }

        val assetsNode = root.path("integrity").path("assets")
        if (assetsNode.isObject) {
            assetsNode.fields().forEachRemaining { (assetPath, digestNode) ->
                if (!isSafeArchivePath(assetPath)) {
                    errors.add("Integrity metadata contains unsafe path \"$assetPath\".")
                    return@forEachRemaining
                }
                if (!sha256Regex.matches(digestNode.asText(""))) {
                    errors.add("Invalid SHA-256 digest for asset \"$assetPath\".")
                    return@forEachRemaining
                }
                val actualBytes = entriesMap[assetPath]
                if (actualBytes == null) {
                    errors.add("Missing declared integrity asset \"$assetPath\".")
                } else {
                    val actualAssetSha = MessageDigest.getInstance("SHA-256")
                        .digest(actualBytes)
                        .joinToString("") { "%02x".format(it) }
                    if (!actualAssetSha.equals(digestNode.asText(""), ignoreCase = true)) {
                        errors.add("SHA-256 mismatch for asset \"$assetPath\".")
                    }
                }
            }
            referencedPaths.forEach { path ->
                if (!assetsNode.has(path)) errors.add("Missing SHA-256 digest for referenced asset \"$path\".")
            }
        } else {
            errors.add("manifest.json requires integrity.assets SHA-256 metadata.")
        }

        val compatJson = root.path("compatibility").takeIf { !it.isMissingNode }?.toString() ?: "{}"

        return PackageScanResult(
            valid = errors.isEmpty(),
            packageId = pkgId,
            name = name,
            version = version,
            schemaVersion = schemaVersion,
            requiresRoot = requiresRoot,
            packageSha256Hex = shaHex,
            declaredCompatibilityJson = compatJson,
            packageFormat = packageFormat,
            packageType = packageType,
            errors = errors,
        )
    }

    private fun isSafeArchivePath(path: String): Boolean {
        if (path.isBlank() || path.length > 240 || path.startsWith('/') || path.contains('\\') || ':' in path) return false
        if (path.any { it.code < 0x20 || it.code == 0x7f }) return false
        val segments = path.trimEnd('/').split('/')
        return segments.isNotEmpty() && segments.all { it.isNotBlank() && it != "." && it != ".." }
    }

    private fun collectComponentPaths(node: JsonNode, output: MutableSet<String>, errors: MutableList<String>) {
        when {
            node.isObject -> node.fields().forEachRemaining { (_, value) -> collectComponentPaths(value, output, errors) }
            node.isArray -> node.forEach { collectComponentPaths(it, output, errors) }
            node.isTextual -> {
                val path = node.asText()
                if (!isSafeArchivePath(path)) errors.add("Manifest contains an unsafe component path \"$path\".")
                else output.add(path)
            }
        }
    }

    private data class BoundedEntryBytes(val bytes: ByteArray, val overflowed: Boolean)

    private fun readEntryBounded(input: ZipInputStream, remainingLimit: Long): BoundedEntryBytes {
        val limit = remainingLimit.coerceAtLeast(0)
        val output = ByteArrayOutputStream(minOf(limit, 64 * 1024L).toInt())
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return BoundedEntryBytes(output.toByteArray(), overflowed = false)
            total += count
            if (total > limit) return BoundedEntryBytes(output.toByteArray(), overflowed = true)
            output.write(buffer, 0, count)
        }
    }
}
