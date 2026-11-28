package org.lamina.backend.controller

import com.fasterxml.jackson.databind.ObjectMapper
import org.lamina.backend.model.CompatibilityReportEntity
import org.lamina.backend.model.MarketplaceCategory
import org.lamina.backend.model.MarketplaceThemeEntity
import org.lamina.backend.model.ModerationStatus
import org.lamina.backend.repository.CompatibilityReportRepository
import org.lamina.backend.repository.CreatorProfileRepository
import org.lamina.backend.repository.MarketplaceThemeRepository
import org.lamina.backend.repository.PublisherSigningKeyRepository
import org.lamina.backend.repository.ThemeVersionRepository
import org.lamina.backend.repository.UserRepository
import org.lamina.backend.security.PublisherTrustService
import org.lamina.backend.service.ObjectStorageService
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/themes")
class MarketplaceCatalogController(
    private val themes: MarketplaceThemeRepository,
    private val profiles: CreatorProfileRepository,
    private val users: UserRepository,
    private val versions: ThemeVersionRepository,
    private val keys: PublisherSigningKeyRepository,
    private val compatibilityReports: CompatibilityReportRepository,
    private val storage: ObjectStorageService,
    private val trust: PublisherTrustService,
    private val objectMapper: ObjectMapper,
) {
    @GetMapping
    @Transactional(readOnly = true)
    fun listThemes(
        @RequestParam(required = false, name = "q") query: String?,
        @RequestParam(required = false, name = "category") category: String?,
        @RequestParam(required = false, name = "sort", defaultValue = "recent") sort: String,
    ): Map<String, Any> {
        val normalizedQuery = query?.trim()?.lowercase().orEmpty()
        val result = themes.findAllByModerationStatusOrderByUpdatedAtDesc(ModerationStatus.PUBLISHED.name)
            .asSequence()
            .filter { !it.requiresRoot || it.rootReviewApproved }
            .filter { theme -> versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id).any { it.malwareScanStatus == "CLEAN" } }
            .filter { category.isNullOrBlank() || categorySlug(it.category) == categorySlug(category) }
            .filter { theme ->
                normalizedQuery.isBlank() || theme.name.lowercase().contains(normalizedQuery) ||
                    theme.description.lowercase().contains(normalizedQuery) || theme.packageId.lowercase().contains(normalizedQuery) ||
                    profiles.findById(theme.creatorId).orElse(null)?.handle?.lowercase()?.contains(normalizedQuery) == true
            }
            .sortedWith(themeComparator(sort))
            .mapNotNull { theme ->
                val creator = profiles.findById(theme.creatorId).orElse(null) ?: return@mapNotNull null
                val owner = users.findById(theme.creatorId).orElse(null) ?: return@mapNotNull null
                summary(theme, creator, owner)
            }
            .toList()
        return mapOf("themes" to result)
    }

    @GetMapping("/{themeId}")
    @Transactional(readOnly = true)
    fun getTheme(@PathVariable themeId: UUID): ResponseEntity<Any> {
        val theme = themes.findById(themeId).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        if (theme.moderationStatus != ModerationStatus.PUBLISHED.name || (theme.requiresRoot && !theme.rootReviewApproved)) {
            return error(HttpStatus.NOT_FOUND, "Theme is not available.")
        }
        val creator = profiles.findById(theme.creatorId).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Theme creator not found.")
        val owner = users.findById(theme.creatorId).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Theme creator not found.")
        val themeVersions = versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id)
            .filter { it.malwareScanStatus == "CLEAN" }
        if (themeVersions.isEmpty()) return error(HttpStatus.NOT_FOUND, "Theme is not available.")
        val latestKey = themeVersions.firstOrNull()?.signingKeyId?.let { keys.findById(it).orElse(null) }
        val reports = compatibilityReports.findAllByThemeIdOrderByCreatedAtDesc(theme.id)
        val detail = mapOf(
            "summary" to summary(theme, creator, owner),
            "description" to theme.description,
            "publisherKey" to latestKey?.let(::publisherKey),
            "versions" to themeVersions.map { version ->
                mapOf(
                    "version" to version.version,
                    "schemaVersion" to version.schemaVersion,
                    "changelog" to version.changelog,
                    "sha256Hex" to version.packageSha256,
                    "publisherSignatureBase64" to version.signatureBase64.takeIf(String::isNotBlank),
                    "signingKeyId" to version.signingKeyId,
                    "releasedAtIso" to version.publishedAt.toString(),
                    "archiveUrl" to "/api/v1/themes/${theme.id}/download?version=${version.version}",
                    "sizeBytes" to version.byteSize,
                    "malwareScanStatus" to version.malwareScanStatus,
                    "malwareScanSummary" to version.malwareScanSummary,
                )
            },
            "deviceTestedReports" to reports.filter { it.isDeviceTested }.map(::compatibilityReport),
            "monetizationReadiness" to mapOf(
                "tier" to theme.monetizationTier,
                "priceCents" to theme.priceCents,
                "paymentProcessingEnabled" to false,
                "statusNote" to "Payments are not enabled. Theme prices are display metadata only.",
            ),
        )
        return ResponseEntity.ok(detail)
    }

    @GetMapping("/{themeId}/download")
    @Transactional
    fun download(
        @PathVariable themeId: UUID,
        @RequestParam(required = false, name = "version") requestedVersion: String?,
    ): ResponseEntity<Any> {
        val theme = themes.findById(themeId).orElse(null)
            ?: return error(HttpStatus.NOT_FOUND, "Theme not found.")
        if (theme.moderationStatus != ModerationStatus.PUBLISHED.name || (theme.requiresRoot && !theme.rootReviewApproved)) {
            return error(HttpStatus.NOT_FOUND, "Theme is not available for download.")
        }
        val version = if (requestedVersion.isNullOrBlank()) {
            versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id).firstOrNull { it.malwareScanStatus == "CLEAN" }
        } else {
            versions.findByThemeIdAndVersionAndRevokedFalse(theme.id, requestedVersion)?.takeIf { it.malwareScanStatus == "CLEAN" }
        } ?: return error(HttpStatus.NOT_FOUND, "Theme version not found.")
        val bytes = storage.getPackageBytes(version.storageObjectKey)
            ?: return error(HttpStatus.NOT_FOUND, "Theme archive is missing from object storage.")
        val publisherKey = version.signingKeyId?.let { keys.findById(it).orElse(null) }
        val trustResult = trust.verifyPackageTrust(
            packageSha256Hex = version.packageSha256,
            archiveBytes = bytes,
            signatureBase64 = version.signatureBase64,
            signingKey = publisherKey,
            requiresRoot = theme.requiresRoot,
        )
        if (!trustResult.sha256IntegrityValid || trustResult.keyRevoked ||
            (version.signatureBase64.isNotBlank() && !trustResult.publisherSignatureValid) ||
            !trustResult.rootTrustSatisfied
        ) {
            return error(HttpStatus.GONE, "Theme archive failed integrity or publisher trust verification.")
        }
        theme.downloadCount += 1
        themes.save(theme)
        val headers = HttpHeaders().apply {
            contentType = MediaType.parseMediaType("application/zip")
            contentLength = bytes.size.toLong()
            contentDisposition = ContentDisposition.attachment()
                .filename("${safeFilename(theme.packageId)}-${version.version}.zip")
                .build()
            cacheControl = "private, no-store"
        }
        return ResponseEntity(bytes, headers, HttpStatus.OK)
    }

    private fun summary(theme: MarketplaceThemeEntity, creator: org.lamina.backend.model.CreatorProfileEntity, owner: org.lamina.backend.model.UserEntity): Map<String, Any?> {
        val version = versions.findAllByThemeIdAndRevokedFalseOrderByPublishedAtDesc(theme.id)
            .firstOrNull { it.malwareScanStatus == "CLEAN" }
        val compat = runCatching { objectMapper.readTree(version?.declaredCompatibilityJson ?: "{}") }.getOrNull()
        val reportCount = compatibilityReports.countByThemeIdAndIsDeviceTestedTrue(theme.id)
        val keyRevoked = version?.signingKeyId?.let { keys.findById(it).orElse(null)?.revoked } ?: false
        return mapOf(
            "themeId" to theme.id.toString(),
            "packageId" to theme.packageId,
            "name" to theme.name,
            "summary" to theme.description,
            "categorySlug" to categorySlug(theme.category),
            "creatorHandle" to creator.handle,
            "creatorDisplayName" to owner.displayName,
            "latestVersion" to (version?.version ?: "0.0.0"),
            "downloadCount" to theme.downloadCount,
            "averageRating" to theme.ratingAvg,
            "ratingCount" to theme.ratingCount,
            "monetizationTier" to theme.monetizationTier,
            "priceCents" to theme.priceCents,
            "featuredPlacementTier" to theme.featuredPlacementTier,
            "featured" to theme.featured,
            "requiresRoot" to theme.requiresRoot,
            "rootReviewApproved" to theme.rootReviewApproved,
            "publisherSignaturePresent" to !version?.signatureBase64.isNullOrBlank(),
            "signingKeyRevoked" to keyRevoked,
            "accentHex" to "#007AFF",
            "declaredCompatibility" to mapOf(
                "minAndroidApi" to compat?.path("minAndroidApi")?.asInt(26),
                "targetOemFamilies" to compat?.path("targetOemFamilies")?.takeIf { it.isArray }?.map { it.asText() }.orEmpty(),
                "targetFormFactors" to compat?.path("targetFormFactors")?.takeIf { it.isArray }?.map { it.asText() }.orEmpty(),
                "requiresRoot" to theme.requiresRoot,
                "note" to compat?.path("note")?.asText().orEmpty(),
            ),
            "deviceTestedReportCount" to reportCount,
            "moderationStatus" to theme.moderationStatus,
            "updatedAtIso" to theme.updatedAt.toString(),
        )
    }

    private fun publisherKey(key: org.lamina.backend.model.PublisherSigningKeyEntity): Map<String, Any?> = mapOf(
        "keyId" to key.keyId,
        "algorithm" to key.algorithm,
        "publicKeySpkiBase64" to key.publicKeySpkiBase64,
        "revoked" to key.revoked,
        "revokedReason" to key.revocationReason,
    )

    private fun compatibilityReport(report: CompatibilityReportEntity): Map<String, Any?> = mapOf(
        "id" to report.id.toString(),
        "manufacturer" to report.manufacturer,
        "model" to report.deviceModel,
        "androidVersion" to report.androidVersion.ifBlank { "API ${report.androidApi}" },
        "oemFamily" to report.oemFamily,
        "buildFingerprint" to report.firmwareFingerprint,
        "outcome" to report.testResult,
        "notes" to report.knownLimitations,
        "testerHandle" to report.reporterHandle,
        "testedAtIso" to report.createdAt.toString(),
        "isRootTested" to !report.rootEnvironment.equals("NONE", true),
        "isDeviceTested" to report.isDeviceTested,
    )

    private fun categorySlug(category: String): String = MarketplaceCategory.entries.firstOrNull {
        it.label.equals(category, true) || it.name.equals(category.replace('-', '_'), true)
    }?.name?.lowercase()?.replace('_', '-') ?: category.lowercase().replace(' ', '-')

    private fun themeComparator(sort: String): Comparator<MarketplaceThemeEntity> = when (sort.lowercase()) {
        "popular" -> compareByDescending<MarketplaceThemeEntity> { it.downloadCount }.thenByDescending { it.updatedAt }
        "rating" -> compareByDescending<MarketplaceThemeEntity> { it.ratingAvg }.thenByDescending { it.ratingCount }
        "title" -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        else -> compareByDescending { it.updatedAt }
    }

    private fun error(status: HttpStatus, message: String): ResponseEntity<Any> =
        ResponseEntity.status(status).body(mapOf("error" to message))

    private fun safeFilename(raw: String): String = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
}
