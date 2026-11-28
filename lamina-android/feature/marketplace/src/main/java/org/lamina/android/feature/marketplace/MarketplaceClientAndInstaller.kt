package org.lamina.android.feature.marketplace

import android.content.Context
import android.net.Uri
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.lamina.android.core.database.DeleteThemeResult
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.runtime.PackageImportResult
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

enum class MarketplaceCategory(val slug: String, val displayName: String) {
    IOS_INSPIRED("ios-inspired", "iOS-inspired"),
    MACOS_INSPIRED("macos-inspired", "macOS-inspired"),
    MINIMAL("minimal", "Minimal"),
    DARK("dark", "Dark"),
    GLASS("glass", "Glass"),
    MATERIAL_INSPIRED("material-inspired", "Material-inspired"),
    FUTURISTIC("futuristic", "Futuristic"),
    NATURE("nature", "Nature"),
    PRODUCTIVITY("productivity", "Productivity"),
    CUSTOM_COLLECTIONS("custom-collections", "Custom collections"),
}

enum class MarketplaceSortOption(val apiValue: String, val label: String) {
    POPULAR("popular", "Most Downloaded"),
    TOP_RATED("rating", "Top Rated"),
    RECENT("recent", "Recently Updated"),
    TITLE("title", "Alphabetical"),
}

enum class PublisherKeyTrustStatus {
    VERIFIED_ACTIVE,
    REVOKED,
    UNVERIFIED_UNSIGNED,
    SIGNATURE_MISMATCH,
}

enum class MonetizationTier(val label: String) {
    FREE("Free"),
    PREMIUM("Premium"),
    SUBSCRIPTION_INCLUDED("Lamina Pass"),
}

@Serializable
data class MarketplaceDeclaredCompatibility(
    val minAndroidApi: Int,
    val targetOemFamilies: List<String> = emptyList(),
    val targetFormFactors: List<String> = listOf("phone"),
    val requiresRoot: Boolean = false,
    val note: String = "",
)

@Serializable
data class MarketplaceDeviceTestReport(
    val id: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val oemFamily: String,
    val buildFingerprint: String,
    val outcome: String,
    val testerHandle: String,
    val testedAtIso: String,
    val isRootTested: Boolean = false,
)

@Serializable
data class MarketplaceVersionEntry(
    val version: String,
    val changelog: String,
    val sha256Hex: String,
    val publisherSignatureBase64: String? = null,
    val signingKeyId: String? = null,
    val releasedAtIso: String,
    val archiveUrl: String,
    val sizeBytes: Long,
)

@Serializable
data class MarketplacePublisherKey(
    val keyId: String,
    val algorithm: String = "SHA256withECDSA",
    val publicKeySpkiBase64: String,
    val revoked: Boolean = false,
    val revokedReason: String? = null,
)

@Serializable
data class MarketplaceThemeSummary(
    val themeId: String,
    val packageId: String,
    val name: String,
    val summary: String,
    val categorySlug: String,
    val creatorHandle: String,
    val creatorDisplayName: String,
    val latestVersion: String,
    val downloadCount: Long,
    val averageRating: Double,
    val ratingCount: Int,
    val monetizationTier: String = "FREE",
    val featured: Boolean = false,
    val requiresRoot: Boolean = false,
    val publisherSignaturePresent: Boolean = false,
    val signingKeyRevoked: Boolean = false,
    val accentHex: String = "#007AFF",
    val declaredCompatibility: MarketplaceDeclaredCompatibility,
    val deviceTestedReportCount: Int = 0,
    val moderationStatus: String = "APPROVED",
)

@Serializable
data class MarketplaceThemeDetail(
    val summary: MarketplaceThemeSummary,
    val description: String,
    val publisherKey: MarketplacePublisherKey? = null,
    val versions: List<MarketplaceVersionEntry> = emptyList(),
    val deviceTestedReports: List<MarketplaceDeviceTestReport> = emptyList(),
)

data class MarketplaceUpdateMatch(
    val installedTheme: InstalledTheme,
    val remoteSummary: MarketplaceThemeSummary,
    val latestVersion: String,
)

sealed class MarketplaceInstallProgress {
    data class Downloading(val bytesRead: Long, val totalBytes: Long?) : MarketplaceInstallProgress()
    data class Verifying(val stage: String) : MarketplaceInstallProgress()
    data class Succeeded(
        val theme: InstalledTheme,
        val keyTrustStatus: PublisherKeyTrustStatus,
        val verifiedFiles: Int,
    ) : MarketplaceInstallProgress()

    data class Failed(val reason: String) : MarketplaceInstallProgress()
}

interface MarketplaceTransport {
    suspend fun getString(url: String): String
    suspend fun downloadToFile(
        url: String,
        targetFile: File,
        onProgress: (Long, Long?) -> Unit,
    )
}

@Singleton
class HttpUrlConnectionTransport @Inject constructor() : MarketplaceTransport {
    override suspend fun getString(url: String): String = withContext(Dispatchers.IO) {
        val parsed = URL(url)
        require(parsed.protocol == "https" || parsed.protocol == "http") {
            "Blocked unsupported marketplace URL scheme: ${parsed.protocol}"
        }
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Marketplace HTTP $code for $url")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun downloadToFile(
        url: String,
        targetFile: File,
        onProgress: (Long, Long?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val parsed = URL(url)
        require(parsed.protocol == "https" || parsed.protocol == "http") {
            "Blocked unsupported download URL scheme: ${parsed.protocol}"
        }
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 30_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Archive download failed with HTTP $code")
            }
            val total = conn.contentLengthLong.takeIf { it > 0L }
            var readTotal = 0L
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        val count = input.read(buf)
                        if (count <= 0) break
                        output.write(buf, 0, count)
                        readTotal += count
                        onProgress(readTotal, total)
                    }
                    output.fd.sync()
                }
            }
        } finally {
            conn.disconnect()
        }
    }
}

object MarketplacePackageSignatureVerifier {
    /**
     * Separates SHA-256 archive integrity from cryptographic publisher authenticity.
     */
    fun verifyPublisherSignature(
        archiveBytes: ByteArray,
        signatureBase64: String?,
        publisherKey: MarketplacePublisherKey?,
    ): PublisherKeyTrustStatus {
        if (publisherKey?.revoked == true) {
            return PublisherKeyTrustStatus.REVOKED
        }
        if (signatureBase64.isNullOrBlank() || publisherKey == null || publisherKey.publicKeySpkiBase64.isBlank()) {
            return PublisherKeyTrustStatus.UNVERIFIED_UNSIGNED
        }
        return runCatching {
            val keyBytes = Base64.getDecoder().decode(publisherKey.publicKeySpkiBase64)
            val keyType = if (publisherKey.algorithm.contains("RSA", ignoreCase = true)) "RSA" else "EC"
            val publicKey: PublicKey = KeyFactory.getInstance(keyType)
                .generatePublic(X509EncodedKeySpec(keyBytes))
            val sigBytes = Base64.getDecoder().decode(signatureBase64)
            val verifier = Signature.getInstance(publisherKey.algorithm)
            verifier.initVerify(publicKey)
            verifier.update(archiveBytes)
            if (verifier.verify(sigBytes)) {
                PublisherKeyTrustStatus.VERIFIED_ACTIVE
            } else {
                PublisherKeyTrustStatus.SIGNATURE_MISMATCH
            }
        }.getOrElse {
            PublisherKeyTrustStatus.SIGNATURE_MISMATCH
        }
    }
}

@Singleton
class MarketplaceApiClient @Inject constructor(
    private val transport: MarketplaceTransport,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    var baseUrl: String = DEFAULT_LOCAL_BASE_URL

    suspend fun fetchCatalog(
        query: String = "",
        categorySlug: String? = null,
        sort: MarketplaceSortOption = MarketplaceSortOption.POPULAR,
    ): List<MarketplaceThemeSummary> {
        val params = buildList {
            if (query.isNotBlank()) add("q=${Uri.encode(query.trim())}")
            if (!categorySlug.isNullOrBlank()) add("category=${Uri.encode(categorySlug)}")
            add("sort=${sort.apiValue}")
        }.joinToString("&")
        val raw = transport.getString("${baseUrl.trimEnd('/')}/api/v1/themes?$params")
        return json.decodeFromString<CatalogResponse>(raw).themes
    }

    suspend fun fetchThemeDetail(themeId: String): MarketplaceThemeDetail {
        val raw = transport.getString("${baseUrl.trimEnd('/')}/api/v1/themes/${Uri.encode(themeId)}")
        return json.decodeFromString<MarketplaceThemeDetail>(raw)
    }

    fun detectAvailableUpdates(
        installed: List<InstalledTheme>,
        catalog: List<MarketplaceThemeSummary>,
    ): List<MarketplaceUpdateMatch> {
        val remoteByPkgId = catalog.associateBy { it.packageId }
        return installed.mapNotNull { local ->
            val remote = remoteByPkgId[local.packageId] ?: return@mapNotNull null
            if (compareSemver(remote.latestVersion, local.version) > 0) {
                MarketplaceUpdateMatch(
                    installedTheme = local,
                    remoteSummary = remote,
                    latestVersion = remote.latestVersion,
                )
            } else {
                null
            }
        }
    }

    internal fun compareSemver(a: String, b: String): Int {
        val pa = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val diff = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    @Serializable
    private data class CatalogResponse(
        val themes: List<MarketplaceThemeSummary> = emptyList(),
    )

    companion object {
        const val DEFAULT_LOCAL_BASE_URL = "http://10.0.2.2:3000"
    }
}

@Singleton
class MarketplacePackageInstallerBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transport: MarketplaceTransport,
    private val themeRepository: ThemeRepository,
) {
    /**
     * Downloads a Marketplace archive, verifies SHA-256 + publisher signature,
     * and delegates installation strictly to [ThemeRepository.importStandardThemeZip]
     * so no package validation or Room storage logic is duplicated.
     */
    fun downloadVerifyAndInstall(
        detail: MarketplaceThemeDetail,
        version: MarketplaceVersionEntry,
        replaceExisting: Boolean,
        baseUrl: String,
    ): Flow<MarketplaceInstallProgress> = flow {
        if (detail.summary.requiresRoot) {
            emit(
                MarketplaceInstallProgress.Failed(
                    "Blocked: Standard Marketplace installer only installs non-root theme packages. Inspect root modules in Root Studio after manual review.",
                ),
            )
            return@flow
        }
        if (detail.summary.moderationStatus.equals("REVOKED", ignoreCase = true) ||
            detail.summary.moderationStatus.equals("WITHDRAWN", ignoreCase = true)
        ) {
            emit(
                MarketplaceInstallProgress.Failed(
                    "Blocked: This theme release has been withdrawn or revoked by security moderation.",
                ),
            )
            return@flow
        }

        val cacheDir = File(context.cacheDir, "marketplace_staging").apply { mkdirs() }
        val safeName = detail.summary.packageId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val stagedFile = File(cacheDir, "$safeName-${version.version}.zip")

        try {
            val resolvedUrl = if (version.archiveUrl.startsWith("http")) {
                version.archiveUrl
            } else {
                "${baseUrl.trimEnd('/')}${version.archiveUrl}"
            }
            emit(MarketplaceInstallProgress.Downloading(0L, version.sizeBytes))
            transport.downloadToFile(resolvedUrl, stagedFile) { read, total ->
                // Progress emitted via intermediate state when large; final check follows.
                if (read == total) Unit
            }
            emit(MarketplaceInstallProgress.Downloading(stagedFile.length(), version.sizeBytes))

            emit(MarketplaceInstallProgress.Verifying("Verifying SHA-256 digest & publisher key"))
            val archiveBytes = stagedFile.readBytes()
            val actualSha256 = Sha256IntegrityChecker.sha256Hex(archiveBytes)
            if (!actualSha256.equals(version.sha256Hex, ignoreCase = true)) {
                emit(
                    MarketplaceInstallProgress.Failed(
                        "SHA-256 verification failed: expected ${version.sha256Hex.take(12)}…, got ${actualSha256.take(12)}….",
                    ),
                )
                return@flow
            }

            val trustStatus = MarketplacePackageSignatureVerifier.verifyPublisherSignature(
                archiveBytes = archiveBytes,
                signatureBase64 = version.publisherSignatureBase64,
                publisherKey = detail.publisherKey,
            )
            if (trustStatus == PublisherKeyTrustStatus.REVOKED) {
                emit(
                    MarketplaceInstallProgress.Failed(
                        "Publisher signing key has been revoked; installation blocked.",
                    ),
                )
                return@flow
            }
            if (trustStatus == PublisherKeyTrustStatus.SIGNATURE_MISMATCH) {
                emit(
                    MarketplaceInstallProgress.Failed(
                        "Publisher cryptographic signature did not match archive payload.",
                    ),
                )
                return@flow
            }

            emit(MarketplaceInstallProgress.Verifying("Importing via Lamina Standard Package v2 Runtime"))
            when (val result = themeRepository.importStandardThemeZip(Uri.fromFile(stagedFile), replaceExisting)) {
                is PackageImportResult.Success -> {
                    emit(
                        MarketplaceInstallProgress.Succeeded(
                            theme = result.installedTheme,
                            keyTrustStatus = trustStatus,
                            verifiedFiles = result.verifiedAssetCount,
                        ),
                    )
                }
                is PackageImportResult.Failure -> {
                    emit(
                        MarketplaceInstallProgress.Failed(
                            "Package rejected at ${result.stage}: ${result.errors.firstOrNull() ?: "Invalid package"}",
                        ),
                    )
                }
            }
        } catch (ex: Exception) {
            emit(MarketplaceInstallProgress.Failed(ex.message ?: "Marketplace download failed"))
        } finally {
            stagedFile.delete()
        }
    }.flowOn(Dispatchers.IO)

    suspend fun removeInstalledTheme(packageId: String): DeleteThemeResult =
        themeRepository.deleteTheme(packageId)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MarketplaceHiltModule {
    @Binds
    abstract fun bindMarketplaceTransport(impl: HttpUrlConnectionTransport): MarketplaceTransport
}

